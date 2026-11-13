package com.git.hui.jobclaw.core.agent.llm;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.agent.react.ReActMiddleware;
import com.git.hui.jobclaw.core.guardrails.InputGuardrailAdvisor;
import com.git.hui.jobclaw.core.guardrails.OutputGuardrailAdvisor;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springaicommunity.agent.utils.AgentEnvironment;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 基础单轮/自定义上下文大模型调用器，统一纳入配额守卫（QuotaGuardMiddleware）、
 * 双层安全护栏与调用监控（LlmMonitorMiddleware），消除单轮调用统计与扣费盲区。
 *
 * @author YiHui
 * @date 2026/4/23
 */
@Slf4j
@Component
public class SimpleLlmCaller implements LlmCaller {

    protected final ModelProviders modelProviders;

    @Setter
    @Value("${agent.workspace:Unknown}")
    protected Resource workspace;

    @Setter
    protected List<ReActMiddleware> customMiddlewares;

    @Setter
    protected InputGuardrailAdvisor inputGuardrailAdvisor;

    @Setter
    protected OutputGuardrailAdvisor outputGuardrailAdvisor;

    public SimpleLlmCaller(ModelProviders modelProviders) {
        this.modelProviders = modelProviders;
    }

    @Override
    public <T> T call(UserConversationInfo user, Prompt prompt, Class<T> clz) {
        ChatClient client = getClient(user, prompt);
        return client.prompt(prompt)
                .advisors(a -> attachUserParam(a, user))
                .toolContext(buildUserToolContext(user))
                .call()
                .entity(clz);
    }

    @Override
    public String call(UserConversationInfo user, Prompt prompt) {
        return getClient(user, prompt).prompt(prompt)
                .advisors(a -> attachUserParam(a, user))
                .toolContext(buildUserToolContext(user))
                .call()
                .content();
    }

    @Override
    public Flux<String> stream(UserConversationInfo user, Prompt prompt) {
        return getClient(user, prompt).prompt(prompt)
                .advisors(a -> attachUserParam(a, user))
                .toolContext(buildUserToolContext(user))
                .stream()
                .chatResponse()
                .map(s -> s.getResult().getOutput().getText());
    }

    @Override
    public <T> Flux<T> stream(UserConversationInfo user, Prompt prompt, Function<ChatResponse, T> func) {
        return getClient(user, prompt).prompt(prompt)
                .advisors(a -> attachUserParam(a, user))
                .toolContext(buildUserToolContext(user))
                .stream()
                .chatResponse()
                .map(func);
    }

    protected String operation(UserConversationInfo user) {
        return user == null || user.agent() == null ? "core_call" : "agent_chat";
    }

    // AI-GENERATED AIDEV-NOTE: 单轮调用同样挂载 ReAct 中间件与输入输出护栏，确保配额扣减与监控全覆盖
    protected ChatClient getClient(UserConversationInfo user, Prompt prompt) {
        ModelConfig.ModelType model = ModelConfig.ModelType.TEXT;
        if (prompt != null && prompt.getUserMessages().stream().anyMatch(m -> !CollectionUtils.isEmpty(m.getMedia()))) {
            model = ModelConfig.ModelType.VISION;
        }
        String userId = user != null ? user.jobClawUserId() : ModelProviders.DEFAULT_PREFERENCE;
        var chatModel = (ChatModel) modelProviders.getModel(userId, model);

        var sys = buildSystemPrompt(null);
        ReActAdvisor.Builder reactBuilder = ReActAdvisor.builder().chatModel(chatModel);
        if (customMiddlewares != null && !customMiddlewares.isEmpty()) {
            reactBuilder.middlewares(customMiddlewares);
        }
        reactBuilder.autoInjectMiddleware();

        List<Advisor> advisors = new ArrayList<>(4);
        InputGuardrailAdvisor inGuard = resolveInputGuardrailAdvisor();
        if (inGuard != null) {
            advisors.add(inGuard);
        }
        OutputGuardrailAdvisor outGuard = resolveOutputGuardrailAdvisor();
        if (outGuard != null) {
            advisors.add(outGuard);
        }
        advisors.add(reactBuilder.build());

        var builder = ChatClient.builder(chatModel)
                .defaultOptions(
                        ToolCallingChatOptions.builder()
                                .internalToolExecutionEnabled(false)
                                .toolContext(buildUserToolContext(user))
                                .build()
                )
                .defaultAdvisors(advisors);
        if (sys != null) {
            builder.defaultSystem(sys);
        }
        log.info("[{}] init SimpleLlmCaller for {}", user != null ? user.agent() : "core", userId);
        return builder.build();
    }

    protected InputGuardrailAdvisor resolveInputGuardrailAdvisor() {
        return inputGuardrailAdvisor != null
                ? inputGuardrailAdvisor
                : SpringUtil.getBeanOrNull(InputGuardrailAdvisor.class);
    }

    protected OutputGuardrailAdvisor resolveOutputGuardrailAdvisor() {
        return outputGuardrailAdvisor != null
                ? outputGuardrailAdvisor
                : SpringUtil.getBeanOrNull(OutputGuardrailAdvisor.class);
    }

    protected static void attachUserParam(ChatClient.AdvisorSpec spec, UserConversationInfo user) {
        if (user != null) {
            spec.param("user", user);
            if (user.jobClawUserId() != null) {
                spec.param("jobClawUserId", user.jobClawUserId());
            }
        }
    }

    protected static Map<String, Object> buildUserToolContext(UserConversationInfo user) {
        if (user == null) {
            return Map.of();
        }
        Map<String, Object> map = new HashMap<>(4);
        map.put("user", user);
        if (user.jobClawUserId() != null) {
            map.put("jobClawUserId", user.jobClawUserId());
        }
        return map;
    }

    protected String loadStaticWorkspaceInfo() {
        if (workspace != null) {
            try {
                return workspace.createRelative("INFO.md").getContentAsString(StandardCharsets.UTF_8) + System.lineSeparator();
            } catch (IOException e) {
                return """
                        ## Here is important information:
                         - the environment you are running in: {ENVIRONMENT_INFO}
                         - Your workspace is in folder `./workspace` (later noted as `<workspace>`) and contains:
                           - Context and your main memory are in the `<workspace>/context` folder. Here, all context can be found and must saved. Always search in this folder first before answering or taking action. Use it to verify your answers.
                           - Tasks need to be managed via the `TaskTool` that you can use (and only via the `TaskTool`). They are saved as markdown files in the `<workspace>/tasks` folder and structured as follows:
                             - normal tasks `yyyy-MM-dd/<HHmmss>-<state>-<name>.md`
                             - recurring tasks `recurring/<name>.md`
                         - always response in Chinese Language

                        ### Tool calling
                        You have access to various tools and skills. Try to use them as much as possible.
                        """;
            }
        }
        return "";
    }

    protected Consumer<ChatClient.PromptSystemSpec> buildSystemPrompt(String systemPrompt) {
        if (workspace != null) {
            String finalInfo = loadStaticWorkspaceInfo();
            String prefix = StringUtils.isBlank(systemPrompt) ? "" : (systemPrompt + System.lineSeparator());
            return p -> p.text(prefix + finalInfo).param(AgentEnvironment.ENVIRONMENT_INFO_KEY, AgentEnvironment.info());
        }
        return StringUtils.isBlank(systemPrompt) ? null : p -> p.text(systemPrompt);
    }
}
