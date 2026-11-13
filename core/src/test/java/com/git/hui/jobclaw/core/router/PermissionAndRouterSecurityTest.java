package com.git.hui.jobclaw.core.router;

import com.git.hui.jobclaw.core.agent.BizAgent;
import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.models.LlmRspCell;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.bus.ChannelEventPublisher;
import com.git.hui.jobclaw.core.bus.event.MessageReceivedEvent;
import com.git.hui.jobclaw.core.channel.AbsChannel;
import com.git.hui.jobclaw.core.channel.ChannelConfig;
import com.git.hui.jobclaw.core.channel.ChannelMsgAdapter;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.channel.ChannelRegistry;
import com.git.hui.jobclaw.core.channel.ChannelResponseMessage;
import com.git.hui.jobclaw.core.cli.SwitchAgentCommandHandler;
import com.git.hui.jobclaw.core.cli.SystemCommandDispatcher;
import com.git.hui.jobclaw.core.configuration.ConfigurationManager;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import com.git.hui.jobclaw.core.router.intent.classifier.KeywordIntentClassifier;
import com.git.hui.jobclaw.core.router.intent.impl.DefaultAgentRegistry;
import com.git.hui.jobclaw.core.router.intent.impl.IntentBasedAgentRouter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ByteArrayResource;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PermissionAndRouterSecurityTest {

    @AfterEach
    void tearDown() {
        ReqInfoContext.clear();
    }

    @Test
    void vipPermissionAllowsVipAndAdminWhileBlockingNormal() {
        assertThat(AgentPermission.VIP.enabled(UserRoleEnum.NORMAL)).isFalse();
        assertThat(AgentPermission.VIP.enabled(UserRoleEnum.VIP)).isTrue();
        assertThat(AgentPermission.VIP.enabled(UserRoleEnum.ADMIN)).isTrue();

        assertThat(AgentPermission.ADMIN.enabled(UserRoleEnum.NORMAL)).isFalse();
        assertThat(AgentPermission.ADMIN.enabled(UserRoleEnum.VIP)).isFalse();
        assertThat(AgentPermission.ADMIN.enabled(UserRoleEnum.ADMIN)).isTrue();

        assertThat(AgentPermission.TOTAL.enabled(UserRoleEnum.NORMAL)).isTrue();
    }

    @Test
    void registryAndKeywordClassifierEnforceRoleAndV3Intents() {
        DefaultAgentRegistry registry = new DefaultAgentRegistry();
        BizAgent defaultAgent = stubAgent(PresetAgentIntro.DEFAULT, AgentPermission.TOTAL, msg -> "default");
        BizAgent mockInterviewAgent = stubAgent(PresetAgentIntro.MOCK_INTERVIEW, AgentPermission.VIP, msg -> "interview-ok");
        BizAgent collectAgent = stubAgent(PresetAgentIntro.COLLECT, AgentPermission.ADMIN, msg -> "collect-ok");
        BizAgent jobMatchAgent = stubAgent(PresetAgentIntro.JOB_MATCH, AgentPermission.TOTAL, msg -> "match-ok");
        registry.register(defaultAgent);
        registry.register(mockInterviewAgent);
        registry.register(collectAgent);
        registry.register(jobMatchAgent);

        assertThat(registry.getAgentsForIntent(PresetAgentIntro.MOCK_INTERVIEW, UserRoleEnum.NORMAL)).isEmpty();
        assertThat(registry.getAgentsForIntent(PresetAgentIntro.MOCK_INTERVIEW, UserRoleEnum.VIP))
                .containsExactly(mockInterviewAgent);
        assertThat(registry.getAgentsForIntent(PresetAgentIntro.MOCK_INTERVIEW, UserRoleEnum.ADMIN))
                .containsExactly(mockInterviewAgent);

        // COLLECT 对 NORMAL/VIP 被拒绝主 Agent，仅退回 DEFAULT 候选，且 findDeniedAgentForIntent 准确识别被拒主 Agent
        assertThat(registry.findDeniedAgentForIntent(PresetAgentIntro.COLLECT, UserRoleEnum.NORMAL))
                .contains(collectAgent);
        assertThat(registry.findDeniedAgentForIntent(PresetAgentIntro.COLLECT, UserRoleEnum.ADMIN))
                .isEmpty();

        SystemCommandDispatcher dispatcher = new SystemCommandDispatcher(List.of());
        KeywordIntentClassifier classifier = new KeywordIntentClassifier(dispatcher);
        UserConversationInfo dummyConv = new UserConversationInfo("101", "ws", "u101", false);
        assertThat(classifier.classify(dummyConv, "帮我开始一场后端模拟面试", List.of()).intentType())
                .isEqualTo(PresetAgentIntro.MOCK_INTERVIEW);
        assertThat(classifier.classify(dummyConv, "帮我诊断简历匹配度并指出差距", List.of()).intentType())
                .isEqualTo(PresetAgentIntro.JOB_MATCH);
        assertThat(classifier.classify(dummyConv, "/interview", List.of()).intentType())
                .isEqualTo(PresetAgentIntro.MOCK_INTERVIEW);
        assertThat(classifier.classify(dummyConv, "/match", List.of()).intentType())
                .isEqualTo(PresetAgentIntro.JOB_MATCH);
    }

    @Test
    void msgRouterBlocksUnauthorizedAgentAccessAndFormatsQuotaGuidance() {
        DefaultAgentRegistry registry = new DefaultAgentRegistry();
        AtomicInteger interviewInvokeCount = new AtomicInteger();
        AtomicInteger collectInvokeCount = new AtomicInteger();

        BizAgent defaultAgent = stubAgent(PresetAgentIntro.DEFAULT, AgentPermission.TOTAL, msg -> "default-ok");
        BizAgent mockInterviewAgent = stubAgent(PresetAgentIntro.MOCK_INTERVIEW, AgentPermission.VIP, msg -> {
            interviewInvokeCount.incrementAndGet();
            return "欢迎进入模拟面试";
        });
        BizAgent collectAgent = stubAgent(PresetAgentIntro.COLLECT, AgentPermission.ADMIN, msg -> {
            collectInvokeCount.incrementAndGet();
            return "职位抓取已启动";
        });
        BizAgent quotaExhaustedAgent = stubAgent(PresetAgentIntro.RECOMMEND, AgentPermission.TOTAL, msg -> {
            throw new BizException(StatusEnum.QUOTA_EXHAUSTED);
        });
        registry.register(defaultAgent);
        registry.register(mockInterviewAgent);
        registry.register(collectAgent);
        registry.register(quotaExhaustedAgent);

        SimpleSessionBinder sessionBinder = new SimpleSessionBinder();
        SwitchAgentCommandHandler switchHandler = new SwitchAgentCommandHandler(sessionBinder, registry);
        SystemCommandDispatcher commandDispatcher = new SystemCommandDispatcher(List.of(switchHandler));
        KeywordIntentClassifier classifier = new KeywordIntentClassifier(commandDispatcher);
        IntentBasedAgentRouter agentRouter = new IntentBasedAgentRouter(registry, sessionBinder);

        ChannelEventPublisher publisher = mock(ChannelEventPublisher.class);
        LlmCaller llmCaller = mock(LlmCaller.class);
        IIdentityAgent identityAgent = mock(IIdentityAgent.class);
        when(identityAgent.triggerToCollectIdentity(any(), any())).thenReturn(false);

        IUserService userService = mock(IUserService.class);
        when(userService.getRole(eq("101"))).thenReturn(UserRoleEnum.NORMAL);
        when(userService.getRole(eq("202"))).thenReturn(UserRoleEnum.VIP);
        registry.setUserService(userService);

        MsgRouter msgRouter = new MsgRouter(
                new ChannelRegistry(),
                publisher,
                llmCaller,
                identityAgent,
                classifier,
                agentRouter,
                sessionBinder,
                registry,
                commandDispatcher
        );
        msgRouter.setUserService(userService);

        // 1. 普通用户请求模拟面试（VIP 专属）：拦截并返回升级引导，严禁调用 Agent 或回退 LLM
        ChannelReceiveMessage normalInterviewMsg = ChannelReceiveMessage.builder()
                .msgId("m-1")
                .channel("ws")
                .fromUserId("u101")
                .jobClawUserId("101")
                .message("帮我来一场 Java 模拟面试")
                .build();
        msgRouter.onMessageReceived(new MessageReceivedEvent(this, "m-1", normalInterviewMsg, true));

        assertThat(interviewInvokeCount.get()).isZero();
        assertThat(sessionBinder.getBoundAgentId("101", "u101")).isEmpty();
        verify(llmCaller, never()).call(any(), any());

        // 2. 普通用户请求管理后台采集（ADMIN 专属）：拦截并返回管理员权限提示，不静默退化到 defaultAgent
        ChannelReceiveMessage normalCollectMsg = ChannelReceiveMessage.builder()
                .msgId("m-2")
                .channel("ws")
                .fromUserId("u101")
                .jobClawUserId("101")
                .message("抓取这个校招岗位")
                .build();
        msgRouter.onMessageReceived(new MessageReceivedEvent(this, "m-2", normalCollectMsg, true));
        assertThat(collectInvokeCount.get()).isZero();

        // 3. 普通用户尝试通过 /agent MockInterviewAgent 手动切换：同样被拦截且不绑定会话
        ChannelReceiveMessage switchCmdMsg = ChannelReceiveMessage.builder()
                .msgId("m-3")
                .channel("ws")
                .fromUserId("u101")
                .jobClawUserId("101")
                .message("/agent MockInterviewAgent")
                .build();
        msgRouter.onMessageReceived(new MessageReceivedEvent(this, "m-3", switchCmdMsg, true));
        assertThat(sessionBinder.getBoundAgentId("101", "u101")).isEmpty();

        // 4. VIP 用户请求模拟面试：正常放行并绑定会话
        ChannelReceiveMessage vipInterviewMsg = ChannelReceiveMessage.builder()
                .msgId("m-4")
                .channel("ws")
                .fromUserId("u202")
                .jobClawUserId("202")
                .message("帮我来一场 Java 模拟面试")
                .build();
        msgRouter.onMessageReceived(new MessageReceivedEvent(this, "m-4", vipInterviewMsg, true));
        assertThat(interviewInvokeCount.get()).isEqualTo(1);
        assertThat(sessionBinder.getBoundAgentId("202", "u202")).contains(PresetAgentIntro.MOCK_INTERVIEW.getAgentId());

        // 5. 配额耗尽异常在 MsgRouter 被捕获并推送友好引导文案（不触发 fallbackToLlm 二次扣费）
        ChannelReceiveMessage quotaMsg = ChannelReceiveMessage.builder()
                .msgId("m-5")
                .channel("ws")
                .fromUserId("u101")
                .jobClawUserId("101")
                .message("帮我推荐合适的岗位")
                .build();
        msgRouter.onMessageReceived(new MessageReceivedEvent(this, "m-5", quotaMsg, true));
        verify(llmCaller, never()).call(any(), any());

        ArgumentCaptor<ChannelResponseMessage> rspCaptor = ArgumentCaptor.forClass(ChannelResponseMessage.class);
        verify(publisher, times(5)).publishMessageResponse(any(), any(), eq("ws"), rspCaptor.capture());
        List<ChannelResponseMessage> responses = rspCaptor.getAllValues();
        assertThat(responses.get(0).getContent()).contains("VIP 会员专享");
        assertThat(responses.get(1).getContent()).contains("管理员");
        assertThat(responses.get(2).getContent()).contains("更高账号权限");
        assertThat(responses.get(3).getContent()).isEqualTo("欢迎进入模拟面试");
        assertThat(responses.get(4).getContent()).isEqualTo(StatusEnum.QUOTA_EXHAUSTED.getMsg());
    }

    @Test
    void absChannelDeduplicatesConcurrentWebhookRetriesByMsgId() throws InterruptedException {
        ChannelEventPublisher publisher = mock(ChannelEventPublisher.class);
        TestWebhookChannel channel = new TestWebhookChannel(publisher);

        int deliveries = 12;
        ExecutorService pool = Executors.newFixedThreadPool(deliveries);
        CountDownLatch ready = new CountDownLatch(deliveries);
        CountDownLatch start = new CountDownLatch(1);

        for (int i = 0; i < deliveries; i++) {
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    ChannelMsgAdapter.MsgWrapper<String> wrapper = ChannelMsgAdapter.MsgWrapper.<String>builder()
                            .jobClawUserId("888")
                            .msg("feishu-retry-msg-001|你好")
                            .build();
                    channel.processMessage(wrapper);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        // 12 次相同 msgId 并发重试推送，仅触发 1 次下游 publishMessageReceived
        verify(publisher, times(1)).publishMessageReceived(eq("feishu-mock"), any(), eq(true));

        // 新 msgId 正常放行
        channel.processMessage(ChannelMsgAdapter.MsgWrapper.<String>builder()
                .jobClawUserId("888")
                .msg("feishu-retry-msg-002|第二条消息")
                .build());
        verify(publisher, times(2)).publishMessageReceived(eq("feishu-mock"), any(), eq(true));
    }

    private static BizAgent stubAgent(PresetAgentIntro intro,
                                      AgentPermission permission,
                                      Function<ChannelReceiveMessage, String> handler) {
        return new BizAgent() {
            @Override
            public AgentPermission permission() {
                return permission;
            }

            @Override
            public AgentIntro getAgentIntro() {
                return intro;
            }

            @Override
            public String process(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
                return handler.apply(message);
            }

            @Override
            public Flux<LlmRspCell> stream(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
                return Flux.just(new LlmRspCell(null, handler.apply(message), null));
            }
        };
    }

    private static final class SimpleSessionBinder implements SessionAgentBinder {
        private final Map<String, BoundAgentInfo> store = new ConcurrentHashMap<>();

        @Override
        public void bind(String jobClawUserId, String sessionId, String agentId) {
            store.put(jobClawUserId + ":" + sessionId,
                    new BoundAgentInfo(agentId, Instant.now(), Instant.now().plusSeconds(3600)));
        }

        @Override
        public Optional<BoundAgentInfo> getBoundAgent(String jobClawUserId, String sessionId) {
            return Optional.ofNullable(store.get(jobClawUserId + ":" + sessionId));
        }

        @Override
        public void unbind(String jobClawUserId, String sessionId) {
            store.remove(jobClawUserId + ":" + sessionId);
        }

        @Override
        public boolean needsIntentRecognition(String jobClawUserId, String sessionId, String userMessage) {
            return userMessage != null && userMessage.startsWith("/reset")
                    || getBoundAgent(jobClawUserId, sessionId).isEmpty();
        }

        @Override
        public List<IntentHistoryItem> getIntentHistory(String jobClawUserId, String sessionId) {
            return new ArrayList<>();
        }
    }

    private static final class TestWebhookChannel extends AbsChannel<String> {

        TestWebhookChannel(ChannelEventPublisher publisher) {
            super(new ByteArrayResource(new byte[0]), new ChannelRegistry(), publisher, mock(ConfigurationManager.class));
        }

        @Override
        public String name() {
            return "feishu-mock";
        }

        @Override
        public ChannelConfig.ChannelEnum channel() {
            return ChannelConfig.ChannelEnum.FEI_SHU;
        }

        @Override
        public boolean responseToUser(ChannelResponseMessage message) {
            return true;
        }

        @Override
        public ChannelReceiveMessage adaptToReceive(MsgWrapper<String> wrapper) {
            String[] parts = wrapper.getMsg().split("\\|", 2);
            return ChannelReceiveMessage.builder()
                    .msgId(parts[0])
                    .channel(name())
                    .jobClawUserId(wrapper.getJobClawUserId())
                    .fromUserId("open_id_1")
                    .message(parts.length > 1 ? parts[1] : "")
                    .build();
        }

        @Override
        public boolean saveHeartBeatConfig(MsgWrapper<String> wrapper, boolean force) {
            return false;
        }

        @Override
        public Function<Object, ChannelResponseMessage> buildHeartBeatCallback(String jobClawUserId) {
            return o -> null;
        }

        @Override
        public void activeChannelAccounts() {
        }
    }
}
