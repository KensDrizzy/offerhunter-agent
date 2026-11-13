package com.git.hui.jobclaw.core.providers;

import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.bus.ChannelEventPublisher;
import com.git.hui.jobclaw.core.cache.LocalCacheManager;
import com.git.hui.jobclaw.core.channel.Channel;
import com.git.hui.jobclaw.core.channel.ChannelConfig;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.channel.ChannelRegistry;
import com.git.hui.jobclaw.core.channel.ChannelResponseMessage;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.preference.AiUserPreferenceProperties;
import com.git.hui.jobclaw.core.tasks.RecurringTask;
import com.git.hui.jobclaw.core.tasks.RecurringTaskHandler;
import com.git.hui.jobclaw.core.tasks.Task;
import com.git.hui.jobclaw.core.tasks.TaskHandler;
import com.git.hui.jobclaw.core.tasks.TaskManager;
import com.git.hui.jobclaw.core.tasks.TaskRepository;
import org.jobrunr.jobs.lambdas.IocJobLambda;
import org.jobrunr.scheduling.JobScheduler;
import org.jobrunr.storage.StorageProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.Model;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TieredModelRouterAndTaskIsolationTest {

    @AfterEach
    void cleanup() {
        ReqInfoContext.clear();
        GuardrailContext.clear();
    }

    @Test
    void resolveModelSelectsDedicatedEndpointPathPerModelType() {
        AiUserPreferenceProperties.ProviderConfig providerCfg = new AiUserPreferenceProperties.ProviderConfig();
        providerCfg.setApiStyle("openai");
        providerCfg.setBaseUrl("https://api.example.com");
        providerCfg.setApiKey("sk-test");
        providerCfg.setCompletionsPath("/v1/chat/completions");
        providerCfg.setEmbeddingsPath("/v1/custom-embeddings");
        providerCfg.setImagesPath("/v1/custom-images");
        providerCfg.setSpeechPath("/v1/custom-speech");
        providerCfg.setTranscriptionPath("/v1/custom-transcribe");
        providerCfg.setModels(List.of(
                modelDef("chat-m", ModelConfig.ModelType.TEXT, "FREE", "0"),
                modelDef("embed-m", ModelConfig.ModelType.EMBEDDING, "PAID", "0.1"),
                modelDef("img-m", ModelConfig.ModelType.IMAGE, "PAID", "1.0"),
                modelDef("tts-m", ModelConfig.ModelType.TTS, "PAID", "0.5"),
                modelDef("asr-m", ModelConfig.ModelType.ASR, "PAID", "0.5")
        ));

        AiUserPreferenceProperties props = new AiUserPreferenceProperties();
        props.setProviders(Map.of("uni", providerCfg));

        ModelProvider dummyProvider = new ModelProvider() {
            @Override
            public String apiStyle() {
                return "openai";
            }

            @Override
            public Model model(ModelConfig.ModelInfo modelInfo) {
                return (ChatModel) p -> new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
            }
        };

        ModelProviders modelProviders = new ModelProviders(List.of(dummyProvider), props, new LocalCacheManager());

        assertThat(modelProviders.getGlobalModelInfo("uni#chat-m").getPath()).isEqualTo("/v1/chat/completions");
        assertThat(modelProviders.getGlobalModelInfo("uni#embed-m").getPath()).isEqualTo("/v1/custom-embeddings");
        assertThat(modelProviders.getGlobalModelInfo("uni#img-m").getPath()).isEqualTo("/v1/custom-images");
        assertThat(modelProviders.getGlobalModelInfo("uni#tts-m").getPath()).isEqualTo("/v1/custom-speech");
        assertThat(modelProviders.getGlobalModelInfo("uni#asr-m").getPath()).isEqualTo("/v1/custom-transcribe");
    }

    @Test
    void tieredModelRouterRoutesByUserRoleAndFailsOverOnCircuitBreakerOpenAndRecovers() {
        AtomicBoolean primaryHealthy = new AtomicBoolean(true);
        AtomicInteger primaryInvocations = new AtomicInteger();
        AtomicInteger backupInvocations = new AtomicInteger();

        ModelProvider testProvider = new ModelProvider() {
            @Override
            public String apiStyle() {
                return "openai";
            }

            @Override
            public Model model(ModelConfig.ModelInfo modelInfo) {
                String name = modelInfo.getModelName();
                return new ChatModel() {
                    @Override
                    public ChatResponse call(Prompt prompt) {
                        if ("vip-flagship".equals(name)) {
                            primaryInvocations.incrementAndGet();
                            if (!primaryHealthy.get()) {
                                throw new RuntimeException("503 Service Unavailable");
                            }
                            return new ChatResponse(List.of(new Generation(new AssistantMessage("from-vip-flagship"))));
                        }
                        if ("free-lite".equals(name)) {
                            return new ChatResponse(List.of(new Generation(new AssistantMessage("from-free-lite"))));
                        }
                        backupInvocations.incrementAndGet();
                        return new ChatResponse(List.of(new Generation(new AssistantMessage("from-backup-plus"))));
                    }

                    @Override
                    public Flux<ChatResponse> stream(Prompt prompt) {
                        if ("vip-flagship".equals(name) && !primaryHealthy.get()) {
                            primaryInvocations.incrementAndGet();
                            return Flux.error(new RuntimeException("stream 502 Bad Gateway"));
                        }
                        return Flux.just(call(prompt));
                    }
                };
            }
        };

        AiUserPreferenceProperties.ProviderConfig primaryProvider = new AiUserPreferenceProperties.ProviderConfig();
        primaryProvider.setApiStyle("openai");
        primaryProvider.setBaseUrl("https://primary.example.com");
        primaryProvider.setApiKey("sk-1");
        primaryProvider.setCompletionsPath("/v1/chat/completions");
        primaryProvider.setModels(List.of(
                modelDef("free-lite", ModelConfig.ModelType.TEXT, "FREE", "0"),
                modelDef("vip-flagship", ModelConfig.ModelType.TEXT, "PAID", "4.0")
        ));

        AiUserPreferenceProperties.ProviderConfig backupProvider = new AiUserPreferenceProperties.ProviderConfig();
        backupProvider.setApiStyle("openai");
        backupProvider.setBaseUrl("https://backup.example.com");
        backupProvider.setApiKey("sk-2");
        backupProvider.setCompletionsPath("/v1/chat/completions");
        backupProvider.setModels(List.of(
                modelDef("backup-plus", ModelConfig.ModelType.TEXT, "PAID", "1.0")
        ));

        AiUserPreferenceProperties.UserModelPreference defaultModels = new AiUserPreferenceProperties.UserModelPreference();
        defaultModels.setText("primary#free-lite");
        AiUserPreferenceProperties.UserPreferenceEntry totalEntry = new AiUserPreferenceProperties.UserPreferenceEntry();
        totalEntry.setUserId("total");
        totalEntry.setModels(defaultModels);

        AiUserPreferenceProperties prefProps = new AiUserPreferenceProperties();
        prefProps.setProviders(Map.of("primary", primaryProvider, "backup", backupProvider));
        prefProps.setPreference(List.of(totalEntry));

        TieredModelProperties tieredProps = new TieredModelProperties();
        tieredProps.setEnabled(true);
        tieredProps.setFreeTextModel("primary#free-lite");
        tieredProps.setVipTextModel("primary#vip-flagship");
        tieredProps.setFallbackModels(List.of("backup#backup-plus"));
        tieredProps.setFailureThreshold(2);
        tieredProps.setOpenDuration(Duration.ofSeconds(30));

        AtomicReference<Clock> clockRef = new AtomicReference<>(
                Clock.fixed(Instant.parse("2026-04-20T12:00:00Z"), ZoneOffset.UTC));
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return clockRef.get().instant();
            }
        };

        IUserService userService = mock(IUserService.class);
        when(userService.getRole("1001")).thenReturn(UserRoleEnum.NORMAL);
        when(userService.getRole("2002")).thenReturn(UserRoleEnum.VIP);

        TieredModelRouter router = new TieredModelRouter(tieredProps);
        router.setUserService(userService);
        router.setClock(mutableClock);

        ModelProviders modelProviders = new ModelProviders(List.of(testProvider), prefProps, new LocalCacheManager());
        modelProviders.setTieredModelRouter(router);

        // 1. 免费用户路由到 free-lite，VIP 用户路由到 vip-flagship
        ChatModel freeModel = (ChatModel) modelProviders.getModel("1001", ModelConfig.ModelType.TEXT);
        ChatModel vipModel = (ChatModel) modelProviders.getModel("2002", ModelConfig.ModelType.TEXT);

        assertThat(freeModel.call(new Prompt("hi")).getResult().getOutput().getText()).isEqualTo("from-free-lite");
        assertThat(vipModel.call(new Prompt("hi")).getResult().getOutput().getText()).isEqualTo("from-vip-flagship");

        // 2. 主供应商故障：连续 2 次失败（1 次 sync + 1 次 stream）均无缝切换到 backup-plus，并打开熔断器
        primaryHealthy.set(false);
        primaryInvocations.set(0);

        String syncFailover = vipModel.call(new Prompt("retry-1")).getResult().getOutput().getText();
        String streamFailover = vipModel.stream(new Prompt("retry-2"))
                .map(r -> r.getResult().getOutput().getText())
                .blockFirst();
        assertThat(syncFailover).isEqualTo("from-backup-plus");
        assertThat(streamFailover).isEqualTo("from-backup-plus");
        assertThat(router.isCircuitOpen("primary#vip-flagship")).isTrue();
        assertThat(primaryInvocations.get()).isEqualTo(2);

        // 熔断打开期间第 3 次调用直接走健康 backup，不再触碰故障主节点
        String whileOpen = vipModel.call(new Prompt("fast-failover")).getResult().getOutput().getText();
        assertThat(whileOpen).isEqualTo("from-backup-plus");
        assertThat(primaryInvocations.get()).isEqualTo(2);

        // 3. 冷却时间推进 35 秒且主节点恢复健康，自动半开探测成功并关闭熔断器
        clockRef.set(Clock.offset(clockRef.get(), Duration.ofSeconds(35)));
        primaryHealthy.set(true);
        String recovered = vipModel.call(new Prompt("back-to-primary")).getResult().getOutput().getText();
        assertThat(recovered).isEqualTo("from-vip-flagship");
        assertThat(router.isCircuitOpen("primary#vip-flagship")).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void taskManagerIsolatesTenantRecurringJobIdAndTaskHandlerGroundsJobsWithChannelFailover() {
        // 1. TaskManager 周期任务 ID 租户隔离校验
        JobScheduler jobScheduler = mock(JobScheduler.class);
        StorageProvider storageProvider = mock(StorageProvider.class);
        TaskRepository taskRepository = mock(TaskRepository.class);

        when(taskRepository.save(any(RecurringTask.class))).thenAnswer(inv -> {
            RecurringTask rt = inv.getArgument(0);
            return new RecurringTask("rt-" + rt.getJobClawUserId(), rt.getName(), rt.getDescription(),
                    rt.getJobClawUserId(), rt.getCronExpression());
        });
        when(taskRepository.getRecurringTasksByUser("1001")).thenReturn(
                List.of(new RecurringTask("rt-1001", "daily-push", "杭州后端推送", "1001", "0 9 * * *")));

        TaskManager taskManager = new TaskManager(jobScheduler, storageProvider, taskRepository);
        taskManager.scheduleRecurrently("0 9 * * *", "daily-push", "杭州后端推送", "1001");
        taskManager.scheduleRecurrently("0 9 * * *", "daily-push", "北京算法推送", "2002");

        ArgumentCaptor<String> jobIdCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobScheduler, times(2)).<RecurringTaskHandler>scheduleRecurrently(
                jobIdCaptor.capture(), eq("0 9 * * *"), any(IocJobLambda.class));
        assertThat(jobIdCaptor.getAllValues()).containsExactly("1001:daily-push", "2002:daily-push");

        taskManager.deleteRecurringTask("daily-push", "1001");
        verify(jobScheduler).deleteRecurringJob("1001:daily-push");

        // 2. TaskHandler 注入真实职位库数据消除幻觉 + 主推送通道失败自动回退备用通道
        Task todoTask = new Task("task-99", "每日秋招岗位订阅", Instant.now(), Task.Status.todo,
                "推送最新 Java 校招岗位", "1001");
        when(taskRepository.getTaskById("task-99")).thenReturn(todoTask);
        when(taskRepository.save(any(Task.class))).thenAnswer(inv -> inv.getArgument(0));

        OcJobInfo sampleJob = stubJob(501L, "阿里云", "Java研发工程师", "杭州", "校招",
                "https://careers.aliyun.com/campus/position/501");
        IJobSearchService jobSearchService = mock(IJobSearchService.class);
        when(jobSearchService.findIncrementalJobs(any(), any(UserInterestRecommendReq.class), anyInt()))
                .thenReturn(List.of(sampleJob));

        AtomicReference<String> capturedTaskPrompt = new AtomicReference<>();
        AtomicReference<Set<String>> allowedUrlsDuringLlmCall = new AtomicReference<>(Set.of());
        LlmCaller llmCaller = mock(LlmCaller.class);
        when(llmCaller.call(any(), any(Prompt.class), eq(TaskHandler.TaskResult.class))).thenAnswer(inv -> {
            Prompt p = inv.getArgument(1);
            capturedTaskPrompt.set(p.getContents());
            allowedUrlsDuringLlmCall.set(Set.copyOf(GuardrailContext.currentOrInit().getAllowedUrls()));
            return new TaskHandler.TaskResult(
                    Task.Status.completed,
                    "今日上新：阿里云 Java研发工程师（杭州），投递：https://careers.aliyun.com/campus/position/501"
            );
        });

        AiUserPreferenceProperties.UserPreferenceEntry userPref = new AiUserPreferenceProperties.UserPreferenceEntry();
        userPref.setUserId("1001");
        userPref.setChannels(List.of("broken-feishu"));
        AiUserPreferenceProperties prefProps = new AiUserPreferenceProperties();
        prefProps.setPreference(List.of(userPref));

        ChannelRegistry channelRegistry = new ChannelRegistry();
        channelRegistry.registerChannel(new Channel() {
            @Override
            public String name() {
                return "jobclaw-websocket";
            }

            @Override
            public ChannelConfig.ChannelEnum channel() {
                return ChannelConfig.ChannelEnum.WEBSOCKET;
            }

            @Override
            public void reportToAgent(ChannelReceiveMessage msg) {
            }

            @Override
            public boolean responseToUser(ChannelResponseMessage message) {
                return true;
            }
        });
        channelRegistry.refreshChannelHeartBeatInfo("1001", "jobclaw-websocket", o -> ChannelResponseMessage.builder().build());

        ChannelEventPublisher eventPublisher = mock(ChannelEventPublisher.class);
        // 主通道 broken-feishu 抛异常，备用在线通道 jobclaw-websocket 推送成功
        when(eventPublisher.publishProactiveMessage(anyString(), eq("1001"), eq("broken-feishu"), anyString()))
                .thenThrow(new RuntimeException("feishu webhook 500"));
        when(eventPublisher.publishProactiveMessage(anyString(), eq("1001"), eq("jobclaw-websocket"), anyString()))
                .thenReturn(true);

        TaskHandler handler = new TaskHandler(
                llmCaller, taskRepository, prefProps, eventPublisher, jobSearchService, channelRegistry);
        handler.executeTask("task-99");

        assertThat(capturedTaskPrompt.get())
                .contains("【职位库真实检索结果】")
                .contains("阿里云")
                .contains("https://careers.aliyun.com/campus/position/501");
        assertThat(allowedUrlsDuringLlmCall.get()).contains("https://careers.aliyun.com/campus/position/501");

        verify(eventPublisher).publishProactiveMessage(eq("TRSP_task-99"), eq("1001"), eq("broken-feishu"), anyString());
        verify(eventPublisher).publishProactiveMessage(eq("TRSP_task-99"), eq("1001"), eq("jobclaw-websocket"), anyString());

        // 3. 当职位库返回空结果时，提示词必须明确注入 0 条说明，防止模型无中生有
        when(jobSearchService.findIncrementalJobs(any(), any(), anyInt())).thenReturn(List.of());
        when(jobSearchService.recommend(any())).thenReturn(PageListVo.emptyVo());
        String emptyPrompt = handler.formatTaskForAgent(todoTask);
        assertThat(emptyPrompt).contains("共 0 条").contains("切勿编造任何岗位名称或链接");
    }

    private static AiUserPreferenceProperties.ModelDefinition modelDef(String name,
                                                                       ModelConfig.ModelType type,
                                                                       String billingType,
                                                                       String inputPrice) {
        AiUserPreferenceProperties.ModelDefinition def = new AiUserPreferenceProperties.ModelDefinition();
        def.setName(name);
        def.setType(type);
        def.setBillingType(billingType);
        def.setInputPricePerMillionTokens(new BigDecimal(inputPrice));
        return def;
    }

    private static OcJobInfo stubJob(Long id, String company, String position, String location,
                                     String recruitmentType, String link) {
        return new OcJobInfo() {
            @Override public Long getId() { return id; }
            @Override public Long getDraftId() { return null; }
            @Override public String getCompanyName() { return company; }
            @Override public String getCompanyType() { return "互联网"; }
            @Override public String getCompanyIndustry() { return "IT"; }
            @Override public String getJobLocation() { return location; }
            @Override public String getRecruitmentType() { return recruitmentType; }
            @Override public String getRecruitmentTarget() { return "2026届"; }
            @Override public String getPosition() { return position; }
            @Override public String getDeliveryProgress() { return "进行中"; }
            @Override public Date getLastUpdatedTime() { return new Date(); }
            @Override public String getDeadline() { return "2026-06-30"; }
            @Override public String getRelatedLink() { return link; }
            @Override public String getJobAnnouncement() { return ""; }
            @Override public String getInternalReferralCode() { return ""; }
            @Override public String getRemarks() { return ""; }
            @Override public Integer getState() { return 1; }
            @Override public Date getCreateTime() { return new Date(); }
            @Override public Date getUpdateTime() { return new Date(); }
        };
    }
}
