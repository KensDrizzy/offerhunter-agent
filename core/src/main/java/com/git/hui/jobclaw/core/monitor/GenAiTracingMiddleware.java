package com.git.hui.jobclaw.core.monitor;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActMiddleware;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.quota.QuotaGuardMiddleware;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.micrometer.observation.Observation;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * ReAct 推理轮次级 OpenTelemetry GenAI Observation 中间件
 */
@Order(20)
@Component
public class GenAiTracingMiddleware implements ReActMiddleware {

    private final GenAiTracingSupport tracingSupport;
    private final ModelProviders modelProviders;
    private final Cache<String, TraceState> traceStates;

    public GenAiTracingMiddleware(GenAiTracingSupport tracingSupport, ModelProviders modelProviders) {
        this.tracingSupport = tracingSupport;
        this.modelProviders = modelProviders;
        this.traceStates = CacheBuilder.newBuilder()
                .expireAfterWrite(Duration.ofMinutes(30))
                .maximumSize(10_000)
                .build();
    }

    @Override
    public void setContext(ChatClientRequest request, String chatId) {
        UserConversationInfo user = QuotaGuardMiddleware.extractUser(request);
        String userId = user != null ? user.jobClawUserId() : "unknown";
        String conversationId = user != null ? user.genId() : chatId;
        String agentName = user != null && user.agent() != null ? user.agent() : "core_call";
        traceStates.put(chatId, new TraceState(userId, conversationId, agentName));
    }

    @Override
    public void beforeReasoning(List<Message> messages, int iter, String chatId) {
        TraceState state = traceStates.getIfPresent(chatId);
        if (state == null) {
            return;
        }
        ModelConfig.ModelInfo info = modelProviders != null ? modelProviders.currentModelInfo(state.userId) : null;
        String system = info != null ? info.getProvider() : "unknown";
        String modelName = info != null ? info.getModelName() : "unknown";
        state.activeIterationObs = tracingSupport.startReasoningObservation(
                system, modelName, state.agentName, state.userId, state.conversationId, iter
        );
    }

    @Override
    public void afterReasoning(ChatResponse response, int iter, String chatId) {
        TraceState state = traceStates.getIfPresent(chatId);
        if (state == null || state.activeIterationObs == null) {
            return;
        }
        Observation obs = state.activeIterationObs;
        state.activeIterationObs = null;
        if (response != null && response.getMetadata() != null && response.getMetadata().getUsage() != null) {
            var usage = response.getMetadata().getUsage();
            if (usage.getPromptTokens() != null) {
                obs.highCardinalityKeyValue(GenAiTracingSupport.TAG_GEN_AI_INPUT_TOKENS,
                        String.valueOf(usage.getPromptTokens()));
            }
            if (usage.getCompletionTokens() != null) {
                obs.highCardinalityKeyValue(GenAiTracingSupport.TAG_GEN_AI_OUTPUT_TOKENS,
                        String.valueOf(usage.getCompletionTokens()));
            }
        }
        obs.stop();
    }

    @Override
    public void onComplete(int totalIters, String finalResponse, String chatId) {
        TraceState state = traceStates.getIfPresent(chatId);
        if (state != null && state.activeIterationObs != null) {
            state.activeIterationObs.stop();
            state.activeIterationObs = null;
        }
        traceStates.invalidate(chatId);
    }

    @Override
    public void onError(Exception error, int iter, String chatId) {
        TraceState state = traceStates.getIfPresent(chatId);
        if (state != null && state.activeIterationObs != null) {
            state.activeIterationObs.error(error);
            state.activeIterationObs.stop();
            state.activeIterationObs = null;
        }
        traceStates.invalidate(chatId);
    }

    private static final class TraceState {
        final String userId;
        final String conversationId;
        final String agentName;
        volatile Observation activeIterationObs;

        TraceState(String userId, String conversationId, String agentName) {
            this.userId = userId;
            this.conversationId = conversationId;
            this.agentName = agentName;
        }
    }
}
