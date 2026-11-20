package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ToolContext;

import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HybridJobSearchEngineTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        GuardrailContext.clear();
    }

    private static OcJobInfo buildJob(Long id,
                                      String company,
                                      String companyType,
                                      String city,
                                      String position,
                                      String techTags,
                                      String salary,
                                      Integer salaryMin,
                                      Integer salaryMax,
                                      String education,
                                      String announcement,
                                      String link,
                                      Date updatedAt) {
        return new HybridJobSearchEngine.IndexedOcJobInfo(
                id, id, company, companyType, "IT/互联网", city,
                "秋招", "2026届毕业生", position, "进行中",
                updatedAt, "2026-12-31", link, announcement,
                "NEITUI" + id, "", 1, updatedAt, updatedAt,
                salary, salaryMin, salaryMax, education, "应届", techTags
        );
    }

    @Test
    void cjkBigramAnalyzerSplitsChineseBigramsAndCamelCaseAscii() {
        try (CjkBigramAnalyzer analyzer = new CjkBigramAnalyzer()) {
            List<String> tokens = analyzer.tokenize("position", "Java后端开发SpringBoot");
            assertThat(tokens).contains("java", "后端", "端开", "开发", "springboot", "spring", "boot");
        }
    }

    @Test
    void cjkBigramAnalyzerPreservesSymbolicTechStacksAndSearchesDotNet() throws Exception {
        try (CjkBigramAnalyzer analyzer = new CjkBigramAnalyzer()) {
            List<String> tokens = analyzer.tokenize("techTags", "熟悉 C++、C#、.NET、ASP.NET 后端研发");
            assertThat(tokens).contains("c++", "c#", ".net", "asp", "后端", "研发");
        }

        Date now = Date.from(Instant.now());
        OcJobInfo dotNetJob = buildJob(501L, "微云智造", "私企", "上海", ".NET 后端研发工程师",
                "C#,.NET,ASP.NET,C++", "25k-38k", 25, 38, "本科",
                "负责工业物联网平台 .NET 与 C++ 高性能服务端研发", "https://jobs.weiyun.example/501", now);
        OcJobInfo javaJob = buildJob(502L, "微云网络", "私企", "上海", "Java后端工程师",
                "Java,Netty,Spring Boot", "25k-38k", 25, 38, "本科",
                "负责网络通信框架研发", "https://jobs.weiyun.example/502", now);

        try (HybridJobSearchEngine engine = new HybridJobSearchEngine(tempDir.resolve("idx-dotnet"))) {
            engine.indexJobs(List.of(dotNetJob, javaJob));
            HybridJobSearchEngine.SearchResult res = engine.search(
                    JobSearchQuery.builder().techSkills(List.of(".NET", "C#")).locations(List.of("上海")).topN(5).build());
            assertThat(res.jobs()).extracting(OcJobInfo::getId).containsExactly(501L);
        }
    }

    @Test
    void enforcesHardStructuredFiltersIncludingIntPointSalaryRange() throws Exception {
        Date now = Date.from(Instant.now());
        OcJobInfo beijingHighPay = buildJob(101L, "中科星云", "国企", "北京市", "Java后端研发工程师",
                "Java,Spring Boot,MySQL,Redis", "28k-40k*15", 28, 40, "硕士",
                "负责核心交易微服务研发", "https://hr.zhongke.example/101", now);
        OcJobInfo beijingLowPay = buildJob(102L, "中科基础", "国企", "北京", "Java研发工程师",
                "Java,Spring Boot", "12k-16k", 12, 16, "硕士",
                "负责内部管理系统维护", "https://hr.zhongke.example/102", now);
        OcJobInfo shanghaiPrivate = buildJob(103L, "云原生科技", "私企", "上海市", "Java后端研发工程师",
                "Java,Spring Boot,Redis", "30k-45k", 30, 45, "本科",
                "负责高并发网关开发", "https://jobs.cloud.example/103", now);

        try (HybridJobSearchEngine engine = new HybridJobSearchEngine(tempDir.resolve("idx-filter"))) {
            engine.indexJobs(List.of(beijingHighPay, beijingLowPay, shanghaiPrivate));

            JobSearchQuery query = JobSearchQuery.builder()
                    .positions(List.of("Java后端"))
                    .locations(List.of("北京"))
                    .companyTypes(List.of("国企"))
                    .education("硕士")
                    .minSalary(25)
                    .topN(10)
                    .build();

            HybridJobSearchEngine.SearchResult res = engine.search(query);
            assertThat(res.jobs()).extracting(OcJobInfo::getId).containsExactly(101L);
        }
    }

    @Test
    void fusesBm25AndHnswVectorHitsViaRrfAndFallsBackCleanlyWithoutEmbedding() throws Exception {
        Date now = Date.from(Instant.now());
        // Job 201: lexical hit for "Agent" + "RAG"
        OcJobInfo lexicalJob = buildJob(201L, "智谱领航", "私企", "北京", "AI Agent与RAG研发工程师",
                "Java,Spring AI,RAG", "30k-50k", 30, 50, "本科",
                "构建生产级多智能体与混合检索底座", "https://jobs.ai.example/201", now);
        // Job 202: purely semantic wording (no "Agent" or "RAG" literal tokens), matched via vector HNSW
        OcJobInfo semanticJob = buildJob(202L, "深言未来", "私企", "北京", "大模型自主规划与知识增强平台工程师",
                "Java,LangGraph,向量数据库", "32k-52k", 32, 52, "本科",
                "负责复杂任务编排与企业语义知识召回架构", "https://jobs.deep.example/202", now);
        // Job 203: unrelated frontend role
        OcJobInfo unrelatedJob = buildJob(203L, "视觉像素", "私企", "北京", "资深UI平面设计师",
                "Figma,Photoshop", "18k-25k", 18, 25, "本科",
                "负责品牌海报与插画视觉设计", "https://jobs.design.example/203", now);

        HybridJobSearchEngine.EmbeddingFunction fakeEmbedding = (userId, text) -> {
            if (text.contains("Agent") || text.contains("自主规划") || text.contains("多智能体")) {
                return new float[]{0.95f, 0.25f, 0.05f, 0.0f};
            }
            return new float[]{0.05f, 0.05f, 0.95f, 0.2f};
        };

        try (HybridJobSearchEngine hybridEngine = new HybridJobSearchEngine(
                tempDir.resolve("idx-hybrid"), fakeEmbedding, new LocalMultiDimJobReranker())) {
            hybridEngine.indexJobs(List.of(lexicalJob, semanticJob, unrelatedJob));

            JobSearchQuery q = JobSearchQuery.builder()
                    .queryText("Agent RAG")
                    .locations(List.of("北京"))
                    .topN(5)
                    .build();

            HybridJobSearchEngine.SearchResult hybridResult = hybridEngine.search(q);
            assertThat(hybridResult.vectorUsed()).isTrue();
            assertThat(hybridResult.jobs()).extracting(OcJobInfo::getId)
                    .contains(201L, 202L);
            assertThat(hybridResult.hits().get(0).job().getId()).isEqualTo(201L);
        }

        // Verify zero-error fallback when EmbeddingFunction throws or returns null
        HybridJobSearchEngine.EmbeddingFunction brokenEmbedding = (u, t) -> {
            throw new RuntimeException("Embedding API key not configured");
        };
        try (HybridJobSearchEngine fallbackEngine = new HybridJobSearchEngine(
                tempDir.resolve("idx-fallback"), brokenEmbedding, new LocalMultiDimJobReranker())) {
            fallbackEngine.indexJobs(List.of(lexicalJob, semanticJob, unrelatedJob));
            HybridJobSearchEngine.SearchResult fallbackResult = fallbackEngine.search(
                    JobSearchQuery.builder().queryText("Agent RAG").topN(5).build());
            assertThat(fallbackResult.vectorUsed()).isFalse();
            assertThat(fallbackResult.jobs()).extracting(OcJobInfo::getId).containsExactly(201L);
        }
    }

    @Test
    void localMultiDimRerankerRanksExactSkillTitleSalaryAndFreshnessAboveFuzzyMention() throws Exception {
        Date recent = Date.from(Instant.now().minus(2, ChronoUnit.DAYS));
        Date stale = Date.from(Instant.now().minus(150, ChronoUnit.DAYS));

        // Job 301: fuzzy mention in announcement only, missing salary ("面议"), stale date
        OcJobInfo fuzzyJob = buildJob(301L, "传统外包甲", "私企", "杭州", "项目文档助理",
                "Word,Excel", "面议", null, null, "本科",
                "日常协助Java与Spring Boot微服务团队整理周报，与Redis运维沟通排期，对接Java开发",
                "", stale);

        // Job 302: exact position & techTags match, explicit salary, valid apply link, fresh update
        OcJobInfo exactJob = buildJob(302L, "数智核心云", "私企", "杭州", "Java微服务研发工程师",
                "Java,Spring Boot,Redis,MySQL", "25k-38k*15", 25, 38, "本科",
                "负责核心服务开发与性能优化",
                "https://career.corecloud.example/302", recent);

        try (HybridJobSearchEngine engine = new HybridJobSearchEngine(tempDir.resolve("idx-rerank"))) {
            engine.indexJobs(List.of(fuzzyJob, exactJob));

            JobSearchQuery query = JobSearchQuery.builder()
                    .positions(List.of("Java"))
                    .techSkills(List.of("Java", "Spring Boot", "Redis"))
                    .locations(List.of("杭州"))
                    .topN(5)
                    .build();

            HybridJobSearchEngine.SearchResult res = engine.search(query);
            assertThat(res.hits()).hasSize(2);
            assertThat(res.hits().get(0).job().getId()).isEqualTo(302L);
            assertThat(res.hits().get(0).finalScore()).isGreaterThan(res.hits().get(1).finalScore());
        }
    }

    @Test
    void jobLibraryToolRecordsGuardrailWhitelistAndSuggestsRelaxationOnZeroHit() throws Exception {
        Date now = Date.from(Instant.now());
        OcJobInfo shanghaiJob = buildJob(401L, "长三角智联", "私企", "上海", "Java后端工程师",
                "Java,Spring Boot,LangGraph4J", "26k-38k", 26, 38, "本科",
                "负责多智能体工作台后端研发", "https://jobs.csj.example/apply/401", now);

        IJobSearchService stubService = new IJobSearchService() {
            @Override
            public com.git.hui.jobclaw.core.apis.PageListVo<OcJobInfo> recommend(
                    com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq req) {
                return com.git.hui.jobclaw.core.apis.PageListVo.of(List.of(shanghaiJob), 1L, 1, 10);
            }

            @Override
            public List<OcJobInfo> listAllPublishedForIndex(int page, int size) {
                return page == 1 ? List.of(shanghaiJob) : List.of();
            }
        };

        try (HybridJobSearchEngine engine = new HybridJobSearchEngine(tempDir.resolve("idx-tool"))) {
            JobIndexSynchronizer sync = new JobIndexSynchronizer(engine, stubService);
            JobLibraryTool tool = new JobLibraryTool(engine, sync, stubService, null);

            Map<String, Object> ctxMap = new HashMap<>();
            ctxMap.put("jobClawUserId", "user-1001");
            GuardrailContext.initContextMap(ctxMap);
            ToolContext toolContext = new ToolContext(ctxMap);

            // 1. Strict query in Hangzhou (0 hit) -> probes adjacent Shanghai and emits [REWRITE_SUGGESTION]
            JobLibraryTool.UserPreference strictPref = new JobLibraryTool.UserPreference();
            strictPref.setLocations(List.of("杭州"));
            strictPref.setPositions(List.of("Java后端"));
            String zeroHitMsg = tool.searchJobsByPreference(strictPref, toolContext);
            assertThat(zeroHitMsg).contains("[REWRITE_SUGGESTION]").contains("上海");

            // 2. Rewritten query including Shanghai -> hits 401L and populates GuardrailContext whitelist
            JobLibraryTool.UserPreference relaxedPref = new JobLibraryTool.UserPreference();
            relaxedPref.setLocations(List.of("杭州", "上海"));
            relaxedPref.setPositions(List.of("Java后端"));
            String hitMsg = tool.searchJobsByPreference(relaxedPref, toolContext);

            assertThat(hitMsg).contains("[岗位ID:401]").contains("https://jobs.csj.example/apply/401");
            assertThat(GuardrailContext.getAllowedOcIds(ctxMap)).contains(401L);
            assertThat(GuardrailContext.getAllowedUrls(ctxMap)).contains("https://jobs.csj.example/apply/401");

            // 3. Verify incremental hook indexes newly published job immediately
            OcJobInfo newHangzhouJob = buildJob(402L, "西湖大模型实验室", "私企", "杭州", "Java后端工程师",
                    "Java,Spring AI", "30k-42k", 30, 42, "本科",
                    "新发布杭州岗位", "https://jobs.westlake.example/402", now);
            sync.onJobPublished(newHangzhouJob);

            String newHitMsg = tool.searchJobsByPreference(strictPref, toolContext);
            assertThat(newHitMsg).contains("[岗位ID:402]");
            assertThat(GuardrailContext.getAllowedOcIds(ctxMap)).contains(402L);
        }
    }
}
