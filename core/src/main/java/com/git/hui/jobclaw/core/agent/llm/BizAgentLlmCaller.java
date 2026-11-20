package com.git.hui.jobclaw.core.agent.llm;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.memory.ContextBudgetAdvisor;
import com.git.hui.jobclaw.core.agent.memory.FileSystemChatMemoryRepository;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.agent.react.ReActAdvisor;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.guardrails.InputGuardrailAdvisor;
import com.git.hui.jobclaw.core.guardrails.OutputGuardrailAdvisor;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.tools.LuceneDynamicToolAdvisor;
import com.git.hui.jobclaw.core.tools.ToolAccessPolicy;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.util.CollectionUtils;
import org.springframework.util.MimeType;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * 业务 Agent LLM 调用封装：集成会话记忆、双层安全围栏、Context Engineering、动态工具裁剪与 Agent Loop。
 *
 * @author YiHui
 * @date 2026/4/20
 */
@Slf4j
public class BizAgentLlmCaller extends SimpleLlmCaller {
    protected final ChatMemory chatMemory;
    protected final IIdentityAgent identityAgent;
    protected final Map<String, ChatClient> chatClientMap = new ConcurrentHashMap<>();

    protected final String systemPrompt;
    protected final ToolCallback[] tools;

    @Setter
    protected ToolAccessPolicy toolAccessPolicy;

    @Setter
    protected LuceneDynamicToolAdvisor dynamicToolAdvisor;

    @Setter
    protected ContextBudgetAdvisor contextBudgetAdvisor;

    public BizAgentLlmCaller(ChatMemory chatMemory,
                             IIdentityAgent identityAgent,
                             ModelProviders modelProviders,
                             String systemPrompt, ToolCallback... tools) {
        super(modelProviders);
        this.identityAgent = identityAgent;
        this.chatMemory = chatMemory;
        this.systemPrompt = systemPrompt;
        this.tools = tools;
    }

    @Override
    protected ChatClient getClient(UserConversationInfo user, Prompt prompt) {
        ModelConfig.ModelType model = ModelConfig.ModelType.TEXT;
        if (prompt != null && prompt.getUserMessages().stream().anyMatch(m -> !CollectionUtils.isEmpty(m.getMedia()))) {
            model = ModelConfig.ModelType.VISION;
        }
        String key = user.jobClawUserId() + model.name();
        if (chatClientMap.containsKey(key)) {
            modelProviders.getModel(user.jobClawUserId(), model);
            return chatClientMap.get(key);
        }

        var chatModel = (ChatModel) modelProviders.getModel(user.jobClawUserId(), model);
        var reactBuilder = ReActAdvisor.builder().chatModel(chatModel);
        if (customMiddlewares != null && !customMiddlewares.isEmpty()) {
            reactBuilder.middlewares(customMiddlewares);
        }
        reactBuilder.autoInjectMiddleware();

        List<Advisor> advisors = buildBizAdvisorChain(reactBuilder.build());

        var builder = ChatClient.builder(chatModel)
                .defaultOptions(
                        ToolCallingChatOptions.builder().internalToolExecutionEnabled(false).build()
                )
                .defaultAdvisors(advisors);

        List<ToolCallback> safeTools = filterSafeCallbacks(tools);
        if (!safeTools.isEmpty()) {
            builder.defaultToolCallbacks(safeTools);
        }

        String identity = identityAgent != null ? identityAgent.buildSoulPrompt(user.jobClawUserId()) : null;
        Consumer<ChatClient.PromptSystemSpec> sys;
        if (StringUtils.isBlank(identity)) {
            sys = buildSystemPrompt(systemPrompt);
        } else {
            sys = buildSystemPrompt(systemPrompt + "\n\n" + identity);
        }

        if (sys != null) {
            builder.defaultSystem(sys);
        }
        var client = builder.build();
        log.info("[{}] init BizAgentLlmCaller by register {} tools with systemPrompt len: {} for {}",
                user.agent(),
                safeTools.size(),
                systemPrompt == null ? 0 : systemPrompt.length(),
                user.jobClawUserId());
        chatClientMap.put(key, client);
        return client;
    }

    protected List<Advisor> buildBizAdvisorChain(ReActAdvisor reactAdvisor) {
        List<Advisor> advisors = new ArrayList<>(8);
        InputGuardrailAdvisor inGuard = resolveInputGuardrailAdvisor();
        if (inGuard != null) {
            advisors.add(inGuard);
        }
        if (chatMemory != null) {
            advisors.add(MessageChatMemoryAdvisor.builder(chatMemory).build());
        }
        ContextBudgetAdvisor budgetAdvisor = resolveContextBudgetAdvisor();
        if (budgetAdvisor != null) {
            advisors.add(budgetAdvisor);
        }
        LuceneDynamicToolAdvisor toolAdvisor = resolveDynamicToolAdvisor();
        if (toolAdvisor != null) {
            advisors.add(toolAdvisor);
        }
        OutputGuardrailAdvisor outGuard = resolveOutputGuardrailAdvisor();
        if (outGuard != null) {
            advisors.add(outGuard);
        }
        advisors.add(reactAdvisor);
        advisors.add(SimpleLoggerAdvisor.builder().build());
        return advisors;
    }

    protected List<ToolCallback> filterSafeCallbacks(ToolCallback[] rawTools) {
        if (rawTools == null || rawTools.length == 0) {
            return List.of();
        }
        ToolAccessPolicy policy = resolveToolAccessPolicy();
        List<ToolCallback> list = Arrays.asList(rawTools);
        return policy != null ? policy.filterCallbacks(list, policy.resolveCurrentRole()) : list;
    }

    protected ToolAccessPolicy resolveToolAccessPolicy() {
        return toolAccessPolicy != null ? toolAccessPolicy : SpringUtil.getBeanOrNull(ToolAccessPolicy.class);
    }

    protected LuceneDynamicToolAdvisor resolveDynamicToolAdvisor() {
        return dynamicToolAdvisor != null ? dynamicToolAdvisor : SpringUtil.getBeanOrNull(LuceneDynamicToolAdvisor.class);
    }

    protected ContextBudgetAdvisor resolveContextBudgetAdvisor() {
        return contextBudgetAdvisor != null ? contextBudgetAdvisor : SpringUtil.getBeanOrNull(ContextBudgetAdvisor.class);
    }

    public String call(UserConversationInfo user, ChannelReceiveMessage msg) {
        Prompt prompt = new Prompt(buildUserMessage(msg));
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt.getUserMessage());
        try {
            return getClient(user, prompt).prompt(prompt)
                    .advisors(a -> {
                        a.param(ChatMemory.CONVERSATION_ID, user.genId());
                        attachUserParam(a, user);
                    })
                    .toolContext(Map.of("jobClawUserId", user.jobClawUserId(),
                            "user", user,
                            "msg", msg))
                    .call().content();
        } finally {
            FileSystemChatMemoryRepository.clearCurrentQueryHint();
        }
    }

    @Override
    public String call(UserConversationInfo user, Prompt prompt) {
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt != null ? prompt.getUserMessage() : null);
        try {
            return getClient(user, prompt).prompt(prompt)
                    .advisors(a -> {
                        a.param(ChatMemory.CONVERSATION_ID, user.genId());
                        attachUserParam(a, user);
                    })
                    .toolContext(Map.of("jobClawUserId", user.jobClawUserId(), "user", user))
                    .call().content();
        } finally {
            FileSystemChatMemoryRepository.clearCurrentQueryHint();
        }
    }

    public <T> Flux<T> stream(UserConversationInfo user, ChannelReceiveMessage msg, Function<ChatResponse, T> func) {
        Prompt prompt = new Prompt(buildUserMessage(msg));
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt.getUserMessage());
        return getClient(user, prompt).prompt(prompt)
                .advisors(a -> {
                    a.param(ChatMemory.CONVERSATION_ID, user.genId());
                    attachUserParam(a, user);
                })
                .toolContext(Map.of(
                        "jobClawUserId", user.jobClawUserId(),
                        "user", user,
                        "msg", msg
                ))
                .stream()
                .chatResponse()
                .map(func)
                .doFinally(signal -> FileSystemChatMemoryRepository.clearCurrentQueryHint());
    }

    @Override
    public <T> Flux<T> stream(UserConversationInfo user, Prompt prompt, Function<ChatResponse, T> func) {
        FileSystemChatMemoryRepository.setCurrentQueryHint(prompt != null ? prompt.getUserMessage() : null);
        return getClient(user, prompt).prompt(prompt)
                .advisors(a -> {
                    a.param(ChatMemory.CONVERSATION_ID, user.genId());
                    attachUserParam(a, user);
                })
                .toolContext(Map.of("jobClawUserId", user.jobClawUserId(), "user", user))
                .stream()
                .chatResponse()
                .map(func)
                .doFinally(signal -> FileSystemChatMemoryRepository.clearCurrentQueryHint());
    }

    public UserConversationInfo getUser(ToolContext toolContext) {
        return (UserConversationInfo) toolContext.getContext().get("user");
    }

    public ChannelReceiveMessage getMsg(ToolContext toolContext) {
        return (ChannelReceiveMessage) toolContext.getContext().get("msg");
    }

    public void refreshCache() {
        chatClientMap.clear();
    }

    protected UserMessage buildUserMessage(ChannelReceiveMessage message) {
        List<Media> mediaList = new ArrayList<>();

        if (message.getMedias() != null) {
            for (var image : message.getMedias()) {
                try {
                    Media media = createImageMedia(image);
                    if (media != null) {
                        mediaList.add(media);
                    }
                } catch (Exception e) {
                    log.warn("Failed to load image: {}", image.getFilePath(), e);
                }
            }
        }

        StringBuilder attachmentText = new StringBuilder();
        // AI-GENERATED AIDEV-NOTE: 文本附件直接注入正文，避免错误调用视觉模型。
        if (message.getFiles() != null) {
            for (var file : message.getFiles()) {
                try {
                    Path path = file.getFilePath();
                    String name = path == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (name.matches(".*\\.(txt|md|csv|json|log)$")) {
                        if (Files.size(path) > 1024 * 1024) {
                            throw new IllegalArgumentException("文本附件不能超过 1 MB");
                        }
                        attachmentText.append("\n\n<attachment>\n")
                                .append(Files.readString(path)).append("\n</attachment>");
                        continue;
                    }
                    Media media = createFileMedia(file);
                    if (media != null) {
                        mediaList.add(media);
                    }
                } catch (IOException e) {
                    throw new IllegalArgumentException("无法读取文本附件，请重新上传", e);
                }
            }
        }

        String textContent = (message.getMessage() != null && !message.getMessage().isBlank())
                ? message.getMessage()
                : "Please analyze the attached media.";
        var msgBuilder = UserMessage.builder().text(textContent + attachmentText);

        if (!mediaList.isEmpty()) {
            msgBuilder.media(mediaList);
        }
        return msgBuilder.build();
    }

    protected Media createImageMedia(ChannelReceiveMessage.MediaMsg image) {
        if (image.getData() != null && image.getData().length > 0) {
            MimeType mimeType = MimeType.valueOf(image.getMimeType());
            return new Media(mimeType, new ByteArrayResource(image.getData()));
        } else if (image.getFilePath() != null) {
            Path path = image.getFilePath();
            if (path.toFile().exists()) {
                MimeType mimeType = MimeType.valueOf(image.getMimeType());
                return new Media(mimeType, new FileSystemResource(path.toFile()));
            }
        }
        return null;
    }

    protected Media createFileMedia(ChannelReceiveMessage.FileMsg file) {
        if (file.getFilePath() != null) {
            Path path = file.getFilePath();
            if (path.toFile().exists()) {
                MimeType mimeType = MimeType.valueOf(file.getMimeType());
                return new Media(mimeType, new FileSystemResource(path.toFile()));
            }
        }
        return null;
    }
}
