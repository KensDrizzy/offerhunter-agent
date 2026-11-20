package com.git.hui.jobclaw.agents.interview;

import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebook;
import com.git.hui.jobclaw.plugins.plannotebook.model.Plan;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * 暴露给 MockInterviewAgent 调用的模拟面试阶段管理与面评沉淀工具。
 *
 * // AI-GENERATED AIDEV-NOTE: 提供启动面试、按深度推进阶段与生成评分卡工具。
 */
@Component
public class MockInterviewTools {

    private final MockInterviewStateService stateService;
    private final PlanNotebook planNotebook;

    public MockInterviewTools(MockInterviewStateService stateService, PlanNotebook planNotebook) {
        this.stateService = stateService;
        this.planNotebook = planNotebook;
    }

    @Tool(description = "启动或重置目标岗位的四阶段模拟面试考察计划（八股问答 -> 项目深挖 -> 场景设计 -> 综合复盘）")
    public String startInterviewSession(
            @ToolParam(description = "目标岗位编号 ocId，若用户通过自然语言指定岗位方向且无编号可传 null", required = false)
            Long ocId,
            @ToolParam(description = "用户自然语言指定的目标公司或岗位方向描述，可为空", required = false)
            String targetPositionHint,
            ToolContext toolContext) {
        String userId = extractUserId(toolContext);
        Plan plan = stateService.initializeInterviewPlan(userId, ocId, targetPositionHint, toolContext);
        return "已初始化四阶段模拟面试计划：\n" + planNotebook.format(plan)
                + "\n请立即围绕阶段 [0] 提出第一个具体技术问题（每次仅提一个问题）。";
    }

    @Tool(description = "评估候选人本轮回答深度，决定留在当前阶段继续追问或推进至下一面试阶段")
    public String evaluateAnswerAndAdvance(
            @ToolParam(description = "候选人本轮原始回答摘要或关键要点") String candidateAnswer,
            @ToolParam(description = "面试官对本轮回答深度的评分(0-100)，>=65 表示达到推进标准，<65 表示建议追问", required = false)
            Integer answerDepthScore,
            @ToolParam(description = "本阶段考察结论或暴露出的薄弱点简记", required = false)
            String stageAssessmentNote,
            ToolContext toolContext) {
        String userId = extractUserId(toolContext);
        MockInterviewStateService.StageAdvanceOutcome outcome = stateService.evaluateAnswerAndAdvance(
                userId, candidateAnswer, answerDepthScore, stageAssessmentNote
        );
        return planNotebook.format(outcome.plan()) + "\n\n[阶段调度指引] " + outcome.guidanceForInterviewer();
    }

    @Tool(description = "收尾模拟面试，生成四维综合评分卡并将候选人薄弱点写入长期情景记忆（分类 weakness）")
    public String concludeInterviewWithScorecard(
            @ToolParam(description = "八股问答维度得分(0-100)") int principleScore,
            @ToolParam(description = "项目深挖维度得分(0-100)") int projectDepthScore,
            @ToolParam(description = "场景设计维度得分(0-100)") int scenarioDesignScore,
            @ToolParam(description = "逻辑表达维度得分(0-100)") int communicationScore,
            @ToolParam(description = "表现亮点列表，多项用分号分隔", required = false) String strengthsJoined,
            @ToolParam(description = "面试暴露的具体知识盲区与项目短板列表，多项用分号分隔") String weaknessesJoined,
            @ToolParam(description = "针对性复盘提升建议") String reviewAdvice,
            ToolContext toolContext) {
        String userId = extractUserId(toolContext);
        List<String> strengths = splitItems(strengthsJoined);
        List<String> weaknesses = splitItems(weaknessesJoined);
        InterviewScorecard scorecard = stateService.concludeInterview(
                userId,
                principleScore,
                projectDepthScore,
                scenarioDesignScore,
                communicationScore,
                strengths,
                weaknesses,
                reviewAdvice
        );
        return scorecard.toMarkdown();
    }

    private static String extractUserId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return "anonymous_user";
        }
        Map<String, Object> ctx = toolContext.getContext();
        Object uid = ctx.get("jobClawUserId");
        return uid == null ? "anonymous_user" : String.valueOf(uid);
    }

    private static List<String> splitItems(String joined) {
        if (joined == null || joined.isBlank()) {
            return List.of();
        }
        return Arrays.stream(joined.split("[;；\\n]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
