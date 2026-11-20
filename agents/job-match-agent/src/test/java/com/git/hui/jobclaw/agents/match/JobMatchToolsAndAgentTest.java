package com.git.hui.jobclaw.agents.match;

import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.context.UserBo;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.apis.service.IJobApplicationService;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.FileSystemResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * JobMatchTools 与 JobMatchAgent 单元测试。
 */
class JobMatchToolsAndAgentTest {

    @AfterEach
    void tearDown() {
        GuardrailContext.clear();
    }

    @Test
    void shouldDetectHardThresholdMismatchAndSkillOverlapAndEvidenceGaps() {
        JobMatchTools tools = new JobMatchTools(
                providerOf(null),
                providerOf(null),
                providerOf(null),
                providerOf(null),
                new FileSystemResource(".")
        );

        OcJobInfo masterJob = stubJob(
                1001L,
                "字节跳动",
                "Java后端研发工程师",
                "北京",
                "硕士",
                "校招",
                "Java,Spring Boot,Redis,Kafka,Elasticsearch",
                "负责高并发交易服务与检索模块研发，要求硕士及以上学历，熟悉分布式缓存与消息队列。",
                "https://jobs.bytedance.com/1001"
        );

        // 本科应届画像 + 仅罗列技能关键词（无项目与量化数据）
        String keywordOnlyBachelorProfile = """
                学历：计算机科学与技术 本科 2026届应届
                熟悉技术：Java、Spring Boot、Redis
                """;

        MatchDiagnosisReport mismatchReport = tools.analyzeSkillOverlap(keywordOnlyBachelorProfile, masterJob);
        assertFalse(mismatchReport.hardThreshold().passed(), "本科候选人匹配硕士要求岗位应识别硬门槛风险");
        assertTrue(mismatchReport.matchedSkills().contains("Java"));
        assertTrue(mismatchReport.matchedSkills().contains("Spring Boot"));
        assertTrue(mismatchReport.matchedSkills().contains("Redis"));
        assertTrue(mismatchReport.missingSkills().contains("Kafka"));
        assertTrue(mismatchReport.missingSkills().contains("Elasticsearch"));
        assertFalse(mismatchReport.evidenceGaps().isEmpty(), "无项目量化指标应识别证据缺口");

        // 硕士候选人 + 完整项目量化成果画像
        String strongMasterProfile = """
                学历：软件工程 硕士 2026届应届
                专业技能：Java、Spring Boot、Redis、Kafka、Elasticsearch、分布式架构、高并发调优
                项目经历：主导订单检索与缓存改造项目，基于 Redis 与 Kafka 重构异步削峰流程，接口平均耗时从 180ms 降低至 35ms，检索准确率提升 22%，支撑 8000 QPS。
                """;
        MatchDiagnosisReport strongReport = tools.analyzeSkillOverlap(strongMasterProfile, masterJob);
        assertTrue(strongReport.hardThreshold().passed());
        assertTrue(strongReport.missingSkills().isEmpty());
        assertTrue(strongReport.overallScore() > mismatchReport.overallScore() + 25,
                "高匹配且有量化证据的候选人得分应显著高于硬门槛不符且缺证据画像");
    }

    @Test
    void shouldRecordGuardrailContextAndSaveToUserKanban(@TempDir Path tempDir) throws Exception {
        Path userDir = tempDir.resolve("users").resolve("10086");
        Files.createDirectories(userDir);
        Files.writeString(userDir.resolve("user.md"), """
                2026届硕士，熟练掌握 Java、Spring Boot、MySQL、Redis。
                项目经历：实现高并发秒杀库存扣减，QPS 提升 3 倍，延迟降低 45%。
                """, StandardCharsets.UTF_8);

        OcJobInfo job = stubJob(
                2048L,
                "美团",
                "到店研发工程师",
                "上海",
                "本科",
                "2026届校招",
                "Java,Spring Boot,MySQL,Redis,RocketMQ",
                "负责到店核心履约后台建设",
                "https://zhaopin.meituan.com/job/2048"
        );

        IJobSearchService searchService = mock(IJobSearchService.class);
        when(searchService.getJobById(2048L)).thenReturn(java.util.Optional.of(job));

        List<IJobApplicationService.ApplicationItem> savedItems = new ArrayList<>();
        IJobApplicationService applicationService = new IJobApplicationService() {
            @Override
            public ApplicationItem upsertApplication(Long userId, Long ocId, String stage, Integer matchScore,
                                                     String gapSummary, LocalDateTime nextActionTime, String notes) {
                ApplicationItem item = new ApplicationItem(
                        99L, userId, ocId, job.getCompanyName(), job.getPosition(),
                        stage, matchScore, gapSummary, nextActionTime, notes
                );
                savedItems.add(item);
                return item;
            }

            @Override
            public List<ApplicationItem> listUserApplications(Long userId, String stage) {
                return savedItems;
            }
        };

        IUserService userService = mock(IUserService.class);
        when(userService.getUser("10086")).thenReturn(new UserBo(10086L, "候选人小王", "", UserRoleEnum.NORMAL));

        JobMatchTools tools = new JobMatchTools(
                providerOf(searchService),
                providerOf(applicationService),
                providerOf(userService),
                providerOf(null),
                new FileSystemResource(tempDir.toFile())
        );

        Map<String, Object> ctxMap = new HashMap<>();
        ctxMap.put("jobClawUserId", "10086");
        GuardrailContext.initContextMap(ctxMap);
        ToolContext toolContext = new ToolContext(ctxMap);

        String markdown = tools.diagnoseJobMatch(2048L, "补充说明：了解 RocketMQ 事务消息基础", toolContext);
        assertTrue(markdown.contains("美团"));
        assertTrue(markdown.contains("2048"));
        assertTrue(GuardrailContext.getAllowedOcIds(ctxMap).contains(2048L));
        assertTrue(GuardrailContext.getAllowedUrls(ctxMap).contains("https://zhaopin.meituan.com/job/2048"));

        String saveRes = tools.saveToUserKanban(2048L, 86, "补充 RocketMQ 顺序消费压测指标", "秋招第一志愿", toolContext);
        assertTrue(saveRes.contains("已存入个人投递看板"));
        assertEquals(1, savedItems.size());
        assertEquals(10086L, savedItems.getFirst().userId());
        assertEquals(2048L, savedItems.getFirst().ocId());
        assertEquals(86, savedItems.getFirst().matchScore());
        assertNull(savedItems.getFirst().stage(), "诊断写回不指定投递阶段");
        assertNull(savedItems.getFirst().nextActionTime(), "诊断写回不隐式预约提醒");

        tools.saveToUserKanban(2048L, 90, "更新差距摘要", null, toolContext);
        assertNull(savedItems.getLast().notes(), "未提供备注时必须保留已有内容");
    }

    @Test
    void shouldVerifyJobMatchAgentMetadataAndCommandBinding() {
        JobMatchTools tools = new JobMatchTools(
                providerOf(null), providerOf(null), providerOf(null), providerOf(null),
                new FileSystemResource(".")
        );
        JobMatchAgent agent = new JobMatchAgent(
                null, null, null, null, new FileSystemResource("."), List.of(), tools
        );
        assertEquals(PresetAgentIntro.JOB_MATCH, agent.getAgentIntro());
        assertEquals(AgentPermission.TOTAL, agent.permission());
        assertNotNull(agent.getSystemPrompt());
        assertTrue(agent.getTools().length >= 3);

        SessionAgentBinder binder = mock(SessionAgentBinder.class);
        JobMatchCommandHandler commandHandler = new JobMatchCommandHandler(binder);
        UserConversationInfo conv = new UserConversationInfo("10086", "ws", "u1", false);
        ChannelReceiveMessage msg = new ChannelReceiveMessage();
        msg.setMessage("/match 2048");

        AtomicReference<String> replyRef = new AtomicReference<>();
        boolean intercepted = commandHandler.handle(msg, conv, "/match 2048", s -> {
            replyRef.set(s);
            return true;
        });
        assertFalse(intercepted, "带岗位ID参数的 /match 命令应绑定会话后继续交由 JobMatchAgent 执行");
        verify(binder).bind("10086", conv.conversationId(), PresetAgentIntro.JOB_MATCH.getAgentId());
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerOf(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }

    private static OcJobInfo stubJob(Long id,
                                     String company,
                                     String position,
                                     String city,
                                     String education,
                                     String exp,
                                     String techTags,
                                     String announcement,
                                     String link) {
        return new OcJobInfo() {
            @Override
            public Long getId() {
                return id;
            }

            @Override
            public Long getDraftId() {
                return id;
            }

            @Override
            public String getCompanyName() {
                return company;
            }

            @Override
            public String getCompanyType() {
                return "民营";
            }

            @Override
            public String getCompanyIndustry() {
                return "互联网";
            }

            @Override
            public String getJobLocation() {
                return city;
            }

            @Override
            public String getRecruitmentType() {
                return exp;
            }

            @Override
            public String getRecruitmentTarget() {
                return "2026届";
            }

            @Override
            public String getPosition() {
                return position;
            }

            @Override
            public String getDeliveryProgress() {
                return "投递中";
            }

            @Override
            public java.util.Date getLastUpdatedTime() {
                return new java.util.Date();
            }

            @Override
            public String getDeadline() {
                return "2026-12-31";
            }

            @Override
            public String getRelatedLink() {
                return link;
            }

            @Override
            public String getJobAnnouncement() {
                return announcement;
            }

            @Override
            public String getInternalReferralCode() {
                return "NT2026";
            }

            @Override
            public String getRemarks() {
                return "";
            }

            @Override
            public Integer getState() {
                return 1;
            }

            @Override
            public java.util.Date getCreateTime() {
                return new java.util.Date();
            }

            @Override
            public java.util.Date getUpdateTime() {
                return new java.util.Date();
            }

            @Override
            public String getEducation() {
                return education;
            }

            @Override
            public String getExperience() {
                return exp;
            }

            @Override
            public String getTechTags() {
                return techTags;
            }
        };
    }
}
