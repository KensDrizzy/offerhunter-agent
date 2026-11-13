package com.git.hui.jobclaw.core.quota;

import com.git.hui.jobclaw.core.agent.llm.SimpleLlmCaller;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.cache.LocalCacheManager;
import com.git.hui.jobclaw.core.monitor.LlmInvocationRecord;
import com.git.hui.jobclaw.core.monitor.LlmMonitorMiddleware;
import com.git.hui.jobclaw.core.monitor.LlmRequestRecord;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import reactor.core.publisher.Flux;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QuotaManagerAndGuardTest {

    @Test
    void threePhaseBucketPriorityAndIdempotency() {
        QuotaProperties props = new QuotaProperties();
        props.setDefaultDailyFreeTokens(1000L);
        InMemoryQuotaManager manager = new InMemoryQuotaManager(props);

        // 幂等发放 VIP 包与加油包
        assertThat(manager.grantPackage("order-001", "1001", "VIP_MONTHLY", 500L, 300L)).isTrue();
        assertThat(manager.grantPackage("order-001", "1001", "VIP_MONTHLY", 500L, 300L)).isFalse();

        QuotaManager.QuotaSnapshot initSnap = manager.queryBalance("1001");
        assertThat(initSnap.tierCode()).isEqualTo("VIP_MONTHLY");
        assertThat(initSnap.dailyRemaining()).isEqualTo(1000L);
        assertThat(initSnap.vipRemaining()).isEqualTo(500L);
        assertThat(initSnap.addonRemaining()).isEqualTo(300L);
        assertThat(initSnap.frozenTokens()).isZero();

        // 预占阶段 + 重复 invocationId 幂等
        QuotaManager.QuotaReserveReq reserveReq = new QuotaManager.QuotaReserveReq(
                "inv-1", "1001", "job_recommend", "deepseek#deepseek-chat", 1700L);
        QuotaManager.QuotaTicket t1 = manager.reserve(reserveReq);
        QuotaManager.QuotaTicket t1Dup = manager.reserve(reserveReq);
        assertThat(t1.allowed()).isTrue();
        assertThat(t1Dup.reservedTokens()).isEqualTo(1700L);
        assertThat(manager.queryBalance("1001").frozenTokens()).isEqualTo(1700L);

        // 结算阶段：消耗 1600（先扣免费 1000，再扣 VIP 500，最后扣加油包 100），多退少补解冻 1700
        manager.settle("inv-1", 1000L, 600L, "deepseek#deepseek-chat");
        // 重复结算与结算后冲正必须幂等无副作用
        manager.settle("inv-1", 1000L, 600L, "deepseek#deepseek-chat");
        manager.release("inv-1", "duplicate_release");

        QuotaManager.QuotaSnapshot afterSettle = manager.queryBalance("1001");
        assertThat(afterSettle.dailyRemaining()).isZero();
        assertThat(afterSettle.vipRemaining()).isZero();
        assertThat(afterSettle.addonRemaining()).isEqualTo(200L);
        assertThat(afterSettle.frozenTokens()).isZero();

        // 冲正阶段：预占 150 后因异常冲正，余额全额恢复
        QuotaManager.QuotaTicket t2 = manager.reserve(
                new QuotaManager.QuotaReserveReq("inv-2", "1001", "job_recommend", "deepseek#deepseek-chat", 150L));
        assertThat(t2.allowed()).isTrue();
        assertThat(manager.queryBalance("1001").frozenTokens()).isEqualTo(150L);

        manager.release("inv-2", "upstream_timeout");
        manager.release("inv-2", "upstream_timeout");
        manager.settle("inv-2", 80L, 40L, "deepseek#deepseek-chat");

        QuotaManager.QuotaSnapshot afterRelease = manager.queryBalance("1001");
        assertThat(afterRelease.addonRemaining()).isEqualTo(200L);
        assertThat(afterRelease.frozenTokens()).isZero();
    }

    @Test
    void lazyCrossDayDailyResetPreservesPackagesAndPreventsConcurrentOversell() throws InterruptedException {
        AtomicReference<Clock> mutableClock = new AtomicReference<>(
                Clock.fixed(Instant.parse("2026-04-20T10:00:00Z"), ZoneId.of("Asia/Shanghai")));
        Clock delegatingClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return mutableClock.get().getZone();
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return mutableClock.get().withZone(zone);
            }

            @Override
            public Instant instant() {
                return mutableClock.get().instant();
            }
        };

        QuotaProperties props = new QuotaProperties();
        props.setDefaultDailyFreeTokens(1000L);
        InMemoryQuotaManager manager = new InMemoryQuotaManager(props, delegatingClock);
        manager.grantPackage("addon-1", "2002", "FREE", 0L, 400L);

        // 16 并发线程同时争抢每次 300 Token 的预占（总额度 1400，最多允许 4 个成功 = 1200）
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger allowedCount = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    QuotaManager.QuotaTicket ticket = manager.reserve(
                            new QuotaManager.QuotaReserveReq("conc-" + idx, "2002", "chat", "m", 300L));
                    if (ticket.allowed()) {
                        allowedCount.incrementAndGet();
                        manager.settle("conc-" + idx, 200L, 100L, "m");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        assertThat(allowedCount.get()).isEqualTo(4);
        QuotaManager.QuotaSnapshot day1 = manager.queryBalance("2002");
        assertThat(day1.dailyRemaining()).isZero();
        assertThat(day1.addonRemaining()).isEqualTo(200L);

        // 跨天推进 24 小时后查询，每日免费额度惰性重置为 1000，加油包剩余 200 保留不变
        mutableClock.set(Clock.offset(mutableClock.get(), Duration.ofDays(1)));
        QuotaManager.QuotaSnapshot day2 = manager.queryBalance("2002");
        assertThat(day2.dailyRemaining()).isEqualTo(1000L);
        assertThat(day2.addonRemaining()).isEqualTo(200L);
    }

    @Test
    void quotaGuardMiddlewareBlocksExhaustedAndSettlesMultiTurnReActAndReleasesOnStreamError() {
        QuotaProperties props = new QuotaProperties();
        props.setDefaultDailyFreeTokens(3000L);
        props.setDefaultEstimatedMaxTokens(1000L);
        InMemoryQuotaManager quotaManager = new InMemoryQuotaManager(props);

        ModelProviders modelProviders = mock(ModelProviders.class);
        ModelConfig.ModelInfo info = ModelConfig.ModelInfo.builder()
                .provider("deepseek")
                .modelName("deepseek-chat")
                .build();
        when(modelProviders.currentModelInfo(any())).thenReturn(info);

        QuotaGuardMiddleware guard = new QuotaGuardMiddleware(quotaManager, modelProviders, props);

        // 1. ReAct 两轮迭代（第 1 轮调用工具 + 第 2 轮输出最终回复），验证累加结算真实 Usage
        AtomicInteger callStep = new AtomicInteger(0);
        ChatModel reactModel = prompt -> {
            int step = callStep.getAndIncrement();
            if (step == 0) {
                AssistantMessage.ToolCall tc = new AssistantMessage.ToolCall("tc-1", "function", "echoJob", "{\"city\":\"杭州\"}");
                AssistantMessage msg = AssistantMessage.builder().content("").toolCalls(List.of(tc)).build();
                ChatResponseMetadata meta = ChatResponseMetadata.builder().usage(new DefaultUsage(120, 30, 150)).build();
                return new ChatResponse(List.of(new Generation(msg)), meta);
            }
            ChatResponseMetadata meta = ChatResponseMetadata.builder().usage(new DefaultUsage(200, 80, 280)).build();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("杭州 Java 后端岗位已匹配完成"))), meta);
        };

        ToolCallback echoTool = FunctionToolCallback.builder("echoJob", (EchoReq req) -> "阿里云 Java 开发")
                .description("查询指定城市岗位")
                .inputType(EchoReq.class)
                .build();

        UserConversationInfo user = new UserConversationInfo("3003", "ws", "conv-1", false).setAgent("job_recommend");
        ChatClient reactClient = ChatClient.builder(reactModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolCallbacks(List.of(echoTool))
                        .toolContext(Map.of("user", user))
                        .build())
                .defaultAdvisors(ReActAdvisor.builder().chatModel(reactModel).addMiddleware(guard).build())
                .build();

        String content = reactClient.prompt("帮我找杭州的 Java 岗").call().content();
        assertThat(content).contains("杭州 Java 后端岗位已匹配完成");

        // 两轮累计实际消耗 = (120 + 30) + (200 + 80) = 430，剩余免费额度 = 3000 - 430 = 2570，冻结归零
        QuotaManager.QuotaSnapshot snapAfterReact = quotaManager.queryBalance("3003");
        assertThat(snapAfterReact.dailyRemaining()).isEqualTo(2570L);
        assertThat(snapAfterReact.frozenTokens()).isZero();

        // 2. 流式调用中途抛错，验证预占冻结额度被冲正释放
        ChatModel failingStreamModel = new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new IllegalStateException("sync unused");
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                ChatResponse chunk1 = new ChatResponse(List.of(new Generation(new AssistantMessage("半截回复"))));
                return Flux.concat(Flux.just(chunk1), Flux.error(new RuntimeException("network reset")));
            }
        };

        ChatClient streamClient = ChatClient.builder(failingStreamModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolContext(Map.of("user", user))
                        .build())
                .defaultAdvisors(ReActAdvisor.builder().chatModel(failingStreamModel).addMiddleware(guard).build())
                .build();

        assertThatThrownBy(() -> streamClient.prompt("继续分析").stream().chatResponse().collectList().block())
                .hasMessageContaining("network reset");
        QuotaManager.QuotaSnapshot snapAfterStreamError = quotaManager.queryBalance("3003");
        assertThat(snapAfterStreamError.dailyRemaining()).isEqualTo(2570L);
        assertThat(snapAfterStreamError.frozenTokens()).isZero();

        // 3. 余额不足时在调用大模型前直接抛出 QUOTA_EXHAUSTED，大模型零调用
        QuotaProperties lowProps = new QuotaProperties();
        lowProps.setDefaultDailyFreeTokens(100L);
        lowProps.setDefaultEstimatedMaxTokens(1000L);
        InMemoryQuotaManager lowQuotaManager = new InMemoryQuotaManager(lowProps);
        QuotaGuardMiddleware strictGuard = new QuotaGuardMiddleware(lowQuotaManager, modelProviders, lowProps);
        AtomicInteger invokedCounter = new AtomicInteger();
        ChatModel shouldNeverRunModel = p -> {
            invokedCounter.incrementAndGet();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("unexpected"))));
        };

        ChatClient blockedClient = ChatClient.builder(shouldNeverRunModel)
                .defaultOptions(ToolCallingChatOptions.builder()
                        .internalToolExecutionEnabled(false)
                        .toolContext(Map.of("user", user))
                        .build())
                .defaultAdvisors(ReActAdvisor.builder().chatModel(shouldNeverRunModel).addMiddleware(strictGuard).build())
                .build();

        assertThatThrownBy(() -> blockedClient.prompt(new Prompt(new UserMessage("测配额拦截"))).call().content())
                .isInstanceOf(BizException.class)
                .satisfies(ex -> assertThat(((BizException) ex).getCode()).isEqualTo(StatusEnum.QUOTA_EXHAUSTED.getCode()));
        assertThat(invokedCounter.get()).isZero();
    }

    @Test
    void simpleLlmCallerIntegratesQuotaGuardAndLlmMonitorEvents() {
        QuotaProperties props = new QuotaProperties();
        props.setDefaultDailyFreeTokens(5000L);
        props.setDefaultEstimatedMaxTokens(800L);
        InMemoryQuotaManager quotaManager = new InMemoryQuotaManager(props);

        ChatModel fakeModel = prompt -> {
            ChatResponseMetadata meta = ChatResponseMetadata.builder().usage(new DefaultUsage(60, 40, 100)).build();
            return new ChatResponse(List.of(new Generation(new AssistantMessage("{\"summary\":\"候选人熟悉高并发\"}"))), meta);
        };

        ModelProviders modelProviders = mock(ModelProviders.class);
        ModelConfig.ModelInfo info = ModelConfig.ModelInfo.builder()
                .provider("deepseek")
                .modelName("deepseek-chat")
                .build();
        when(modelProviders.getModel(eq("4004"), eq(ModelConfig.ModelType.TEXT))).thenReturn(fakeModel);
        when(modelProviders.currentModelInfo(eq("4004"))).thenReturn(info);

        List<Object> publishedEvents = Collections.synchronizedList(new ArrayList<>());
        LlmMonitorMiddleware monitorMiddleware = new LlmMonitorMiddleware(
                publishedEvents::add,
                new SimpleMeterRegistry(),
                new LocalCacheManager(),
                modelProviders
        );
        QuotaGuardMiddleware quotaMiddleware = new QuotaGuardMiddleware(quotaManager, modelProviders, props);

        SimpleLlmCaller caller = new SimpleLlmCaller(modelProviders);
        caller.setCustomMiddlewares(List.of(quotaMiddleware, monitorMiddleware));

        UserConversationInfo user = new UserConversationInfo("4004", "ws", "conv-simple", false).setAgent("identity_extract");
        SummaryDto dto = caller.call(user, new Prompt("提炼候选人亮点"), SummaryDto.class);

        assertThat(dto.summary()).isEqualTo("候选人熟悉高并发");
        assertThat(quotaManager.queryBalance("4004").dailyRemaining()).isEqualTo(4900L);
        assertThat(publishedEvents.stream().anyMatch(LlmRequestRecord.class::isInstance)).isTrue();
        assertThat(publishedEvents.stream().anyMatch(LlmInvocationRecord.class::isInstance)).isTrue();
    }

    public record EchoReq(String city) {
    }

    public record SummaryDto(String summary) {
    }
}
