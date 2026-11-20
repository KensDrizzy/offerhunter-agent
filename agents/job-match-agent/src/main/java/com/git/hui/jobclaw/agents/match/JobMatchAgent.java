package com.git.hui.jobclaw.agents.match;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.impl.AbsBizAgent;
import com.git.hui.jobclaw.core.agent.llm.UserPreferenceBasedLlmCaller;
import com.git.hui.jobclaw.core.agent.models.LlmRspCell;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.tasks.TaskManager;
import com.git.hui.jobclaw.core.tools.AutoDiscoveredTool;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 岗位匹配度诊断与简历差距分析业务 Agent。
 *
 * // AI-GENERATED AIDEV-NOTE: 绑定 JOB_MATCH 意图，调用 JobMatchTools 生成诊断报告并入看板。
 */
@Slf4j
@Component
public class JobMatchAgent extends AbsBizAgent {

    private static final String DEFAULT_PROMPT = """
            你是求职派的人岗多维匹配评分与简历差距诊断专家。
            1. 收到目标岗位编号时先调用 loadTargetJobDetail 或 diagnoseJobMatch 核验硬门槛、技能重合度与项目量化证据缺口。
            2. 严禁虚构岗位编号(ocId)与投递链接(relatedLink)。
            3. 支持按用户意愿调用 saveToUserKanban 将目标岗位及差距摘要保存到个人投递看板。
            """;

    private final JobMatchTools jobMatchTools;
    private final TaskManager taskManager;
    private final Resource workspace;
    private final List<AutoDiscoveredTool<?>> autoDiscoveredTools;
    private final String systemPromptText;

    public JobMatchAgent(ModelProviders modelProviders,
                         IIdentityAgent identityAgent,
                         ChatMemory chatMemory,
                         TaskManager taskManager,
                         @Value("${agent.workspace:workspace}") Resource workspace,
                         List<AutoDiscoveredTool<?>> autoDiscoveredTools,
                         JobMatchTools jobMatchTools) {
        super(modelProviders, chatMemory, identityAgent);
        this.jobMatchTools = jobMatchTools;
        this.taskManager = taskManager;
        this.workspace = workspace;
        this.autoDiscoveredTools = autoDiscoveredTools;
        this.systemPromptText = loadPromptText();
    }

    @PostConstruct
    @Override
    public void init() {
        List<AutoDiscoveredTool<?>> nonDuplicateTools = autoDiscoveredTools == null
                ? List.of()
                : autoDiscoveredTools.stream()
                .filter(t -> t != null && !(t.tool() instanceof JobMatchTools))
                .toList();
        this.llmCaller = new UserPreferenceBasedLlmCaller(
                modelProviders,
                identityAgent,
                chatMemory,
                taskManager,
                nonDuplicateTools,
                getSystemPrompt(),
                getTools()
        );
        this.llmCaller.setWorkspace(workspace);
    }

    private static String loadPromptText() {
        try {
            ClassPathResource resource = new ClassPathResource("prompts/job-match-agent-prompt.md");
            if (resource.exists()) {
                return resource.getContentAsString(StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.warn("Failed to read job-match-agent-prompt.md, using fallback prompt", e);
        }
        return DEFAULT_PROMPT;
    }

    @Override
    public AgentPermission permission() {
        return AgentPermission.TOTAL;
    }

    @Override
    public AgentIntro getAgentIntro() {
        return PresetAgentIntro.JOB_MATCH;
    }

    @Override
    public List<AgentIntro> getSupportedIntents() {
        return List.of(PresetAgentIntro.JOB_MATCH);
    }

    @Override
    public ToolCallback[] getTools() {
        return jobMatchTools == null ? new ToolCallback[0] : ToolCallbacks.from(jobMatchTools);
    }

    @Override
    public String getSystemPrompt() {
        return systemPromptText;
    }

    @Override
    public String process(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        ChannelReceiveMessage normalized = normalizeMatchCommandMessage(message);
        log.info("JobMatchAgent process: {}", normalized.getMessage());
        return llmCaller.call(userConversationInfo, normalized);
    }

    @Override
    public Flux<LlmRspCell> stream(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        ChannelReceiveMessage normalized = normalizeMatchCommandMessage(message);
        log.info("JobMatchAgent stream: {}", normalized.getMessage());
        return llmCaller.stream(userConversationInfo, normalized, LlmRspCell::of);
    }

    private static ChannelReceiveMessage normalizeMatchCommandMessage(ChannelReceiveMessage message) {
        if (message == null || message.getMessage() == null) {
            return message;
        }
        String raw = message.getMessage().trim();
        if (raw.toLowerCase().startsWith("/match")) {
            String args = raw.substring("/match".length()).trim();
            if (!args.isEmpty()) {
                return message.toBuilder()
                        .message("请针对岗位编号或输入信息执行人岗多维匹配诊断并给出简历补强建议：" + args)
                        .build();
            }
        }
        return message;
    }
}
