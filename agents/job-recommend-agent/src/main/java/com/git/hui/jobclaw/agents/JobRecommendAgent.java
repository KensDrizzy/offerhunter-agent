package com.git.hui.jobclaw.agents;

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
import com.git.hui.jobclaw.plugins.jobs.JobLibraryTool;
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
 * 职位推荐业务 Agent。
 * 衔接 Lucene 9 混合检索工具，支持零命中自适应条件放宽二次改写与真实链接防幻觉约束。
 *
 * // AI-GENERATED AIDEV-NOTE: 对接混合检索工具，支持零命中放宽重写与防幻觉。
 */
@Slf4j
@Component
public class JobRecommendAgent extends AbsBizAgent {

    private static final String DEFAULT_SYSTEM_PROMPT = """
            你是求职派的专业职位推荐助手，依托混合检索引擎结合候选人画像推荐匹配岗位。
            1. 先提取用户的岗位方向(positions)、技术栈(techSkills)、意向城市(locations)、学历(education)与最低月薪(minSalary)，调用 searchJobsByPreference 检索。
            2. 若首次检索返回 0 命中且包含 [REWRITE_SUGGESTION]，须按提示放宽单一过严条件自动执行一次改写重检，并在回复中说明放宽项。
            3. 严禁虚构任何未由工具返回的岗位ID(ocId)或投递链接(relatedLink)；展示真实岗位ID并提示用户可用 /match <岗位ID> 诊断匹配度或 /interview <岗位ID> 启动模拟面试。
            """;

    private final JobLibraryTool jobLibraryTool;
    private final TaskManager taskManager;
    private final Resource workspace;
    private final List<AutoDiscoveredTool<?>> autoDiscoveredTools;
    private final String loadedPrompt;

    public JobRecommendAgent(ModelProviders modelProviders,
                             IIdentityAgent identityAgent,
                             ChatMemory chatMemory,
                             TaskManager taskManager,
                             @Value("${agent.workspace:workspace}") Resource workspace,
                             List<AutoDiscoveredTool<?>> autoDiscoveredTools,
                             JobLibraryTool jobLibraryTool) {
        super(modelProviders, chatMemory, identityAgent);
        this.jobLibraryTool = jobLibraryTool;
        this.taskManager = taskManager;
        this.autoDiscoveredTools = autoDiscoveredTools;
        this.workspace = workspace;
        this.loadedPrompt = loadPromptResource();
    }

    @PostConstruct
    @Override
    public void init() {
        List<AutoDiscoveredTool<?>> nonDuplicateAutoTools = autoDiscoveredTools == null
                ? List.of()
                : autoDiscoveredTools.stream()
                .filter(t -> t != null && !(t.tool() instanceof JobLibraryTool))
                .toList();
        this.llmCaller = new UserPreferenceBasedLlmCaller(
                modelProviders,
                identityAgent,
                chatMemory,
                taskManager,
                nonDuplicateAutoTools,
                getSystemPrompt(),
                getTools()
        );
        this.llmCaller.setWorkspace(workspace);
    }

    private static String loadPromptResource() {
        try {
            ClassPathResource res = new ClassPathResource("prompts/job-recommend-prompt.md");
            if (res.exists()) {
                return res.getContentAsString(StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.warn("Failed to read job-recommend-prompt.md, using fallback prompt", e);
        }
        return DEFAULT_SYSTEM_PROMPT;
    }

    @Override
    public AgentPermission permission() {
        return AgentPermission.TOTAL;
    }

    @Override
    public AgentIntro getAgentIntro() {
        return PresetAgentIntro.RECOMMEND;
    }

    @Override
    public ToolCallback[] getTools() {
        return jobLibraryTool == null ? new ToolCallback[0] : ToolCallbacks.from(jobLibraryTool);
    }

    @Override
    public List<AgentIntro> getSupportedIntents() {
        return List.of(PresetAgentIntro.RECOMMEND, PresetAgentIntro.CHAT);
    }

    @Override
    public String getSystemPrompt() {
        return loadedPrompt;
    }

    @Override
    public String process(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        log.info("JobRecommendAgent process: {}", message.getMessage());
        return llmCaller.call(userConversationInfo, message);
    }

    @Override
    public Flux<LlmRspCell> stream(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        log.info("JobRecommendAgent stream: {}", message.getMessage());
        return llmCaller.stream(userConversationInfo, message, LlmRspCell::of);
    }
}
