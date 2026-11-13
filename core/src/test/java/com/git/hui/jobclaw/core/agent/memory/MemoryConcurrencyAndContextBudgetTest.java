package com.git.hui.jobclaw.core.agent.memory;

import com.alibaba.ttl.threadpool.TtlExecutors;
import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.memory.archive.ArchiveProperties;
import com.git.hui.jobclaw.core.agent.memory.archive.ConversationArchiveRepository;
import com.git.hui.jobclaw.core.agent.memory.archive.SessionSummarizer;
import com.git.hui.jobclaw.core.agent.memory.episodic.EpisodicFact;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.monitor.GenAiTracingMiddleware;
import com.git.hui.jobclaw.core.monitor.GenAiTracingSupport;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.utils.files.YamlDocument;
import com.git.hui.jobclaw.core.utils.files.YamlParser;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemoryConcurrencyAndContextBudgetTest {

    @AfterEach
    void cleanup() {
        FileSystemChatMemoryRepository.clearCurrentQueryHint();
        GenAiTracingSupport.clearThreadLocal();
    }

    @Test
    void concurrentAppendAllPreservesAllMessagesAtomicallyAndRetrievesQueryAwareEpisodicFacts(
            @TempDir Path tempWorkspace) throws Exception {
        ContextWindowProperties props = new ContextWindowProperties();
        props.setTrimEnabled(true);
        props.setMaxMessages(40);
        props.setKeepRecent(10);
        props.setFilterShortMessages(false);
        props.setEpisodicEnabled(true);

        FileSystemResource wsResource = new FileSystemResource(tempWorkspace.toFile());
        SmartWindowChatMemory smartWindow = new SmartWindowChatMemory(props);
        LlmCaller mockCaller = mock(LlmCaller.class);

        ConversationArchiveRepository archiveRepo = new ConversationArchiveRepository(wsResource, new ArchiveProperties());
        SessionSummarizer summarizer = new SessionSummarizer(
                wsResource,
                props,
                new ByteArrayResource("summary: {conversation_history}".getBytes(StandardCharsets.UTF_8)),
                archiveRepo,
                mockCaller
        );
        FileSystemEpisodicMemory episodicMemory = new FileSystemEpisodicMemory(
                wsResource,
                props,
                new ByteArrayResource("extract: {conversation_history}".getBytes(StandardCharsets.UTF_8)),
                mockCaller
        );

        FileSystemChatMemoryRepository repo = new FileSystemChatMemoryRepository(
                wsResource,
                smartWindow,
                summarizer,
                mock(IIdentityAgent.class),
                props,
                episodicMemory,
                archiveRepo
        );

        UserConversationInfo convInfo = new UserConversationInfo("7001", "ws", "sessionA", false);
        String convId = convInfo.genId();

        // 1. 16 线程并发 appendAll 同一会话文件（每线程 2 条消息 = 共 32 条），验证零丢失、零 YAML 损坏、零残留 .tmp 文件
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    repo.appendAll(convId, List.of(
                            new UserMessage("并发用户提问-" + idx + "-微服务架构"),
                            new AssistantMessage("并发助手回答-" + idx + "-分布式缓存")
                    ));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        List<Message> rawPersisted = repo.loadRawMessages(convId);
        assertThat(rawPersisted).hasSize(32);

        try (Stream<Path> walk = Files.walk(tempWorkspace)) {
            List<Path> tmpFiles = walk.filter(p -> p.getFileName().toString().contains(".tmp.")).toList();
            assertThat(tmpFiles).isEmpty();
        }

        // 2. 验证 SessionSummarizer 读取真实 "summary" 字段（而非旧版误读 "createdAt"）+ 中文二元组查询感知情景记忆召回
        Path summaryFile = tempWorkspace.resolve("conversations/7001")
                .resolve("summary-ws-" + com.git.hui.jobclaw.core.utils.MD5Utils.md5("sessionA") + ".yaml");
        Files.createDirectories(summaryFile.getParent());
        Map<String, String> fm = new LinkedHashMap<>();
        fm.put("createdAt", "2026-04-20T00:00:00Z");
        fm.put("summary", "候选人已完成两轮项目梳理，意向城市为杭州与上海");
        Files.writeString(summaryFile, YamlParser.serialize(new YamlDocument(fm, "")));

        episodicMemory.addFacts("7001", List.of(
                EpisodicFact.of("preference", "期望在杭州投递阿里云与字节跳动 Java 后端岗位", "s1"),
                EpisodicFact.of("preference", "明确拒绝驻场外包岗位与纯前端岗位", "s2")
        ));

        // 携带“杭州 Java”查询提示读取会话记忆，验证排在首位的记忆命中杭州 Java 而非盲目返回无关项，且摘要内容准确
        FileSystemChatMemoryRepository.setCurrentQueryHint(new UserMessage("请问杭州有哪些 Java 后端研发机会？"));
        List<Message> loadedForQuery = repo.findByConversationId(convId);

        assertThat(loadedForQuery.get(0)).isInstanceOf(SystemMessage.class);
        assertThat(loadedForQuery.get(0).getText())
                .contains("[对话摘要]")
                .contains("候选人已完成两轮项目梳理")
                .doesNotContain("2026-04-20T00:00:00Z");

        assertThat(loadedForQuery.get(1)).isInstanceOf(SystemMessage.class);
        assertThat(loadedForQuery.get(1).getText())
                .contains("以下是关于该用户的历史记忆")
                .contains("期望在杭州投递阿里云与字节跳动 Java 后端岗位");
    }

    @Test
    void contextBudgetAdvisorOrdersSixLayersForPrefixCacheAndTrimsOldTurnsUnderTightBudget() {
        ContextWindowProperties props = new ContextWindowProperties();
        props.setMaxTokens(600);
        props.setEpisodicEnabled(true);

        IIdentityAgent identityAgent = mock(IIdentityAgent.class);
        when(identityAgent.buildSystemPrompt("8001")).thenReturn("学历：211硕士；技术栈：Java 21 / Spring Boot / MySQL");

        ContextBudgetAdvisor advisor = new ContextBudgetAdvisor(props, identityAgent, null, null);
        AtomicReference<List<Message>> capturedMessages = new AtomicReference<>(List.of());
        ChatModel capturingModel = prompt -> {
            capturedMessages.set(prompt.getInstructions());
            return new ChatResponse(List.of(new Generation(new AssistantMessage("预算组装完成"))));
        };

        UserConversationInfo user = new UserConversationInfo("8001", "ws", "conv-budget", false).setAgent("job_match");
        ChatClient client = ChatClient.builder(capturingModel)
                .defaultSystem("全局静态规则：始终使用中文并遵守真实性核验准则。")
                .defaultAdvisors(advisor)
                .build();

        // 构造多轮超长历史消息 + 当前最新提问，验证旧历史被裁剪但固定前缀六层顺序与最新提问严格保留
        List<Message> historyAndCurrent = new ArrayList<>();
        historyAndCurrent.add(new SystemMessage("[对话摘要] 以下是之前对话的摘要，请基于此继续对话：已讨论过简历排版优化。"));
        historyAndCurrent.add(new SystemMessage("以下是关于该用户的历史记忆，请参考这些信息来辅助回答：\n- [decision] 优先冲刺秋招研发岗"));
        for (int i = 0; i < 12; i++) {
            String verbose = "早期历史轮次-" + i + "-" + "详细项目经历描述与长文本上下文占位内容".repeat(6);
            historyAndCurrent.add(new UserMessage(verbose));
            historyAndCurrent.add(new AssistantMessage("早期历史回复-" + i + "-" + "调优方案说明与指标对比".repeat(6)));
        }
        historyAndCurrent.add(new UserMessage("当前最新提问：请结合我的画像评估美团后端岗匹配度"));

        String out = client.prompt()
                .messages(historyAndCurrent)
                .advisors(a -> a.param("user", user)
                        .param(ContextBudgetAdvisor.CTX_ROLE_INSTRUCTIONS, "角色指令：你是简历与岗位匹配度诊断专家。"))
                .call()
                .content();
        assertThat(out).isEqualTo("预算组装完成");

        List<Message> sent = capturedMessages.get();
        assertThat(sent).isNotEmpty();
        assertThat(sent.get(0)).isInstanceOf(SystemMessage.class);

        String mergedSystem = sent.get(0).getText();
        int idxLayer1 = mergedSystem.indexOf("<!-- Layer1:StaticRules -->");
        int idxLayer2 = mergedSystem.indexOf("<!-- Layer2:RoleInstructions -->");
        int idxLayer3 = mergedSystem.indexOf("<!-- Layer3:UserProfile -->");
        int idxLayer4 = mergedSystem.indexOf("<!-- Layer4:SessionSummary -->");
        int idxLayer5 = mergedSystem.indexOf("<!-- Layer5:EpisodicMemory -->");

        assertThat(idxLayer1).isGreaterThanOrEqualTo(0);
        assertThat(idxLayer2).isGreaterThan(idxLayer1);
        assertThat(idxLayer3).isGreaterThan(idxLayer2);
        assertThat(idxLayer4).isGreaterThan(idxLayer3);
        assertThat(idxLayer5).isGreaterThan(idxLayer4);

        // 12 轮历史（24 条）在 600 Token 预算下必须被裁剪，同时最新一条 UserMessage 必须完整保留在末尾
        assertThat(sent.size()).isLessThan(16);
        assertThat(sent.get(sent.size() - 1).getText()).contains("当前最新提问：请结合我的画像评估美团后端岗匹配度");
    }

    @Test
    void genAiTracingPropagatesParentChildSpansAcrossAsyncThreads() throws Exception {
        ObservationRegistry registry = ObservationRegistry.create();
        List<Observation.Context> finishedContexts = Collections.synchronizedList(new ArrayList<>());
        registry.observationConfig().observationHandler(new ObservationHandler<>() {
            @Override
            public boolean supportsContext(Observation.Context context) {
                return true;
            }

            @Override
            public void onStop(Observation.Context context) {
                finishedContexts.add(context);
            }
        });

        GenAiTracingSupport tracingSupport = new GenAiTracingSupport(registry);
        ModelProviders modelProviders = mock(ModelProviders.class);
        ModelConfig.ModelInfo info = ModelConfig.ModelInfo.builder()
                .provider("deepseek")
                .modelName("deepseek-chat")
                .build();
        when(modelProviders.currentModelInfo(any())).thenReturn(info);

        GenAiTracingMiddleware tracingMiddleware = new GenAiTracingMiddleware(tracingSupport, modelProviders);

        AtomicInteger step = new AtomicInteger();
        ChatModel reactModel = prompt -> {
            if (step.getAndIncrement() == 0) {
                AssistantMessage.ToolCall tc = new AssistantMessage.ToolCall("tc-trace", "function", "pingDb", "{\"id\":1}");
                ChatResponseMetadata meta = ChatResponseMetadata.builder().usage(new DefaultUsage(30, 10, 40)).build();
                return new ChatResponse(List.of(new Generation(
                        AssistantMessage.builder().content("").toolCalls(List.of(tc)).build())), meta);
            }
            ChatResponseMetadata meta = ChatResponseMetadata.builder().usage(new DefaultUsage(50, 20, 70)).build();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("追踪完成"))), meta);
        };

        ToolCallback tool = FunctionToolCallback.builder("pingDb", (PingArg a) -> "pong-" + a.id())
                .description("ping database").inputType(PingArg.class).build();

        UserConversationInfo user = new UserConversationInfo("9001", "ws", "conv-trace", false).setAgent("job_match");
        ChatClient client = ChatClient.builder(reactModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolCallbacks(List.of(tool))
                        .toolContext(Map.of("user", user))
                        .build())
                .defaultAdvisors(ReActAdvisor.builder()
                        .chatModel(reactModel)
                        .tracingSupport(tracingSupport)
                        .addMiddleware(tracingMiddleware)
                        .build())
                .build();

        ExecutorService rawPool = Executors.newSingleThreadExecutor();
        ExecutorService ttlExecutor = TtlExecutors.getTtlExecutorService(rawPool);
        try {
            Observation previous = GenAiTracingSupport.currentParent();
            Observation routeObs = tracingSupport.startRouteObservation("9001", "conv-trace", "ws", "job_match");
            try {
                String res = CompletableFuture.supplyAsync(
                        () -> client.prompt("执行跨线程追踪验证").call().content(),
                        ttlExecutor
                ).get(5, TimeUnit.SECONDS);
                assertThat(res).isEqualTo("追踪完成");
            } finally {
                tracingSupport.finishRouteObservation(routeObs, previous, null);
            }
        } finally {
            rawPool.shutdownNow();
        }

        List<String> spanNames = finishedContexts.stream().map(Observation.Context::getName).toList();
        assertThat(spanNames).contains("gen_ai.agent.route", "gen_ai.chat.reasoning", "gen_ai.tool.execute");

        Observation.Context reasoningCtx = finishedContexts.stream()
                .filter(c -> "gen_ai.chat.reasoning".equals(c.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(reasoningCtx.getParentObservation()).isNotNull();
        assertThat(reasoningCtx.getLowCardinalityKeyValue(GenAiTracingSupport.TAG_GEN_AI_REQUEST_MODEL).getValue())
                .isEqualTo("deepseek-chat");
        assertThat(reasoningCtx.getHighCardinalityKeyValue(GenAiTracingSupport.TAG_GEN_AI_INPUT_TOKENS).getValue())
                .isEqualTo("30");

        Observation.Context toolCtx = finishedContexts.stream()
                .filter(c -> "gen_ai.tool.execute".equals(c.getName()))
                .findFirst()
                .orElseThrow();
        assertThat(toolCtx.getParentObservation()).isNotNull();
        assertThat(toolCtx.getLowCardinalityKeyValue(GenAiTracingSupport.TAG_GEN_AI_TOOL_NAME).getValue())
                .isEqualTo("pingDb");
    }

    public record PingArg(int id) {
    }
}
