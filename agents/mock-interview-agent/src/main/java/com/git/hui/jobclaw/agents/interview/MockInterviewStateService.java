package com.git.hui.jobclaw.agents.interview;

import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.agent.memory.episodic.EpisodicFact;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebook;
import com.git.hui.jobclaw.plugins.plannotebook.model.Plan;
import com.git.hui.jobclaw.plugins.plannotebook.model.SubTask;
import com.git.hui.jobclaw.plugins.plannotebook.model.SubTaskState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 模拟面试四阶段状态机与 PlanNotebook 协同服务。
 *
 * // AI-GENERATED AIDEV-NOTE: 结合 JD 与 user.md 初始化四阶段，按回答深度推进并写薄弱点。
 */
@Slf4j
@Component
public class MockInterviewStateService {

    public static final int MAX_FOLLOW_UPS_PER_STAGE = 2;

    private static final Pattern DEPTH_CUE_PATTERN = Pattern.compile(
            "(因为|原理|底层|数据结构|复杂度|锁|事务|隔离|索引|缓存|异步|幂等|降级|限流|分片|耗时|qps|tps|ms|%|取舍|对比)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern SHALLOW_EVASIVE_PATTERN = Pattern.compile(
            "^(不知道|不太清楚|忘了|没看过|只会用|不清楚|不会|跳过)[。！!.,，\\s]*$"
    );

    private final PlanNotebook planNotebook;
    private final ObjectProvider<IJobSearchService> jobSearchServiceProvider;
    private final InterviewWeaknessMemoryRecorder weaknessMemoryRecorder;
    private final Resource workspaceResource;
    private final ConcurrentHashMap<String, SessionInterviewContext> activeSessions = new ConcurrentHashMap<>();

    public record StageAdvanceOutcome(
            boolean advanced,
            int activeStageIndex,
            String activeStageDescription,
            int followUpCountInStage,
            Plan plan,
            String guidanceForInterviewer
    ) {
    }

    private static final class SessionInterviewContext {
        private final Long ocId;
        private final String targetTitle;
        private int currentStageFollowUps;

        private SessionInterviewContext(Long ocId, String targetTitle) {
            this.ocId = ocId;
            this.targetTitle = targetTitle;
            this.currentStageFollowUps = 0;
        }
    }

    public MockInterviewStateService(PlanNotebook planNotebook,
                                     ObjectProvider<IJobSearchService> jobSearchServiceProvider,
                                     InterviewWeaknessMemoryRecorder weaknessMemoryRecorder,
                                     @Value("${agent.workspace:workspace}") Resource workspaceResource) {
        this.planNotebook = planNotebook;
        this.jobSearchServiceProvider = jobSearchServiceProvider;
        this.weaknessMemoryRecorder = weaknessMemoryRecorder;
        this.workspaceResource = workspaceResource;
    }

    /**
     * 基于目标岗位 JD 与用户 user.md 初始化四阶段面试考察计划，并将阶段 0 置为 IN_PROGRESS。
     */
    public Plan initializeInterviewPlan(String rawUserId,
                                        Long ocId,
                                        String naturalTargetHint,
                                        ToolContext toolContext) {
        String userId = sanitizeUserId(rawUserId);
        OcJobInfo job = null;
        if (ocId != null && ocId > 0) {
            IJobSearchService searchService = jobSearchServiceProvider.getIfAvailable();
            if (searchService != null) {
                job = searchService.getJobById(ocId).orElse(null);
            }
        }
        if (job != null) {
            GuardrailContext.recordAllowedJob(toolContext, job.getId(), job.getRelatedLink());
        }

        String userMd = loadUserMarkdown(userId);
        String targetTitle = buildTargetTitle(job, ocId, naturalTargetHint);
        String jdFocus = extractJdFocus(job, naturalTargetHint);
        String projectFocus = extractUserProjectFocus(userMd);

        List<String> fourStages = List.of(
                "八股问答：围绕「" + jdFocus + "」考察底层数据结构、并发机制与核心中间件运行机理",
                "项目深挖：结合候选人经历（" + projectFocus + "）追问模块职责边界、选型取舍、异常恢复与量化指标",
                "场景设计：针对「" + targetTitle + "」业务场景考察容量估算、高并发读写、一致性保障与降级方案",
                "综合复盘：输出八股问答/项目深挖/场景设计/逻辑表达四维评分卡，并将薄弱点沉淀至情景记忆"
        );

        String planName = "模拟面试 - " + targetTitle;
        planNotebook.create(userId, planName, fourStages);
        Plan startedPlan = planNotebook.updateSubtask(userId, 0, SubTaskState.IN_PROGRESS, null);
        activeSessions.put(userId, new SessionInterviewContext(job != null ? job.getId() : ocId, targetTitle));
        return startedPlan;
    }

    /**
     * 判断当前用户是否已有正在进行中的模拟面试四阶段计划。
     */
    public boolean hasActiveInterviewPlan(String rawUserId) {
        String userId = sanitizeUserId(rawUserId);
        return planNotebook.getCurrent(userId)
                .map(p -> p.name() != null && p.name().startsWith("模拟面试")
                        && p.subtasks().size() == 4
                        && p.subtasks().stream().anyMatch(t -> t.state() != SubTaskState.DONE))
                .orElse(false);
    }

    /**
     * 按候选人回答深度推进或停留追问：严格保证同一时刻最多一个子任务处于 IN_PROGRESS。
     */
    public StageAdvanceOutcome evaluateAnswerAndAdvance(String rawUserId,
                                                        String candidateAnswer,
                                                        Integer depthScoreFromCaller,
                                                        String stageAssessmentNote) {
        String userId = sanitizeUserId(rawUserId);
        Plan current = planNotebook.getCurrent(userId)
                .orElseGet(() -> initializeInterviewPlan(userId, null, "通用后端研发岗位", null));

        int currentIdx = findActiveStageIndex(current);
        if (currentIdx < 0) {
            return new StageAdvanceOutcome(
                    false,
                    current.subtasks().size() - 1,
                    "全部面试阶段已完成",
                    0,
                    current,
                    "四阶段考察均已完成，请输出最终综合评分卡。"
            );
        }

        // 若当前阶段尚处于 TODO，先激活为 IN_PROGRESS
        if (current.subtasks().get(currentIdx).state() == SubTaskState.TODO) {
            current = planNotebook.updateSubtask(userId, currentIdx, SubTaskState.IN_PROGRESS, null);
        }

        String activePlanName = current.name();
        SessionInterviewContext ctx = activeSessions.computeIfAbsent(
                userId, ignored -> new SessionInterviewContext(null, activePlanName));

        boolean deepEnough = isAnswerSufficientlyDeep(candidateAnswer, depthScoreFromCaller);
        if (!deepEnough && ctx.currentStageFollowUps < MAX_FOLLOW_UPS_PER_STAGE && currentIdx < 3) {
            ctx.currentStageFollowUps++;
            SubTask stayTask = current.subtasks().get(currentIdx);
            String guidance = String.format(
                    "候选人回答深度不足（当前阶段第 %d/%d 次追问），保持阶段 [%d] IN_PROGRESS，请围绕「%s」针对底层机理、边界条件或量化指标继续深挖追问。",
                    ctx.currentStageFollowUps, MAX_FOLLOW_UPS_PER_STAGE, currentIdx, stayTask.description()
            );
            return new StageAdvanceOutcome(
                    false,
                    currentIdx,
                    stayTask.description(),
                    ctx.currentStageFollowUps,
                    current,
                    guidance
            );
        }

        String doneNote = (stageAssessmentNote != null && !stageAssessmentNote.isBlank())
                ? stageAssessmentNote.trim()
                : (deepEnough ? "回答覆盖核心机制与实现细节，通过本阶段考察" : "已完成多轮追问探底，记录暴露短板并推进下一阶段");

        // 先将当前阶段置为 DONE，再将下一阶段置为 IN_PROGRESS，严格遵守 PlanNotebook 单一 IN_PROGRESS 约束
        Plan afterDone = planNotebook.updateSubtask(userId, currentIdx, SubTaskState.DONE, doneNote);
        ctx.currentStageFollowUps = 0;

        int nextIdx = currentIdx + 1;
        if (nextIdx < afterDone.subtasks().size()) {
            Plan afterNext = planNotebook.updateSubtask(userId, nextIdx, SubTaskState.IN_PROGRESS, null);
            SubTask nextTask = afterNext.subtasks().get(nextIdx);
            String guidance = nextIdx == 3
                    ? "前三阶段考察已完成，现已进入阶段 [3] 综合复盘，请调用 concludeInterviewWithScorecard 输出维度评分卡并沉淀薄弱点。"
                    : "已推进至阶段 [" + nextIdx + "]，请围绕「" + nextTask.description() + "」提出首个针对性问题。";
            return new StageAdvanceOutcome(
                    true,
                    nextIdx,
                    nextTask.description(),
                    0,
                    afterNext,
                    guidance
            );
        }

        return new StageAdvanceOutcome(
                true,
                currentIdx,
                afterDone.subtasks().get(currentIdx).description(),
                0,
                afterDone,
                "全部阶段已完成。"
        );
    }

    /**
     * 完成阶段 3 综合复盘：关闭 PlanNotebook 未结子任务，生成维度评分卡并将薄弱点写入情景记忆（分类 weakness）。
     */
    public InterviewScorecard concludeInterview(String rawUserId,
                                                int principleScore,
                                                int projectDepthScore,
                                                int scenarioDesignScore,
                                                int communicationScore,
                                                List<String> strengths,
                                                List<String> weaknesses,
                                                String reviewAdvice) {
        String userId = sanitizeUserId(rawUserId);
        SessionInterviewContext ctx = activeSessions.get(userId);
        Long ocId = ctx != null ? ctx.ocId : null;
        String targetTitle = ctx != null ? ctx.targetTitle : "目标研发岗位";

        Optional<Plan> currentOpt = planNotebook.getCurrent(userId);
        if (currentOpt.isPresent()) {
            Plan plan = currentOpt.get();
            for (SubTask subTask : plan.subtasks()) {
                if (subTask.state() == SubTaskState.DONE || subTask.state() == SubTaskState.ABANDONED) {
                    continue;
                }
                if (subTask.index() == plan.subtasks().size() - 1) {
                    planNotebook.updateSubtask(userId, subTask.index(), SubTaskState.DONE, "已生成四维综合评分卡并沉淀薄弱点");
                } else {
                    planNotebook.updateSubtask(userId, subTask.index(), SubTaskState.DONE, "合并至综合复盘收尾");
                }
            }
        }

        int pScore = clampScore(principleScore);
        int projScore = clampScore(projectDepthScore);
        int scenScore = clampScore(scenarioDesignScore);
        int commScore = clampScore(communicationScore);
        int overall = (int) Math.round(pScore * 0.30 + projScore * 0.30 + scenScore * 0.25 + commScore * 0.15);

        List<String> normalizedWeaknesses = normalizeWeaknesses(weaknesses, pScore, projScore, scenScore);
        String sourceId = ocId != null ? "mock-interview-oc-" + ocId : "mock-interview";
        List<EpisodicFact> persisted = weaknessMemoryRecorder.recordWeaknesses(userId, sourceId, normalizedWeaknesses);
        log.info("Mock interview concluded for user={}, overallScore={}, persistedWeaknesses={}",
                userId, overall, persisted.size());

        activeSessions.remove(userId);

        String finalAdvice = (reviewAdvice != null && !reviewAdvice.isBlank())
                ? reviewAdvice.trim()
                : "建议针对上述薄弱点逐项梳理底层源码机制，并在简历项目描述中补齐压测指标与故障兜底方案。";

        return new InterviewScorecard(
                ocId,
                targetTitle,
                pScore,
                projScore,
                scenScore,
                commScore,
                overall,
                strengths == null ? List.of() : strengths,
                normalizedWeaknesses,
                finalAdvice
        );
    }

    static boolean isAnswerSufficientlyDeep(String candidateAnswer, Integer callerDepthScore) {
        if (callerDepthScore != null) {
            return callerDepthScore >= 65;
        }
        if (candidateAnswer == null || candidateAnswer.isBlank()) {
            return false;
        }
        String trimmed = candidateAnswer.trim();
        if (SHALLOW_EVASIVE_PATTERN.matcher(trimmed).matches()) {
            return false;
        }
        if (trimmed.length() < 28) {
            return false;
        }
        return trimmed.length() >= 65 || DEPTH_CUE_PATTERN.matcher(trimmed).find();
    }

    private static int findActiveStageIndex(Plan plan) {
        for (SubTask task : plan.subtasks()) {
            if (task.state() == SubTaskState.IN_PROGRESS) {
                return task.index();
            }
        }
        for (SubTask task : plan.subtasks()) {
            if (task.state() == SubTaskState.TODO) {
                return task.index();
            }
        }
        return -1;
    }

    private String loadUserMarkdown(String userId) {
        try {
            Path userFile = workspaceResource.getFile().toPath()
                    .resolve("users")
                    .resolve(userId)
                    .resolve("user.md")
                    .normalize();
            if (Files.exists(userFile)) {
                return Files.readString(userFile, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            log.debug("No user.md found for user {}", userId, e);
        }
        return "";
    }

    private static String buildTargetTitle(OcJobInfo job, Long ocId, String naturalHint) {
        if (job != null) {
            String company = job.getCompanyName() == null ? "" : job.getCompanyName().trim();
            String pos = job.getPosition() == null ? "技术研发岗" : job.getPosition().trim();
            return (company.isEmpty() ? pos : company + "·" + pos) + "(ID:" + job.getId() + ")";
        }
        if (naturalHint != null && !naturalHint.isBlank()) {
            String clean = naturalHint.trim();
            return clean.length() > 36 ? clean.substring(0, 36) : clean;
        }
        if (ocId != null && ocId > 0) {
            return "岗位编号#" + ocId;
        }
        return "后端研发工程师";
    }

    private static String extractJdFocus(OcJobInfo job, String naturalHint) {
        if (job != null) {
            if (job.getTechTags() != null && !job.getTechTags().isBlank()) {
                return job.getTechTags().trim();
            }
            if (job.getJobAnnouncement() != null && !job.getJobAnnouncement().isBlank()) {
                String ann = job.getJobAnnouncement().replaceAll("\\s+", " ").trim();
                return ann.length() > 48 ? ann.substring(0, 48) + "..." : ann;
            }
            if (job.getPosition() != null && !job.getPosition().isBlank()) {
                return job.getPosition().trim();
            }
        }
        if (naturalHint != null && !naturalHint.isBlank()) {
            String clean = naturalHint.trim();
            return clean.length() > 40 ? clean.substring(0, 40) : clean;
        }
        return "Java核心基础、并发编程、MySQL索引事务与Redis缓存架构";
    }

    private static String extractUserProjectFocus(String userMd) {
        if (userMd == null || userMd.isBlank()) {
            return "候选人核心实战项目与架构设计经历";
        }
        String compact = userMd.replaceAll("\\s+", " ").trim();
        return compact.length() > 50 ? compact.substring(0, 50) + "..." : compact;
    }

    private static List<String> normalizeWeaknesses(List<String> rawWeaknesses,
                                                    int pScore,
                                                    int projScore,
                                                    int scenScore) {
        List<String> result = new ArrayList<>();
        if (rawWeaknesses != null) {
            for (String w : rawWeaknesses) {
                if (w != null && !w.isBlank()) {
                    result.add(w.trim());
                }
            }
        }
        if (result.isEmpty()) {
            if (pScore < 75) {
                result.add("核心框架与中间件底层运行机制阐述不够深入");
            }
            if (projScore < 75) {
                result.add("项目经历缺少技术选型对比取舍与量化性能指标支撑");
            }
            if (scenScore < 75) {
                result.add("高并发场景设计对异常兜底、幂等与数据一致性考虑不完整");
            }
        }
        return result;
    }

    static String sanitizeUserId(String rawUserId) {
        if (rawUserId == null || rawUserId.isBlank()) {
            return "anonymous_user";
        }
        String sanitized = rawUserId.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        return sanitized.isEmpty() ? "anonymous_user" : sanitized;
    }

    private static int clampScore(int score) {
        return Math.max(0, Math.min(100, score));
    }
}
