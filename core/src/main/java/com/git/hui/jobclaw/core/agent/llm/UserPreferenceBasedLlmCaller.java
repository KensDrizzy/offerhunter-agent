package com.git.hui.jobclaw.core.agent.llm;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.memory.ContextBudgetAdvisor;
import com.git.hui.jobclaw.core.agent.memory.FileSystemChatMemoryRepository;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.tasks.TaskManager;
import com.git.hui.jobclaw.core.tools.AutoDiscoveredTool;
import com.git.hui.jobclaw.core.tools.CheckListTool;
import com.git.hui.jobclaw.core.tools.TaskTool;
import com.git.hui.jobclaw.core.tools.ToolAccessPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springaicommunity.agent.tools.SmartWebFetchTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.io.Resource;
import org.springframework.util.CollectionUtils;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 自动注入用户画像、工具安全策略、Lucene 动态工具裁剪与上下文预算工程的业务 LLM 调用器。
 * 已彻底移除公网会话默认挂载的 ShellTools、无边界 FileSystemTools 与可注入外部进程的 McpTool。
 *
 * @author YiHui
 * @date 2026/4/9
 */
@Slf4j
public class UserPreferenceBasedLlmCaller extends BizAgentLlmCaller {
    private final TaskManager taskManager;
    private final List<AutoDiscoveredTool<?>> autoDiscoveredTools;

    public UserPreferenceBasedLlmCaller(ModelProviders modelProviders,
                                        IIdentityAgent identityAgent,
                                        ChatMemory chatMemory,
                                        TaskManager taskManager,
                                        List<AutoDiscoveredTool<?>> autoDiscoveredTools,
                                        String systemPrompt,
                                        ToolCallback... tools) {
        super(chatMemory, identityAgent, modelProviders, systemPrompt, tools);
        this.taskManager = taskManager;
        this.autoDiscoveredTools = autoDiscoveredTools;
    }

    @Override
    public <T> Flux<T> stream(UserConversationInfo conversationInfo, ChannelReceiveMessage message, Function<ChatResponse, T> func) {
        String jobClawUserId = conversationInfo.jobClawUserId();
        Prompt prompt = buildSoulPrompt(jobClawUserId, message);
        String profile = identityAgent != null ? identityAgent.buildSystemPrompt(jobClawUserId) : null;
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt.getUserMessage());
        return getClient(conversationInfo, prompt).prompt(prompt)
                .advisors(a -> {
                    a.param(ChatMemory.CONVERSATION_ID, conversationInfo.genId());
                    attachUserParam(a, conversationInfo);
                    attachContextLayers(a, profile);
                })
                .toolContext(Map.of("jobClawUserId", jobClawUserId, "user", conversationInfo, "msg", message))
                .stream()
                .chatResponse()
                .map(func)
                .doFinally(signal -> FileSystemChatMemoryRepository.clearCurrentQueryHint());
    }

    @Override
    public String call(UserConversationInfo conversationInfo, ChannelReceiveMessage message) {
        String jobClawUserId = conversationInfo.jobClawUserId();
        Prompt prompt = buildSoulPrompt(jobClawUserId, message);
        String profile = identityAgent != null ? identityAgent.buildSystemPrompt(jobClawUserId) : null;
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt.getUserMessage());
        try {
            return getClient(conversationInfo, prompt).prompt(prompt)
                    .advisors(a -> {
                        a.param(ChatMemory.CONVERSATION_ID, conversationInfo.genId());
                        attachUserParam(a, conversationInfo);
                        attachContextLayers(a, profile);
                    })
                    .toolContext(Map.of("jobClawUserId", jobClawUserId, "user", conversationInfo, "msg", message))
                    .call()
                    .content();
        } finally {
            FileSystemChatMemoryRepository.clearCurrentQueryHint();
        }
    }

    @Override
    protected ChatClient getClient(UserConversationInfo user, Prompt prompt) {
        ModelConfig.ModelType model = ModelConfig.ModelType.TEXT;
        if (prompt != null && prompt.getUserMessages().stream().anyMatch(m -> !CollectionUtils.isEmpty(m.getMedia()))) {
            model = ModelConfig.ModelType.VISION;
        }

        boolean multiModal = model == ModelConfig.ModelType.VISION;
        String userId = user.jobClawUserId();
        String channel = user.channel();

        String key;
        if (StringUtils.isBlank(channel)) {
            key = multiModal ? userId + "_m" : userId;
        } else {
            key = multiModal ? userId + "_" + channel + "_m" : userId + "_" + channel;
        }
        var client = super.chatClientMap.get(key);
        if (client == null) {
            client = initClient(userId, multiModal);
            log.info("[{}] init UserPreferenceBasedLlmCaller for user: {}, channel: {}", user.agent(), user.jobClawUserId(), user.channel());
            super.chatClientMap.put(key, client);
        } else {
            modelProviders.getModel(userId, multiModal ? ModelConfig.ModelType.VISION : ModelConfig.ModelType.TEXT);
        }
        return client;
    }

    public Prompt buildSoulPrompt(String jobClawUserId, String defaultSystemPrompt, String question) {
        List<Message> messages = new ArrayList<>();
        String profilePrompt = identityAgent != null ? identityAgent.buildSystemPrompt(jobClawUserId) : null;
        if (StringUtils.isNotBlank(defaultSystemPrompt) && StringUtils.isNotBlank(profilePrompt)) {
            messages.add(new SystemMessage(defaultSystemPrompt + "\n\n" + profilePrompt));
        } else if (StringUtils.isNotBlank(defaultSystemPrompt)) {
            messages.add(new SystemMessage(defaultSystemPrompt));
        } else if (StringUtils.isNotBlank(profilePrompt)) {
            messages.add(new SystemMessage(profilePrompt));
        }
        messages.add(UserMessage.builder().text(question).build());
        return new Prompt(messages);
    }

    public Prompt buildSoulPrompt(String jobClawUserId, ChannelReceiveMessage message) {
        // AI-GENERATED AIDEV-NOTE: 用户画像与业务职责同时注入，不能丢失 Agent 的工具使用规则。
        return buildSoulPrompt(jobClawUserId, this.systemPrompt, message);
    }

    public Prompt buildSoulPrompt(String jobClawUserId, String defaultSystemPrompt, ChannelReceiveMessage message) {
        List<Message> messages = new ArrayList<>();
        String profilePrompt = identityAgent != null ? identityAgent.buildSystemPrompt(jobClawUserId) : null;
        if (StringUtils.isNotBlank(defaultSystemPrompt) && StringUtils.isNotBlank(profilePrompt)) {
            messages.add(new SystemMessage(defaultSystemPrompt + "\n\n" + profilePrompt));
        } else if (StringUtils.isNotBlank(defaultSystemPrompt)) {
            messages.add(new SystemMessage(defaultSystemPrompt));
        } else if (StringUtils.isNotBlank(profilePrompt)) {
            messages.add(new SystemMessage(profilePrompt));
        }

        if (message == null) {
            throw new IllegalArgumentException("Message cannot be null");
        }
        var userMessage = buildUserMessage(message);
        messages.add(userMessage);
        return new Prompt(messages);
    }

    // AI-GENERATED AIDEV-NOTE: 剥离 ShellTools/FileSystemTools/McpTool，统一接入 ToolAccessPolicy 与 Lucene 动态工具发现
    private ChatClient initClient(String userId, boolean multiModal) {
        try {
            var defaultSystem = buildSystemPrompt(null);
            var model = modelProviders.getModel(userId, multiModal ? ModelConfig.ModelType.VISION : ModelConfig.ModelType.TEXT);
            var chatModel = (ChatModel) model;
            var chatClientBuilder = ChatClient.builder(chatModel);

            chatClientBuilder.defaultOptions(
                    ToolCallingChatOptions.builder().internalToolExecutionEnabled(false).build()
            );

            var reactBuilder = ReActAdvisor.builder().chatModel(chatModel);
            if (customMiddlewares != null && !customMiddlewares.isEmpty()) {
                reactBuilder.middlewares(customMiddlewares);
            }
            reactBuilder.autoInjectMiddleware();

            List<Advisor> advisors = buildBizAdvisorChain(reactBuilder.build());
            if (defaultSystem != null) {
                chatClientBuilder.defaultSystem(defaultSystem);
            }

            List<Object> safeDefaultTools = new ArrayList<>();
            safeDefaultTools.add(CheckListTool.builder().build());
            if (taskManager != null) {
                safeDefaultTools.add(TaskTool.builder().taskManager(taskManager).build());
            }
            try {
                safeDefaultTools.add(SmartWebFetchTool.builder(chatClientBuilder.clone().build()).build());
            } catch (LinkageError | Exception e) {
                log.debug("SmartWebFetchTool skipped when optional web client is absent: {}", e.getMessage());
            }

            ToolAccessPolicy policy = resolveToolAccessPolicy();
            UserRoleEnum currentRole = policy != null ? policy.resolveCurrentRole() : UserRoleEnum.NORMAL;
            if (autoDiscoveredTools != null && !autoDiscoveredTools.isEmpty()) {
                for (AutoDiscoveredTool<?> discovered : autoDiscoveredTools) {
                    if (discovered == null || discovered.tool() == null) {
                        continue;
                    }
                    Object toolObj = discovered.tool();
                    if (policy == null || policy.isToolObjectAllowed(toolObj, currentRole)) {
                        safeDefaultTools.add(toolObj);
                    }
                }
            }

            chatClientBuilder.defaultTools(safeDefaultTools.toArray())
                    .defaultAdvisors(advisors);

            // AI-GENERATED AIDEV-NOTE: Skills 可选；空目录不能阻止普通问答和岗位工具初始化。
            if (workspace != null) {
                try {
                    Path skillsDirectory = skillsDir(workspace);
                    try (var files = Files.walk(skillsDirectory)) {
                        if (files.anyMatch(path -> Files.isRegularFile(path) && path.getFileName().toString().equals("SKILL.md"))) {
                            chatClientBuilder.defaultToolCallbacks(SkillsTool.builder().addSkillsDirectory(skillsDirectory.toString()).build());
                        }
                    }
                } catch (IOException ignored) {
                }
            }

            List<ToolCallback> safeCallbacks = filterSafeCallbacks(super.tools);
            if (!safeCallbacks.isEmpty()) {
                chatClientBuilder.defaultToolCallbacks(safeCallbacks);
            }

            return chatClientBuilder.build();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void attachContextLayers(ChatClient.AdvisorSpec spec, String userProfile) {
        if (StringUtils.isNotBlank(this.systemPrompt)) {
            spec.param(ContextBudgetAdvisor.CTX_ROLE_INSTRUCTIONS, this.systemPrompt);
        }
        if (StringUtils.isNotBlank(userProfile)) {
            spec.param(ContextBudgetAdvisor.CTX_USER_PROFILE, userProfile);
        }
    }

    private static Path skillsDir(Resource workspace) throws IOException {
        Path skillsDir = workspace.getFile().toPath().resolve("skills");
        Files.createDirectories(skillsDir);
        return skillsDir;
    }
}
