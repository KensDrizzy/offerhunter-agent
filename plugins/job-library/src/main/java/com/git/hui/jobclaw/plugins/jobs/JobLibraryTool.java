package com.git.hui.jobclaw.plugins.jobs;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.models.CommonDict;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.core.apis.service.ICommonDictService;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 职位库混合检索工具。
 * 基于 HybridJobSearchEngine（结构化硬过滤 + 加权 BM25 + HNSW 向量 + RRF + Rerank）执行岗位召回，
 * 命中后将真实 ocId 与投递链接注册至 GuardrailContext 白名单，并在 0 命中时生成自适应放宽重检建议。
 *
 * // AI-GENERATED AIDEV-NOTE: 衔接 Lucene 9 混合检索引擎、防幻觉白名单与零命中放宽提示
 */
@Slf4j
@Component
public class JobLibraryTool {

    private static final Map<String, List<String>> ADJACENT_CITIES = Map.ofEntries(
            Map.entry("北京", List.of("天津", "上海")),
            Map.entry("上海", List.of("杭州", "苏州", "南京")),
            Map.entry("杭州", List.of("上海", "苏州", "南京")),
            Map.entry("深圳", List.of("广州", "东莞", "珠海")),
            Map.entry("广州", List.of("深圳", "佛山", "东莞")),
            Map.entry("南京", List.of("上海", "杭州", "苏州")),
            Map.entry("苏州", List.of("上海", "杭州", "南京")),
            Map.entry("成都", List.of("重庆", "西安")),
            Map.entry("武汉", List.of("长沙", "合肥"))
    );

    @Autowired(required = false)
    private IJobSearchService jobSearchService;

    @Autowired(required = false)
    private ICommonDictService commonDictService;

    @Autowired(required = false)
    private HybridJobSearchEngine hybridJobSearchEngine;

    @Autowired(required = false)
    private JobIndexSynchronizer jobIndexSynchronizer;

    public JobLibraryTool() {
    }

    public JobLibraryTool(HybridJobSearchEngine hybridJobSearchEngine,
                          JobIndexSynchronizer jobIndexSynchronizer,
                          IJobSearchService jobSearchService,
                          ICommonDictService commonDictService) {
        this.hybridJobSearchEngine = hybridJobSearchEngine;
        this.jobIndexSynchronizer = jobIndexSynchronizer;
        this.jobSearchService = jobSearchService;
        this.commonDictService = commonDictService;
    }

    @Data
    public static class UserPreference {
        @JsonPropertyDescription("自然语言语义检索词，如：高并发分布式Java后端开发、大模型智能体研发")
        private String query;

        @JsonPropertyDescription("核心技术栈与技能标签列表，如：Java、Spring Boot、LangGraph4J、Redis")
        private List<String> techSkills;

        @JsonPropertyDescription("期望的公司类型，如：国企、事业单位、学校、银行、私企、外企等")
        private List<String> companyTypes;

        @JsonPropertyDescription("期望的行业，如：IT/互联网、金融、建筑、生物制药等")
        private List<String> industries;

        @JsonPropertyDescription("期望的工作地点，如：北京、上海、深圳、杭州等")
        private List<String> locations;

        @JsonPropertyDescription("招聘对象，如：2026年毕业生、应届生、3-5年经验等")
        private String recruitmentTarget;

        @JsonPropertyDescription("招聘类型，如：秋招、春招、社招、实习等")
        private List<String> recruitmentTypes;

        @JsonPropertyDescription("期望的岗位关键词，如：后端工程师、算法工程师、产品经理等")
        private List<String> positions;

        @JsonPropertyDescription("学历要求筛选，如：专科、本科、硕士、博士")
        private String education;

        @JsonPropertyDescription("工作经验筛选，如：实习、应届、1-3年、3-5年")
        private String experience;

        @JsonPropertyDescription("期望最低月薪（单位：千元/K），如 20 表示不低于 20k")
        private Integer minSalary;

        @JsonPropertyDescription("期望最高月薪（单位：千元/K），可选")
        private Integer maxSalary;

        @JsonPropertyDescription("返回结果数量，默认10条")
        private Integer pageSize;
    }

    @Data
    public static class JobSummary {
        private Long id;
        private String companyName;
        private String companyType;
        private String companyIndustry;
        private String position;
        private String jobLocation;
        private String recruitmentType;
        private String recruitmentTarget;
        private String salary;
        private String education;
        private String techTags;
        private String deadline;
        private String internalReferralCode;
        private String relatedLink;
    }

    @Tool(description = """
            查询职位库中可用的筛选选项，帮助用户了解支持的公司类型、行业、地点、招聘对象与招聘类型字典。
            当用户询问有哪些筛选维度、不确定某个筛选项填写什么值时调用此工具。
            """)
    public String getAvailableFilterOptions() {
        log.info("工具调用：查询可用筛选选项");
        try {
            if (commonDictService == null) {
                return "⚠️ 字典服务暂不可用，可直接按城市、岗位方向、技能标签、学历与期望薪资检索职位。";
            }
            List<CommonDict> dictList = commonDictService.queryByApp("oc");
            if (dictList == null || dictList.isEmpty()) {
                return "⚠️ 暂无可用的筛选选项\n\n💡 提示:\n• 请联系管理员配置字典数据";
            }

            StringBuilder sb = new StringBuilder("📋 可用的筛选选项\n\n");
            Map<String, List<DictItemVo>> dictItemMap = new HashMap<>();
            dictList.forEach(item -> {
                DictItemVo dictItemVo = new DictItemVo(item.getKey(), item.getValue(), item.getIntro(), item.getRemark());
                dictItemMap.computeIfAbsent(item.getKey(), k -> new ArrayList<>()).add(dictItemVo);
            });

            dictItemMap.forEach((key, value) -> {
                sb.append("**").append(getAppDisplayName(key, value.get(0).mark())).append("**\n\n");
                value.forEach(item -> {
                    if (item.value().equals(item.intro())) {
                        sb.append("- ").append(item.value()).append("\n\n");
                    } else {
                        sb.append("- ").append(item.intro()).append(": ").append(item.value()).append("\n\n");
                    }
                });
            });

            sb.append("---\n\n");
            sb.append("💡 使用提示:\n");
            sb.append("• 支持结合岗位关键词、技术栈标签（techSkills）、学历（education）与最低月薪（minSalary）组合筛选\n\n");
            return sb.toString();
        } catch (Exception e) {
            log.error("查询筛选选项失败", e);
            return "❌ 查询失败，请稍后重试";
        }
    }

    public record DictItemVo(String key, String value, String intro, String mark) {
    }

    private String getAppDisplayName(String app, String defaultValue) {
        return switch (app.toLowerCase()) {
            case "companytypeenum" -> "🏢 公司类型";
            case "recruitmenttargetenum" -> "🎯 招聘对象";
            case "recruitmenttypeenum" -> "📝 招聘类型";
            default -> StringUtils.isBlank(defaultValue) ? app : defaultValue;
        };
    }

    /**
     * 兼容无 ToolContext 的直接 Java 调用。
     */
    public String searchJobsByPreference(UserPreference preference) {
        return searchJobsByPreference(preference, null);
    }

    @Tool(description = """
            根据用户的求职偏好、技能标签与硬性条件，通过混合检索引擎（结构化硬过滤 + 加权 BM25 + 语义向量 + RRF 融合 + 多维精排）检索匹配岗位。
            返回结果包含真实岗位 ID（ocId）与官方投递链接。若严格条件命中数为 0，工具会自动探测相邻放宽条件并返回二次改写重检提示。
            """)
    public String searchJobsByPreference(UserPreference preference, ToolContext toolContext) {
        log.info("工具调用：混合检索职位, preference={}", preference);
        try {
            UserPreference safePref = preference != null ? preference : new UserPreference();
            int topN = (safePref.getPageSize() != null && safePref.getPageSize() > 0) ? safePref.getPageSize() : 10;
            String userId = extractUserId(toolContext);

            if (jobIndexSynchronizer != null) {
                jobIndexSynchronizer.ensureBootstrappedAndIncrementalSync();
            }

            List<OcJobInfo> matchedJobs = List.of();
            long totalCandidates = 0L;

            if (hybridJobSearchEngine != null && hybridJobSearchEngine.docCount() > 0) {
                JobSearchQuery searchQuery = toSearchQuery(safePref, userId, topN);
                HybridJobSearchEngine.SearchResult searchResult = hybridJobSearchEngine.search(searchQuery);
                matchedJobs = searchResult.jobs();
                totalCandidates = searchResult.totalCandidates();
            } else if (jobSearchService != null) {
                UserInterestRecommendReq req = buildRecommendRequest(safePref);
                PageListVo<OcJobInfo> dbResult = jobSearchService.recommend(req);
                if (dbResult != null && dbResult.getList() != null) {
                    matchedJobs = dbResult.getList();
                    totalCandidates = dbResult.getTotal();
                    if (hybridJobSearchEngine != null && !matchedJobs.isEmpty()) {
                        hybridJobSearchEngine.indexJobs(matchedJobs);
                    }
                }
            }

            if (matchedJobs.isEmpty()) {
                return buildEmptyResultWithRelaxationHints(safePref, userId);
            }

            // 将当轮真实召回的 ocId 与投递链接写入防幻觉白名单上下文
            for (OcJobInfo job : matchedJobs) {
                GuardrailContext.recordAllowedJob(toolContext, job.getId(), job.getRelatedLink());
            }

            List<JobSummary> summaries = matchedJobs.stream()
                    .map(this::convertToSummary)
                    .collect(Collectors.toList());
            return buildSuccessMessage(summaries, totalCandidates, topN, safePref);
        } catch (Exception e) {
            log.error("检索职位失败", e);
            return "❌ 检索失败，请稍后重试\n\n💡 提示:\n• 请检查筛选参数格式后重试";
        }
    }

    static JobSearchQuery toSearchQuery(UserPreference pref, String userId, int topN) {
        return JobSearchQuery.builder()
                .userId(userId)
                .queryText(pref.getQuery())
                .positions(pref.getPositions())
                .techSkills(pref.getTechSkills())
                .locations(pref.getLocations())
                .companyTypes(pref.getCompanyTypes())
                .industries(pref.getIndustries())
                .recruitmentTypes(pref.getRecruitmentTypes())
                .recruitmentTarget(pref.getRecruitmentTarget())
                .education(pref.getEducation())
                .experience(pref.getExperience())
                .minSalary(pref.getMinSalary())
                .maxSalary(pref.getMaxSalary())
                .topN(topN)
                .build();
    }

    private String buildEmptyResultWithRelaxationHints(UserPreference pref, String userId) {
        StringBuilder sb = new StringBuilder();
        sb.append("⚠️ 当前严格筛选条件下命中 0 个职位\n\n");

        if (hasFilterConditions(pref)) {
            sb.append("📋 当前严格条件:\n");
            if (pref.getLocations() != null && !pref.getLocations().isEmpty()) {
                sb.append("  • 地点: ").append(String.join(", ", pref.getLocations())).append("\n");
            }
            if (pref.getCompanyTypes() != null && !pref.getCompanyTypes().isEmpty()) {
                sb.append("  • 公司类型: ").append(String.join(", ", pref.getCompanyTypes())).append("\n");
            }
            if (pref.getEducation() != null && !pref.getEducation().isBlank()) {
                sb.append("  • 学历: ").append(pref.getEducation()).append("\n");
            }
            if (pref.getMinSalary() != null) {
                sb.append("  • 最低月薪: ").append(pref.getMinSalary()).append("k\n");
            }
            if (pref.getPositions() != null && !pref.getPositions().isEmpty()) {
                sb.append("  • 岗位词: ").append(String.join(", ", pref.getPositions())).append("\n");
            }
            if (pref.getTechSkills() != null && !pref.getTechSkills().isEmpty()) {
                sb.append("  • 技能词: ").append(String.join(", ", pref.getTechSkills())).append("\n");
            }
            sb.append("\n");
        }

        List<String> actionableHints = probeRelaxedCandidates(pref, userId);
        sb.append("[REWRITE_SUGGESTION] 建议发起二次改写查询:\n");
        if (!actionableHints.isEmpty()) {
            for (String hint : actionableHints) {
                sb.append("• ").append(hint).append("\n");
            }
        } else {
            sb.append("• 尝试移除 minSalary 或 companyTypes 硬性限制，保留核心岗位词重新调用 searchJobsByPreference\n");
            sb.append("• 将细分岗位名称改写为更通用的方向词（例如将细分框架词放宽为“后端”或“研发”）\n");
        }
        return sb.toString();
    }

    private List<String> probeRelaxedCandidates(UserPreference pref, String userId) {
        List<String> hints = new ArrayList<>();
        if (hybridJobSearchEngine == null || hybridJobSearchEngine.docCount() == 0) {
            if (pref.getLocations() != null && !pref.getLocations().isEmpty()) {
                Set<String> expanded = expandAdjacentCities(pref.getLocations());
                if (!expanded.isEmpty()) {
                    hints.add("放宽地点至同区域相邻城市: " + String.join("、", expanded));
                }
            }
            if (pref.getMinSalary() != null) {
                hints.add("移除或下调最低月薪限制（当前 " + pref.getMinSalary() + "k）后重新检索");
            }
            return hints;
        }

        JobSearchQuery base = toSearchQuery(pref, userId, 5);

        // Probe 1: Relax salary & education constraints
        if (pref.getMinSalary() != null || (pref.getEducation() != null && !pref.getEducation().isBlank())) {
            JobSearchQuery noSalaryEdu = new JobSearchQuery(
                    userId, base.queryText(), base.positions(), base.techSkills(),
                    base.locations(), base.companyTypes(), base.industries(),
                    base.recruitmentTypes(), base.recruitmentTarget(),
                    null, base.experience(), null, null, 5);
            int hits = hybridJobSearchEngine.search(noSalaryEdu).totalCandidates();
            if (hits > 0) {
                hints.add("放宽薪资/学历硬过滤（置空 minSalary 与 education）可召回 " + hits + " 个相关岗位，请立即改写重检");
            }
        }

        // Probe 2: Expand to adjacent cities or remove location constraint
        if (!base.locations().isEmpty()) {
            Set<String> adj = expandAdjacentCities(base.locations());
            if (!adj.isEmpty()) {
                List<String> mergedCities = new ArrayList<>(base.locations());
                mergedCities.addAll(adj);
                JobSearchQuery adjQuery = new JobSearchQuery(
                        userId, base.queryText(), base.positions(), base.techSkills(),
                        mergedCities, base.companyTypes(), base.industries(),
                        base.recruitmentTypes(), base.recruitmentTarget(),
                        base.education(), base.experience(), base.minSalary(), base.maxSalary(), 5);
                int adjHits = hybridJobSearchEngine.search(adjQuery).totalCandidates();
                if (adjHits > 0) {
                    hints.add("扩展至相邻城市 " + adj + " 可召回 " + adjHits + " 个岗位，建议加入 locations 重新检索");
                }
            }
            JobSearchQuery nationwideQuery = new JobSearchQuery(
                    userId, base.queryText(), base.positions(), base.techSkills(),
                    List.of(), base.companyTypes(), base.industries(),
                    base.recruitmentTypes(), base.recruitmentTarget(),
                    base.education(), base.experience(), null, null, 5);
            int allCityHits = hybridJobSearchEngine.search(nationwideQuery).totalCandidates();
            if (allCityHits > 0) {
                hints.add("不限城市可召回 " + allCityHits + " 个同类岗位，可放宽 locations 限制做二次检索");
            }
        }

        // Probe 3: Relax companyTypes
        if (!base.companyTypes().isEmpty()) {
            JobSearchQuery noCompanyType = new JobSearchQuery(
                    userId, base.queryText(), base.positions(), base.techSkills(),
                    base.locations(), List.of(), base.industries(),
                    base.recruitmentTypes(), base.recruitmentTarget(),
                    base.education(), base.experience(), base.minSalary(), base.maxSalary(), 5);
            int hits = hybridJobSearchEngine.search(noCompanyType).totalCandidates();
            if (hits > 0) {
                hints.add("放宽公司性质限制（置空 companyTypes）可召回 " + hits + " 个同城匹配岗位");
            }
        }
        return hints;
    }

    private static Set<String> expandAdjacentCities(List<String> locations) {
        Set<String> expanded = new LinkedHashSet<>();
        for (String loc : locations) {
            if (loc == null) {
                continue;
            }
            String clean = loc.trim().replace("市", "");
            List<String> neighbors = ADJACENT_CITIES.get(clean);
            if (neighbors != null) {
                expanded.addAll(neighbors);
            }
        }
        locations.forEach(expanded::remove);
        return expanded;
    }

    private static String extractUserId(ToolContext toolContext) {
        if (toolContext != null && toolContext.getContext() != null) {
            Object val = toolContext.getContext().get("jobClawUserId");
            if (val instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return "total";
    }

    private UserInterestRecommendReq buildRecommendRequest(UserPreference preference) {
        UserInterestRecommendReq req = new UserInterestRecommendReq();
        if (preference != null) {
            req.setCompanyTypeList(preference.getCompanyTypes());
            req.setCompanyIndustryList(preference.getIndustries());
            req.setJobLocationList(preference.getLocations());
            req.setRecruitmentTarget(preference.getRecruitmentTarget());
            req.setRecruitmentTypeList(preference.getRecruitmentTypes());
            req.setPositionList(preference.getPositions());
            req.setPage(1);
            req.setSize(preference.getPageSize() != null ? preference.getPageSize() : 10);
        } else {
            req.setPage(1);
            req.setSize(10);
        }
        return req;
    }

    private JobSummary convertToSummary(OcJobInfo entity) {
        JobSummary summary = new JobSummary();
        summary.setId(entity.getId());
        summary.setCompanyName(entity.getCompanyName());
        summary.setCompanyType(entity.getCompanyType());
        summary.setCompanyIndustry(entity.getCompanyIndustry());
        summary.setPosition(entity.getPosition());
        summary.setJobLocation(entity.getJobLocation());
        summary.setRecruitmentType(entity.getRecruitmentType());
        summary.setRecruitmentTarget(entity.getRecruitmentTarget());
        summary.setSalary(entity.getSalary());
        summary.setEducation(entity.getEducation());
        summary.setTechTags(entity.getTechTags());
        summary.setDeadline(entity.getDeadline());
        summary.setInternalReferralCode(entity.getInternalReferralCode());
        summary.setRelatedLink(entity.getRelatedLink());
        return summary;
    }

    private String buildSuccessMessage(List<JobSummary> jobs, long total, int pageSize, UserPreference preference) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("✅ 找到 %d 个匹配职位 (候选共 %d 个)\n\n", jobs.size(), Math.max(total, jobs.size())));

        if (preference != null && hasFilterConditions(preference)) {
            sb.append("🔍 **筛选条件**:\n\n");
            if (preference.getLocations() != null && !preference.getLocations().isEmpty()) {
                sb.append(String.format("  • 地点: %s\n\n", String.join(", ", preference.getLocations())));
            }
            if (preference.getCompanyTypes() != null && !preference.getCompanyTypes().isEmpty()) {
                sb.append(String.format("  • 公司类型: %s\n\n", String.join(", ", preference.getCompanyTypes())));
            }
            if (preference.getEducation() != null && !preference.getEducation().isBlank()) {
                sb.append(String.format("  • 学历: %s\n\n", preference.getEducation()));
            }
            if (preference.getMinSalary() != null) {
                sb.append(String.format("  • 最低月薪: %dk\n\n", preference.getMinSalary()));
            }
            if (preference.getPositions() != null && !preference.getPositions().isEmpty()) {
                sb.append(String.format("  • 岗位关键词: %s\n\n", String.join(", ", preference.getPositions())));
            }
            if (preference.getTechSkills() != null && !preference.getTechSkills().isEmpty()) {
                sb.append(String.format("  • 技能标签: %s\n\n", String.join(", ", preference.getTechSkills())));
            }
        }

        sb.append("---\n\n");
        sb.append("📋 **职位列表**:\n\n");

        for (int i = 0; i < jobs.size(); i++) {
            JobSummary job = jobs.get(i);
            sb.append(String.format("%d. **[岗位ID:%s] %s** - %s\n\n",
                    i + 1, job.getId(), job.getCompanyName(), job.getPosition()));
            sb.append(String.format("   📍 地点: %s\n\n",
                    StringUtils.defaultIfBlank(job.getJobLocation(), "-")));
            sb.append(String.format("   🏢 类型: %s | %s\n\n",
                    StringUtils.defaultIfBlank(job.getCompanyType(), "-"),
                    StringUtils.defaultIfBlank(job.getCompanyIndustry(), "-")));
            if (StringUtils.isNotBlank(job.getSalary())) {
                sb.append(String.format("   💰 薪资: %s\n\n", job.getSalary()));
            }
            if (StringUtils.isNotBlank(job.getEducation())) {
                sb.append(String.format("   🎓 学历: %s\n\n", job.getEducation()));
            }
            if (StringUtils.isNotBlank(job.getTechTags())) {
                sb.append(String.format("   🛠️ 技术栈: %s\n\n", job.getTechTags()));
            }
            sb.append(String.format("   🎯 对象: %s\n\n",
                    StringUtils.defaultIfBlank(job.getRecruitmentTarget(), "-")));
            if (StringUtils.isNotBlank(job.getInternalReferralCode())) {
                sb.append(String.format("   🎁 内推码: %s\n\n", job.getInternalReferralCode()));
            }
            if (StringUtils.isNotBlank(job.getDeadline())) {
                sb.append(String.format("   ⏰ 截止: %s\n\n", job.getDeadline()));
            }
            if (StringUtils.isNotBlank(job.getRelatedLink())) {
                sb.append(String.format("   🔗 链接: %s\n\n", job.getRelatedLink()));
            }
            sb.append("\n");
        }

        sb.append("---\n\n");
        if (total > pageSize) {
            sb.append(String.format("💡 提示:\n• 还有 %d 个候选职位未展示，可增加 pageSize 或细化技能筛选\n\n", total - pageSize));
        }
        sb.append("• 输入 `/match <岗位ID>` 可评估个人画像与该岗位的匹配得分及差距诊断\n\n");
        sb.append("• 会员输入 `/interview <岗位ID>` 可针对该岗位启动四阶段深度模拟面试\n\n");
        return sb.toString();
    }

    private boolean hasFilterConditions(UserPreference preference) {
        if (preference == null) {
            return false;
        }
        return (preference.getCompanyTypes() != null && !preference.getCompanyTypes().isEmpty())
                || (preference.getIndustries() != null && !preference.getIndustries().isEmpty())
                || (preference.getLocations() != null && !preference.getLocations().isEmpty())
                || StringUtils.isNotBlank(preference.getRecruitmentTarget())
                || (preference.getRecruitmentTypes() != null && !preference.getRecruitmentTypes().isEmpty())
                || (preference.getPositions() != null && !preference.getPositions().isEmpty())
                || (preference.getTechSkills() != null && !preference.getTechSkills().isEmpty())
                || StringUtils.isNotBlank(preference.getQuery())
                || StringUtils.isNotBlank(preference.getEducation())
                || StringUtils.isNotBlank(preference.getExperience())
                || preference.getMinSalary() != null
                || preference.getMaxSalary() != null;
    }
}
