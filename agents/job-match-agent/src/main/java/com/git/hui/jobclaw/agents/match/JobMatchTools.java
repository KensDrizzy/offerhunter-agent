package com.git.hui.jobclaw.agents.match;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.apis.context.UserBo;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.service.IJobApplicationService;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 人岗多维匹配诊断与投递看板写入工具集。
 *
 * // AI-GENERATED AIDEV-NOTE: 核验硬门槛、技能重合度、项目量化证据并对接投递看板。
 */
@Slf4j
@Component
public class JobMatchTools {

    private static final List<String> KNOWN_TECH_SKILLS = List.of(
            "Java", "Spring Boot", "Spring Cloud", "Spring AI", "LangGraph4J", "LangChain",
            "MySQL", "PostgreSQL", "Redis", "Kafka", "RocketMQ", "RabbitMQ",
            "Elasticsearch", "Lucene", "MyBatis", "JPA", "Hibernate",
            "Netty", "JVM", "JUC", "Docker", "Kubernetes", "Linux",
            "Go", "Golang", "Python", "C++", "Rust",
            "React", "Next.js", "TypeScript", "JavaScript", "Vue", "TailwindCSS",
            "RAG", "Agent", "MCP", "向量检索", "分布式", "微服务", "高并发",
            "Flink", "Spark", "ClickHouse", "MongoDB"
    );

    private static final Pattern QUANTIFIED_METRIC_PATTERN = Pattern.compile(
            "(\\d+(\\.\\d+)?\\s*(%|ms|毫秒|秒|s|qps|tps|倍|万|w\\+|条/秒))|(提升|降低|缩短|压降|支撑)",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PROJECT_SECTION_PATTERN = Pattern.compile(
            "(项目经历|项目经验|实习经历|工作经历|负责|主导|落地|实现|架构|优化)"
    );

    private final ObjectProvider<IJobSearchService> jobSearchServiceProvider;
    private final ObjectProvider<IJobApplicationService> jobApplicationServiceProvider;
    private final ObjectProvider<IUserService> userServiceProvider;
    private final ObjectProvider<IIdentityAgent> identityAgentProvider;
    private final Resource workspaceResource;

    public JobMatchTools(ObjectProvider<IJobSearchService> jobSearchServiceProvider,
                         ObjectProvider<IJobApplicationService> jobApplicationServiceProvider,
                         ObjectProvider<IUserService> userServiceProvider,
                         ObjectProvider<IIdentityAgent> identityAgentProvider,
                         @Value("${agent.workspace:workspace}") Resource workspaceResource) {
        this.jobSearchServiceProvider = jobSearchServiceProvider;
        this.jobApplicationServiceProvider = jobApplicationServiceProvider;
        this.userServiceProvider = userServiceProvider;
        this.identityAgentProvider = identityAgentProvider;
        this.workspaceResource = workspaceResource;
    }

    @Tool(description = "按岗位编号(ocId)读取目标岗位的真实详情（公司、岗位、城市、薪资、学历要求、技术栈、岗位公告与投递链接）")
    public String loadTargetJobDetail(
            @ToolParam(description = "目标岗位编号 ocId") Long ocId,
            ToolContext toolContext) {
        if (ocId == null || ocId <= 0) {
            return "参数错误：请提供有效的正整数岗位编号(ocId)。";
        }
        IJobSearchService searchService = jobSearchServiceProvider.getIfAvailable();
        if (searchService == null) {
            return "职位检索服务暂不可用，无法读取岗位编号 " + ocId + " 的详情。";
        }
        OcJobInfo job = searchService.getJobById(ocId).orElse(null);
        if (job == null) {
            return "未查询到编号为 " + ocId + " 的已发布岗位，请确认岗位编号是否正确或先检索职位库。";
        }
        GuardrailContext.recordAllowedJob(toolContext, job.getId(), job.getRelatedLink());
        return formatJobDetail(job);
    }

    @Tool(description = "结合目标岗位详情与候选人三层画像（及当前会话粘贴的简历 Markdown 摘要）执行多维人岗匹配评分与证据缺口诊断")
    public String diagnoseJobMatch(
            @ToolParam(description = "目标岗位编号 ocId") Long ocId,
            @ToolParam(description = "候选人在会话中补充或粘贴的简历 Markdown 摘要，若无则传空字符串", required = false)
            String resumeMarkdownSummary,
            ToolContext toolContext) {
        if (ocId == null || ocId <= 0) {
            return "参数错误：请提供有效的目标岗位编号(ocId)。";
        }
        IJobSearchService searchService = jobSearchServiceProvider.getIfAvailable();
        if (searchService == null) {
            return "职位检索服务暂不可用，无法评估岗位编号 " + ocId + "。";
        }
        OcJobInfo job = searchService.getJobById(ocId).orElse(null);
        if (job == null) {
            return "未找到编号为 " + ocId + " 的目标岗位，无法生成匹配诊断报告。";
        }
        GuardrailContext.recordAllowedJob(toolContext, job.getId(), job.getRelatedLink());

        String userId = extractUserId(toolContext);
        String combinedProfile = loadCandidateProfileMarkdown(userId, resumeMarkdownSummary);
        MatchDiagnosisReport report = analyzeSkillOverlap(combinedProfile, job);
        return report.toMarkdownSummary();
    }

    @Tool(description = "将目标岗位的匹配评分与差距摘要一键存入用户个人投递看板（支持 SAVED / INTERESTED / APPLIED 等阶段）")
    public String saveToUserKanban(
            @ToolParam(description = "目标岗位编号 ocId") Long ocId,
            @ToolParam(description = "匹配综合得分(0-100)") Integer matchScore,
            @ToolParam(description = "差距诊断摘要与待补强重点") String gapSummary,
            @ToolParam(description = "投递备注，可为空", required = false) String notes,
            ToolContext toolContext) {
        String jobClawUserId = extractUserId(toolContext);
        return saveApplicationToKanban(jobClawUserId, ocId, matchScore == null ? 60 : matchScore, gapSummary, notes);
    }

    /**
     * 核心确定性诊断逻辑：评估硬门槛、技能重合度、项目量化证据缺口并生成结构化报告。
     */
    public MatchDiagnosisReport analyzeSkillOverlap(String candidateProfileMd, OcJobInfo job) {
        String safeProfile = candidateProfileMd == null ? "" : candidateProfileMd.trim();
        MatchDiagnosisReport.HardThresholdResult hardThreshold = evaluateHardThresholds(safeProfile, job);

        Set<String> jobSkills = extractSkillsFromJob(job);
        List<String> matchedSkills = new ArrayList<>();
        List<String> missingSkills = new ArrayList<>();

        String lowerProfile = safeProfile.toLowerCase(Locale.ROOT);
        for (String skill : jobSkills) {
            if (containsSkill(lowerProfile, skill)) {
                matchedSkills.add(skill);
            } else {
                missingSkills.add(skill);
            }
        }

        List<String> evidenceGaps = diagnoseEvidenceGaps(safeProfile, matchedSkills, missingSkills);
        List<String> resumeTips = buildResumeOptimizationTips(job, matchedSkills, missingSkills, evidenceGaps, hardThreshold);

        int overallScore = calculateScore(hardThreshold, matchedSkills.size(), jobSkills.size(), safeProfile, evidenceGaps);
        String advice = buildDeliveryAdvice(job, overallScore, hardThreshold);

        return new MatchDiagnosisReport(
                job.getId(),
                job.getCompanyName(),
                job.getPosition(),
                hardThreshold,
                overallScore,
                matchedSkills,
                missingSkills,
                evidenceGaps,
                resumeTips,
                advice
        );
    }

    public String saveApplicationToKanban(String jobClawUserId, Long ocId, int matchScore, String gapSummary, String notes) {
        if (ocId == null || ocId <= 0) {
            return "保存失败：岗位编号(ocId)无效。";
        }
        IJobApplicationService applicationService = jobApplicationServiceProvider.getIfAvailable();
        if (applicationService == null) {
            return "投递看板服务尚未挂载，暂时无法持久化保存岗位 " + ocId + "。";
        }
        Long numericUserId = resolveNumericUserId(jobClawUserId);
        if (numericUserId == null) {
            return "当前为未登录访客态，请先登录求职派账号后再将岗位存入个人投递看板。";
        }
        int clampedScore = Math.max(0, Math.min(100, matchScore));
        String safeGap = (gapSummary == null || gapSummary.isBlank()) ? "待补充项目量化证据" : gapSummary.trim();
        String safeNotes = notes == null ? "" : notes.trim();

        IJobApplicationService.ApplicationItem saved = applicationService.upsertApplication(
                numericUserId,
                ocId,
                "SAVED",
                clampedScore,
                safeGap,
                LocalDateTime.now().plusDays(2),
                safeNotes
        );
        return String.format(
                "已存入个人投递看板：记录ID=%s，岗位=%s - %s（ocId=%d），阶段=%s，匹配分=%d。",
                saved.id(),
                saved.companyName() == null ? "-" : saved.companyName(),
                saved.position() == null ? "-" : saved.position(),
                saved.ocId(),
                saved.stage(),
                saved.matchScore() == null ? clampedScore : saved.matchScore()
        );
    }

    private MatchDiagnosisReport.HardThresholdResult evaluateHardThresholds(String profile, OcJobInfo job) {
        String eduReq = firstNonBlank(job.getEducation(), inferEducationRequirement(job));
        String candidateEdu = detectEducationLevel(profile);
        String expReq = firstNonBlank(job.getExperience(), job.getRecruitmentType(), job.getRecruitmentTarget(), "不限");
        String locReq = firstNonBlank(job.getJobLocation(), "不限");

        List<String> blockReasons = new ArrayList<>();
        int reqRank = educationRank(eduReq);
        int candRank = educationRank(candidateEdu);
        if (reqRank > 0 && candRank > 0 && candRank < reqRank) {
            blockReasons.add("岗位要求学历为「" + eduReq + "」，当前画像学历为「" + candidateEdu + "」");
        }

        if (isExperiencedRequirement(expReq) && isFreshGraduateProfile(profile)) {
            blockReasons.add("岗位要求社招工作年限（" + expReq + "），当前画像为在校/应届背景");
        }

        return new MatchDiagnosisReport.HardThresholdResult(
                blockReasons.isEmpty(),
                eduReq,
                candidateEdu.isBlank() ? "未注明" : candidateEdu,
                expReq,
                locReq,
                blockReasons
        );
    }

    private Set<String> extractSkillsFromJob(OcJobInfo job) {
        Set<String> skills = new LinkedHashSet<>();
        if (job.getTechTags() != null && !job.getTechTags().isBlank()) {
            String[] rawTags = job.getTechTags().split("[,，/、;；|\\n]+");
            for (String tag : rawTags) {
                String trimmed = tag.trim();
                if (trimmed.length() >= 2) {
                    skills.add(trimmed);
                }
            }
        }
        String combinedJobText = ((job.getPosition() == null ? "" : job.getPosition()) + " "
                + (job.getJobAnnouncement() == null ? "" : job.getJobAnnouncement()) + " "
                + (job.getRemarks() == null ? "" : job.getRemarks())).toLowerCase(Locale.ROOT);
        for (String candidateSkill : KNOWN_TECH_SKILLS) {
            if (containsSkill(combinedJobText, candidateSkill)) {
                boolean alreadyCovered = skills.stream()
                        .anyMatch(existing -> existing.equalsIgnoreCase(candidateSkill));
                if (!alreadyCovered) {
                    skills.add(candidateSkill);
                }
            }
        }
        return skills;
    }

    private static boolean containsSkill(String lowerText, String skill) {
        String lowerSkill = skill.toLowerCase(Locale.ROOT);
        if ("go".equals(lowerSkill)) {
            return Pattern.compile("(?<![a-z0-9])go(?![a-z0-9])").matcher(lowerText).find()
                    || lowerText.contains("golang");
        }
        return lowerText.contains(lowerSkill);
    }

    private List<String> diagnoseEvidenceGaps(String profile, List<String> matchedSkills, List<String> missingSkills) {
        List<String> gaps = new ArrayList<>();
        if (profile.isBlank()) {
            gaps.add("当前候选人画像或简历摘要为空，缺少教育背景、核心技术栈与项目实战经历支撑。");
            return gaps;
        }
        boolean hasProjectContext = PROJECT_SECTION_PATTERN.matcher(profile).find();
        boolean hasMetrics = QUANTIFIED_METRIC_PATTERN.matcher(profile).find();

        if (!matchedSkills.isEmpty() && !hasProjectContext) {
            gaps.add("已命中的技能（" + String.join("、", matchedSkills.subList(0, Math.min(3, matchedSkills.size())))
                    + "）仅以关键词形式出现，缺少具体项目模块、职责边界与落地过程描述。");
        }
        if (!hasMetrics) {
            gaps.add("项目或经历描述缺少量化成果指标（如接口延迟下降比例、并发吞吐量、检索准确率或覆盖率），说服力不足。");
        }
        if (!missingSkills.isEmpty()) {
            List<String> topMissing = missingSkills.subList(0, Math.min(4, missingSkills.size()));
            gaps.add("岗位要求的核心能力「" + String.join("、", topMissing) + "」在当前画像中未体现任何实践证据。");
        }
        if (gaps.isEmpty()) {
            gaps.add("核心技术栈与项目量化证据较完整，建议进一步补充复杂故障排查或架构取舍细节以应对深挖。");
        }
        return gaps;
    }

    private List<String> buildResumeOptimizationTips(OcJobInfo job,
                                                     List<String> matchedSkills,
                                                     List<String> missingSkills,
                                                     List<String> evidenceGaps,
                                                     MatchDiagnosisReport.HardThresholdResult hardThreshold) {
        List<String> tips = new ArrayList<>();
        if (!matchedSkills.isEmpty()) {
            tips.add("将已匹配的「" + String.join("、", matchedSkills.subList(0, Math.min(4, matchedSkills.size())))
                    + "」前置到专业技能首行，并在第一段核心项目中用「业务痛点-技术方案-量化结果」闭环展开。");
        }
        if (!missingSkills.isEmpty()) {
            tips.add("针对目标岗位「" + firstNonBlank(job.getPosition(), "核心研发") + "」要求，评估是否具备「"
                    + String.join("、", missingSkills.subList(0, Math.min(3, missingSkills.size())))
                    + "」的同类项目积累，若有请显式补齐技术名词与落地场景。");
        }
        if (!evidenceGaps.isEmpty()) {
            tips.add("为每段项目经历补充至少 1~2 项可核验数据（例如耗时从 X ms 降至 Y ms、准确率提升 Z%），避免空泛罗列职责。");
        }
        if (!hardThreshold.passed()) {
            tips.add("存在硬门槛差距，建议优先选择同企业校招/实习通道或学历要求匹配度更高的平替岗位投递。");
        }
        return tips;
    }

    private int calculateScore(MatchDiagnosisReport.HardThresholdResult hardThreshold,
                               int matchedCount,
                               int totalJobSkills,
                               String profile,
                               List<String> evidenceGaps) {
        if (profile.isBlank()) {
            return hardThreshold.passed() ? 25 : 15;
        }
        double skillRatio = totalJobSkills == 0 ? 0.7 : (double) matchedCount / totalJobSkills;
        double baseScore = 30.0 + skillRatio * 50.0;

        if (PROJECT_SECTION_PATTERN.matcher(profile).find()) {
            baseScore += 10.0;
        }
        if (QUANTIFIED_METRIC_PATTERN.matcher(profile).find()) {
            baseScore += 10.0;
        }
        if (!hardThreshold.passed()) {
            baseScore -= 28.0;
        }
        if (evidenceGaps.size() >= 3) {
            baseScore -= 6.0;
        }
        return (int) Math.max(5, Math.min(98, Math.round(baseScore)));
    }

    private String buildDeliveryAdvice(OcJobInfo job,
                                       int overallScore,
                                       MatchDiagnosisReport.HardThresholdResult hardThreshold) {
        String referralHint = (job.getInternalReferralCode() != null && !job.getInternalReferralCode().isBlank())
                ? "（可使用内推码：" + job.getInternalReferralCode().trim() + "）"
                : "";
        if (!hardThreshold.passed()) {
            return "硬性条件存在明显偏差，不建议盲目主投该岗位；建议优先投递门槛匹配的同方向岗位" + referralHint + "。";
        }
        if (overallScore >= 75) {
            return "人岗匹配度较高，建议优先定制简历摘要后立即投递" + referralHint + "，并启动针对性模拟面试。";
        }
        if (overallScore >= 55) {
            return "具备一定基础但存在技能或量化证据短板，建议先按诊断意见补强核心项目描述后再投递" + referralHint + "。";
        }
        return "当前技术栈重合度偏低，建议先存入投递看板跟踪，优先补齐核心缺口模块后再评估投递" + referralHint + "。";
    }

    private String loadCandidateProfileMarkdown(String userId, String resumeMarkdownSummary) {
        StringBuilder sb = new StringBuilder();
        if (userId != null && !userId.isBlank() && userId.matches("^[a-zA-Z0-9_-]+$")) {
            try {
                Path userDir = workspaceResource.getFile().toPath().resolve("users").resolve(userId).normalize();
                for (String fileName : List.of("user.md", "identity.md", "info.md", "soul.md")) {
                    Path file = userDir.resolve(fileName);
                    if (Files.exists(file)) {
                        sb.append(Files.readString(file, StandardCharsets.UTF_8)).append("\n");
                    }
                }
            } catch (IOException e) {
                log.debug("Unable to read workspace profile files for user {}", userId, e);
            }
            IIdentityAgent identityAgent = identityAgentProvider.getIfAvailable();
            if (identityAgent != null && sb.isEmpty()) {
                String built = identityAgent.buildSystemPrompt(userId);
                if (built != null && !built.isBlank()) {
                    sb.append(built).append("\n");
                }
            }
        }
        if (resumeMarkdownSummary != null && !resumeMarkdownSummary.isBlank()) {
            sb.append("\n## 会话补充简历摘要\n").append(resumeMarkdownSummary.trim()).append("\n");
        }
        return sb.toString().trim();
    }

    private Long resolveNumericUserId(String jobClawUserId) {
        if (jobClawUserId == null || jobClawUserId.isBlank() || jobClawUserId.startsWith("guest")) {
            return null;
        }
        IUserService userService = userServiceProvider.getIfAvailable();
        if (userService != null) {
            UserBo userBo = userService.getUser(jobClawUserId);
            if (userBo != null && userBo.userId() != null) {
                return userBo.userId();
            }
        }
        try {
            return Long.parseLong(jobClawUserId.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String extractUserId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return "";
        }
        Map<String, Object> ctx = toolContext.getContext();
        Object uid = ctx.get("jobClawUserId");
        return uid == null ? "" : String.valueOf(uid);
    }

    private static String formatJobDetail(OcJobInfo job) {
        return String.format("""
                        ### 目标岗位详情（ocId: %d）
                        - **公司名称**：%s（%s / %s）
                        - **招聘岗位**：%s
                        - **工作地点**：%s
                        - **招聘类型 / 对象**：%s / %s
                        - **薪资待遇**：%s
                        - **学历 / 经验要求**：%s / %s
                        - **技术标签**：%s
                        - **内推码**：%s
                        - **投递链接**：%s
                        - **岗位要求与公告**：%s
                        """,
                job.getId(),
                firstNonBlank(job.getCompanyName(), "未知公司"),
                firstNonBlank(job.getCompanyType(), "未知性质"),
                firstNonBlank(job.getCompanyIndustry(), "未知行业"),
                firstNonBlank(job.getPosition(), "未知岗位"),
                firstNonBlank(job.getJobLocation(), "不限"),
                firstNonBlank(job.getRecruitmentType(), "不限"),
                firstNonBlank(job.getRecruitmentTarget(), "不限"),
                firstNonBlank(job.getSalary(), "面议"),
                firstNonBlank(job.getEducation(), "不限"),
                firstNonBlank(job.getExperience(), "不限"),
                firstNonBlank(job.getTechTags(), "未标注"),
                firstNonBlank(job.getInternalReferralCode(), "无"),
                firstNonBlank(job.getRelatedLink(), "暂无链接"),
                firstNonBlank(job.getJobAnnouncement(), "暂无详细说明")
        );
    }

    private static String inferEducationRequirement(OcJobInfo job) {
        String text = (job.getJobAnnouncement() == null ? "" : job.getJobAnnouncement()) + " "
                + (job.getRemarks() == null ? "" : job.getRemarks());
        return detectEducationLevel(text).isBlank() ? "不限" : detectEducationLevel(text);
    }

    private static String detectEducationLevel(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        if (text.contains("博士")) {
            return "博士";
        }
        if (text.contains("硕士") || text.contains("研究生")) {
            return "硕士";
        }
        if (text.contains("本科") || text.contains("学士") || text.contains("985") || text.contains("211")) {
            return "本科";
        }
        if (text.contains("大专") || text.contains("专科")) {
            return "专科";
        }
        return "";
    }

    private static int educationRank(String edu) {
        if (edu == null || edu.isBlank() || edu.contains("不限")) {
            return 0;
        }
        if (edu.contains("博士")) {
            return 4;
        }
        if (edu.contains("硕士") || edu.contains("研究生")) {
            return 3;
        }
        if (edu.contains("本科") || edu.contains("学士")) {
            return 2;
        }
        if (edu.contains("专科") || edu.contains("大专")) {
            return 1;
        }
        return 0;
    }

    private static boolean isExperiencedRequirement(String expReq) {
        if (expReq == null) {
            return false;
        }
        return Pattern.compile("([2-9]|1\\d)\\s*年").matcher(expReq).find()
                && !expReq.contains("应届") && !expReq.contains("校招");
    }

    private static boolean isFreshGraduateProfile(String profile) {
        if (profile == null) {
            return false;
        }
        return (profile.contains("应届") || profile.contains("在校") || Pattern.compile("202[5-9]届").matcher(profile).find())
                && !Pattern.compile("([2-9]|1\\d)\\s*年(工作|研发|开发)经验").matcher(profile).find();
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }
}
