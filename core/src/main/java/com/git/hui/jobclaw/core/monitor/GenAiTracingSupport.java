package com.git.hui.jobclaw.core.monitor;

import com.alibaba.ttl.TransmittableThreadLocal;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * 基于 Micrometer Observation + TransmittableThreadLocal 的跨异步线程 OpenTelemetry GenAI 语义追踪组件。
 * 统一挂载符合 gen_ai.* 规范的属性键，确保 @Async 路由、Reactor 流式迭代与工具调用父子 Span 不断裂。
 */
@Component
public class GenAiTracingSupport {

    public static final String TAG_GEN_AI_SYSTEM = "gen_ai.system";
    public static final String TAG_GEN_AI_OPERATION = "gen_ai.operation.name";
    public static final String TAG_GEN_AI_REQUEST_MODEL = "gen_ai.request.model";
    public static final String TAG_GEN_AI_AGENT_NAME = "gen_ai.agent.name";
    public static final String TAG_GEN_AI_TOOL_NAME = "gen_ai.tool.name";
    public static final String TAG_GEN_AI_USER_ID = "gen_ai.user.id";
    public static final String TAG_GEN_AI_CONVERSATION_ID = "gen_ai.conversation.id";
    public static final String TAG_GEN_AI_INPUT_TOKENS = "gen_ai.usage.input_tokens";
    public static final String TAG_GEN_AI_OUTPUT_TOKENS = "gen_ai.usage.output_tokens";

    private static final TransmittableThreadLocal<Observation> CURRENT_OBSERVATION = new TransmittableThreadLocal<>();

    private final ObservationRegistry observationRegistry;

    // AIDEV-NOTE: AI-GENERATED 显式选择支持可选 Registry 的生产构造器。
    @Autowired
    public GenAiTracingSupport(ObjectProvider<ObservationRegistry> registryProvider) {
        this.observationRegistry = registryProvider != null
                ? registryProvider.getIfAvailable(() -> ObservationRegistry.NOOP)
                : ObservationRegistry.NOOP;
    }

    public GenAiTracingSupport(ObservationRegistry observationRegistry) {
        this.observationRegistry = observationRegistry != null ? observationRegistry : ObservationRegistry.NOOP;
    }

    public ObservationRegistry getObservationRegistry() {
        return observationRegistry;
    }

    public static Observation currentParent() {
        return CURRENT_OBSERVATION.get();
    }

    // AI-GENERATED AIDEV-NOTE: TTL 传递父级 Observation，解决 @Async 与 Reactor 线程池切换导致 Trace 断链问题
    public Observation startRouteObservation(String userId, String conversationId, String channel, String agentName) {
        Observation parent = CURRENT_OBSERVATION.get();
        Observation obs = Observation.createNotStarted("gen_ai.agent.route", observationRegistry)
                .lowCardinalityKeyValue(TAG_GEN_AI_OPERATION, "invoke_agent")
                .lowCardinalityKeyValue(TAG_GEN_AI_AGENT_NAME, safeTag(agentName))
                .lowCardinalityKeyValue("jobclaw.channel", safeTag(channel))
                .highCardinalityKeyValue(TAG_GEN_AI_USER_ID, safeTag(userId))
                .highCardinalityKeyValue(TAG_GEN_AI_CONVERSATION_ID, safeTag(conversationId));
        if (parent != null) {
            obs.parentObservation(parent);
        }
        obs.start();
        CURRENT_OBSERVATION.set(obs);
        return obs;
    }

    public Observation startReasoningObservation(String system, String modelName, String agentName,
                                                 String userId, String conversationId, int iteration) {
        Observation parent = CURRENT_OBSERVATION.get();
        Observation obs = Observation.createNotStarted("gen_ai.chat.reasoning", observationRegistry)
                .lowCardinalityKeyValue(TAG_GEN_AI_SYSTEM, safeTag(system))
                .lowCardinalityKeyValue(TAG_GEN_AI_OPERATION, "chat")
                .lowCardinalityKeyValue(TAG_GEN_AI_REQUEST_MODEL, safeTag(modelName))
                .lowCardinalityKeyValue(TAG_GEN_AI_AGENT_NAME, safeTag(agentName))
                .highCardinalityKeyValue(TAG_GEN_AI_USER_ID, safeTag(userId))
                .highCardinalityKeyValue(TAG_GEN_AI_CONVERSATION_ID, safeTag(conversationId))
                .highCardinalityKeyValue("gen_ai.react.iteration", String.valueOf(iteration));
        if (parent != null) {
            obs.parentObservation(parent);
        }
        return obs.start();
    }

    public <T> T observeToolExecution(String toolName, String agentName, Supplier<T> action) {
        Observation previous = CURRENT_OBSERVATION.get();
        Observation obs = Observation.createNotStarted("gen_ai.tool.execute", observationRegistry)
                .lowCardinalityKeyValue(TAG_GEN_AI_OPERATION, "execute_tool")
                .lowCardinalityKeyValue(TAG_GEN_AI_TOOL_NAME, safeTag(toolName))
                .lowCardinalityKeyValue(TAG_GEN_AI_AGENT_NAME, safeTag(agentName));
        if (previous != null) {
            obs.parentObservation(previous);
        }
        obs.start();
        CURRENT_OBSERVATION.set(obs);
        try (Observation.Scope ignored = obs.openScope()) {
            return action.get();
        } catch (RuntimeException e) {
            obs.error(e);
            throw e;
        } finally {
            obs.stop();
            if (previous != null) {
                CURRENT_OBSERVATION.set(previous);
            } else {
                CURRENT_OBSERVATION.remove();
            }
        }
    }

    public void finishRouteObservation(Observation obs, Observation previous, Throwable error) {
        if (obs != null) {
            if (error != null) {
                obs.error(error);
            }
            obs.stop();
        }
        if (previous != null) {
            CURRENT_OBSERVATION.set(previous);
        } else {
            CURRENT_OBSERVATION.remove();
        }
    }

    public static void clearThreadLocal() {
        CURRENT_OBSERVATION.remove();
    }

    private static String safeTag(String val) {
        return (val == null || val.isBlank()) ? "unknown" : val;
    }
}
