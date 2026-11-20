package com.git.hui.jobclaw.agents.interview;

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
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebookTool;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * VIP 专享状态化模拟面试追问官业务 Agent。
 *
 * // AI-GENERATED AIDEV-NOTE: 绑定 MOCK_INTERVIEW 与 VIP 权限，驱动四阶段面试追问与复盘。
 */
@Slf4j
@Component
public class MockInterviewAgent extends AbsBizAgent {

    // AIDEV-NOTE: AI-GENERATED 保留多行补充经历，避免命令解析失败后丢失岗位 ID。
    private static final Pattern INTERVIEW_COMMAND_PATTERN =
            Pattern.compile("^/interview(?:\\s+(\\d+))?(?:\\s+(.*))?$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final String DEFAULT_PROMPT = """
            你是求职派 VIP 专享状态化模拟面试追问官。
            1. 依托 PlanNotebook 按「八股问答 -> 项目深挖 -> 场景设计 -> 综合复盘」四阶段推进考察。
            2. 每次只问一个具体问题，回答较浅时调用 evaluateAnswerAndAdvance 保持当前阶段追问，回答充分则推进下一阶段。
            3. 结束时调用 concludeInterviewWithScorecard 输出维度评分卡并将薄弱点写入情景记忆（weakness）。
            """;

    private final MockInterviewStateService stateService;
    private final MockInterviewTools interviewTools;
    private final PlanNotebookTool planNotebookTool;
    private final TaskManager taskManager;
    private final Resource workspace;
    private final List<AutoDiscoveredTool<?>> autoDiscoveredTools;
    private final String systemPromptText;

    public MockInterviewAgent(ModelProviders modelProviders,
                              IIdentityAgent identityAgent,
                              ChatMemory chatMemory,
                              TaskManager taskManager,
                              @Value("${agent.workspace:workspace}") Resource workspace,
                              List<AutoDiscoveredTool<?>> autoDiscoveredTools,
                              MockInterviewStateService stateService,
                              MockInterviewTools interviewTools,
                              PlanNotebookTool planNotebookTool) {
        super(modelProviders, chatMemory, identityAgent);
        this.stateService = stateService;
        this.interviewTools = interviewTools;
        this.planNotebookTool = planNotebookTool;
        this.taskManager = taskManager;
        this.workspace = workspace;
        this.autoDiscoveredTools = autoDiscoveredTools;
        this.systemPromptText = loadPromptResource();
    }

    @PostConstruct
    @Override
    public void init() {
        List<AutoDiscoveredTool<?>> nonDuplicateTools = autoDiscoveredTools == null
                ? List.of()
                : autoDiscoveredTools.stream()
                .filter(t -> t != null
                        && !(t.tool() instanceof MockInterviewTools)
                        && !(t.tool() instanceof PlanNotebookTool))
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

    private static String loadPromptResource() {
        try {
            ClassPathResource resource = new ClassPathResource("prompts/mock-interview-agent-prompt.md");
            if (resource.exists()) {
                return resource.getContentAsString(StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.warn("Failed to read mock-interview-agent-prompt.md, using fallback prompt", e);
        }
        return DEFAULT_PROMPT;
    }

    @Override
    public AgentPermission permission() {
        return AgentPermission.VIP;
    }

    @Override
    public AgentIntro getAgentIntro() {
        return PresetAgentIntro.MOCK_INTERVIEW;
    }

    @Override
    public List<AgentIntro> getSupportedIntents() {
        return List.of(PresetAgentIntro.MOCK_INTERVIEW);
    }

    @Override
    public ToolCallback[] getTools() {
        List<ToolCallback> callbacks = new ArrayList<>();
        if (interviewTools != null) {
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(interviewTools)));
        }
        if (planNotebookTool != null) {
            callbacks.addAll(Arrays.asList(ToolCallbacks.from(planNotebookTool)));
        }
        return callbacks.toArray(new ToolCallback[0]);
    }

    @Override
    public String getSystemPrompt() {
        return systemPromptText;
    }

    @Override
    public String process(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        ChannelReceiveMessage prepared = prepareInterviewMessageAndPlan(userConversationInfo, message);
        log.info("MockInterviewAgent process: {}", prepared.getMessage());
        return llmCaller.call(userConversationInfo, prepared);
    }

    @Override
    public Flux<LlmRspCell> stream(UserConversationInfo userConversationInfo, ChannelReceiveMessage message) {
        ChannelReceiveMessage prepared = prepareInterviewMessageAndPlan(userConversationInfo, message);
        log.info("MockInterviewAgent stream: {}", prepared.getMessage());
        return llmCaller.stream(userConversationInfo, prepared, LlmRspCell::of);
    }

    /**
     * 解析 `/interview <ocId>` 或首次自然语言岗位指定，预先在 PlanNotebook 初始化四阶段考察计划。
     */
    ChannelReceiveMessage prepareInterviewMessageAndPlan(UserConversationInfo userConversationInfo,
                                                         ChannelReceiveMessage message) {
        if (message == null || message.getMessage() == null) {
            return message;
        }
        String raw = message.getMessage().trim();
        String userId = userConversationInfo != null ? userConversationInfo.jobClawUserId() : message.getJobClawUserId();

        Matcher matcher = INTERVIEW_COMMAND_PATTERN.matcher(raw);
        if (matcher.matches()) {
            String ocIdGroup = matcher.group(1);
            String extraHint = matcher.group(2);
            Long ocId = null;
            if (ocIdGroup != null && !ocIdGroup.isBlank()) {
                try {
                    ocId = Long.parseLong(ocIdGroup);
                } catch (NumberFormatException ignored) {
                }
            }
            stateService.initializeInterviewPlan(userId, ocId, extraHint, null);
            String targetDesc = ocId != null
                    ? "岗位编号 " + ocId + (extraHint != null && !extraHint.isBlank() ? "（" + extraHint + "）" : "")
                    : (extraHint != null && !extraHint.isBlank() ? extraHint : "我的求职目标岗位");
            return message.toBuilder()
                    .message("我已准备好针对" + targetDesc + "开始模拟面试，四阶段考察计划已初始化，请直接提出阶段 0（八股问答）的第一个面试问题。")
                    .build();
        }

        if (!stateService.hasActiveInterviewPlan(userId)) {
            Long inferredOcId = extractInlineJobId(raw);
            stateService.initializeInterviewPlan(userId, inferredOcId, raw, null);
        }
        return message;
    }

    private static Long extractInlineJobId(String text) {
        Matcher m = Pattern.compile("(?:ocId|岗位ID|岗位编号|职位ID)\\s*[:：#]?\\s*(\\d+)", Pattern.CASE_INSENSITIVE)
                .matcher(text);
        if (m.find()) {
            try {
                return Long.parseLong(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }
}
