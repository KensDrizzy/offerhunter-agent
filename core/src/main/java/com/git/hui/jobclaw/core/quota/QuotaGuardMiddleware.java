package com.git.hui.jobclaw.core.quota;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActMiddleware;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ReAct 算力配额守卫中间件：
 * - setContext：调用前预占额度，不足抛出 BizException(QUOTA_EXHAUSTED)
 * - afterReasoning：累加每轮迭代真实输入输出 Token
 * - onComplete：按实际消耗多退少补结算
 * - onError：异常冲正释放冻结额度
 */
@Slf4j
@Order(10)
@Component
public class QuotaGuardMiddleware implements ReActMiddleware {

    private final QuotaManager quotaManager;
    private final ModelProviders modelProviders;
    private final QuotaProperties properties;
    private final Cache<String, QuotaInvocationState> stateCache;

    public QuotaGuardMiddleware(QuotaManager quotaManager,
                                ModelProviders modelProviders,
                                QuotaProperties properties) {
        this.quotaManager = quotaManager;
        this.modelProviders = modelProviders;
        this.properties = properties;
        this.stateCache = CacheBuilder.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(30))
                .maximumSize(10_000)
                .build();
    }

    // AI-GENERATED AIDEV-NOTE: ReAct 推理前预占配额，结束时汇总多轮迭代真实 Usage 结算或冲正
    @Override
    public void setContext(ChatClientRequest request, String chatId) {
        if (!properties.isEnabled() || quotaManager == null || request == null) {
            return;
        }
        UserConversationInfo user = extractUser(request);
        if (user == null || user.jobClawUserId() == null || user.jobClawUserId().isBlank()
                || "system".equalsIgnoreCase(user.channel())) {
            return;
        }

        String userId = user.jobClawUserId();
        String agentId = user.agent() != null ? user.agent() : "core_call";
        String modelKey = resolveModelKey(userId);
        long estimatedTokens = estimateMaxTokens(request);

        QuotaManager.QuotaTicket ticket = quotaManager.reserve(
                new QuotaManager.QuotaReserveReq(chatId, userId, agentId, modelKey, estimatedTokens)
        );
        if (!ticket.allowed()) {
            throw new BizException(StatusEnum.QUOTA_EXHAUSTED);
        }
        stateCache.put(chatId, new QuotaInvocationState(userId, modelKey, estimatePromptTokens(request)));
    }

    @Override
    public void afterReasoning(ChatResponse response, int iter, String chatId) {
        QuotaInvocationState state = stateCache.getIfPresent(chatId);
        if (state == null || response == null) {
            return;
        }
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            var usage = response.getMetadata().getUsage();
            long in = usage.getPromptTokens() != null ? usage.getPromptTokens().longValue() : 0L;
            long out = usage.getCompletionTokens() != null ? usage.getCompletionTokens().longValue() : 0L;
            if (in > 0 || out > 0) {
                state.inputTokens.addAndGet(in);
                state.outputTokens.addAndGet(out);
                state.usageReported.set(true);
                return;
            }
        }
        // 未返回标准 Usage 元数据时，按响应文本长度做保底估算，避免零扣费漏账
        if (response.getResult() != null && response.getResult().getOutput() != null) {
            String text = response.getResult().getOutput().getText();
            if (text != null && !text.isEmpty()) {
                state.fallbackOutputTokens.addAndGet(Math.max(1L, text.length()));
            }
        }
    }

    @Override
    public void onComplete(int totalIters, String finalResponse, String chatId) {
        QuotaInvocationState state = stateCache.getIfPresent(chatId);
        if (state == null) {
            return;
        }
        stateCache.invalidate(chatId);
        long actualIn = state.usageReported.get() ? state.inputTokens.get() : state.estimatedPromptTokens;
        long actualOut = state.usageReported.get() ? state.outputTokens.get()
                : (state.fallbackOutputTokens.get() > 0 ? state.fallbackOutputTokens.get()
                : (finalResponse != null ? finalResponse.length() : 0L));
        String latestModelKey = resolveModelKey(state.userId);
        String effectiveModelKey = !"unknown".equals(latestModelKey) ? latestModelKey : state.modelKey;
        quotaManager.settle(chatId, actualIn, actualOut, effectiveModelKey);
    }

    @Override
    public void onError(Exception error, int iter, String chatId) {
        QuotaInvocationState state = stateCache.getIfPresent(chatId);
        if (state == null) {
            return;
        }
        stateCache.invalidate(chatId);
        String reason = error != null && error.getMessage() != null ? error.getMessage() : "invocation_error";
        quotaManager.release(chatId, reason);
    }

    private String resolveModelKey(String userId) {
        if (modelProviders == null) {
            return "unknown";
        }
        ModelConfig.ModelInfo info = modelProviders.currentModelInfo(userId);
        if (info != null && info.getProvider() != null && info.getModelName() != null) {
            return info.getProvider() + "#" + info.getModelName();
        }
        return "unknown";
    }

    private long estimateMaxTokens(ChatClientRequest request) {
        long promptTokens = estimatePromptTokens(request);
        long base = properties.getDefaultEstimatedMaxTokens();
        ChatOptions options = request.prompt() != null ? request.prompt().getOptions() : null;
        if (options != null && options.getMaxTokens() != null && options.getMaxTokens() > 0) {
            return Math.min(base, promptTokens + options.getMaxTokens());
        }
        return Math.max(base, promptTokens + 512L);
    }

    private long estimatePromptTokens(ChatClientRequest request) {
        if (request == null || request.prompt() == null || request.prompt().getInstructions() == null) {
            return 0L;
        }
        long chars = 0L;
        for (Message m : request.prompt().getInstructions()) {
            if (m != null && m.getText() != null) {
                chars += m.getText().length();
            }
        }
        return Math.max(16L, chars);
    }

    public static UserConversationInfo extractUser(ChatClientRequest request) {
        if (request == null) {
            return null;
        }
        if (request.prompt() != null && request.prompt().getOptions() instanceof ToolCallingChatOptions tco) {
            Map<String, Object> toolCtx = tco.getToolContext();
            if (toolCtx != null && toolCtx.get("user") instanceof UserConversationInfo u) {
                return u;
            }
        }
        Map<String, Object> advisorCtx = request.context();
        if (advisorCtx != null && advisorCtx.get("user") instanceof UserConversationInfo u) {
            return u;
        }
        return null;
    }

    private static final class QuotaInvocationState {
        final String userId;
        final String modelKey;
        final long estimatedPromptTokens;
        final AtomicLong inputTokens = new AtomicLong();
        final AtomicLong outputTokens = new AtomicLong();
        final AtomicLong fallbackOutputTokens = new AtomicLong();
        final AtomicBoolean usageReported = new AtomicBoolean(false);

        QuotaInvocationState(String userId, String modelKey, long estimatedPromptTokens) {
            this.userId = userId;
            this.modelKey = modelKey;
            this.estimatedPromptTokens = estimatedPromptTokens;
        }
    }
}
