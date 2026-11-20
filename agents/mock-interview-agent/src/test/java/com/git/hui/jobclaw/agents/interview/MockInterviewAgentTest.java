package com.git.hui.jobclaw.agents.interview;

import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.memory.ContextWindowProperties;
import com.git.hui.jobclaw.core.agent.memory.episodic.EpisodicFact;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebook;
import com.git.hui.jobclaw.plugins.plannotebook.PlanNotebookTool;
import com.git.hui.jobclaw.plugins.plannotebook.model.Plan;
import com.git.hui.jobclaw.plugins.plannotebook.model.SubTaskState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MockInterviewAgent 四阶段状态推进、VIP 权限拦截与薄弱点情景记忆持久化测试。
 */
class MockInterviewAgentTest {

    @AfterEach
    void tearDown() {
        GuardrailContext.clear();
    }

    @Test
    void shouldKeepTargetJobWhenInterviewContextContainsLineBreaks(@TempDir Path tempDir) {
        // AIDEV-NOTE: AI-GENERATED 前端文本框允许多行，不能因此丢失目标岗位。
        MockInterviewStateService stateService = mock(MockInterviewStateService.class);
        MockInterviewAgent agent = new MockInterviewAgent(
                null, null, null, null, new FileSystemResource(tempDir.toFile()), List.of(),
                stateService, mock(MockInterviewTools.class), mock(PlanNotebookTool.class)
        );
        UserConversationInfo conv = new UserConversationInfo("vip_multiline", "ws", "u1", false);
        ChannelReceiveMessage message = new ChannelReceiveMessage();
        message.setJobClawUserId("vip_multiline");
        message.setMessage("/interview 3001 Java 并发\nSpring Boot 项目\r\n数据库优化");

        ChannelReceiveMessage prepared = agent.prepareInterviewMessageAndPlan(conv, message);

        verify(stateService).initializeInterviewPlan("vip_multiline", 3001L,
                "Java 并发\nSpring Boot 项目\r\n数据库优化", null);
        assertTrue(prepared.getMessage().contains("岗位编号 3001"));
    }

    @Test
    void shouldInitializeFourStagesAdvanceByDepthAndPersistWeaknessToEpisodicMemory(@TempDir Path tempDir) throws Exception {
        String userId = "vip_user_88";
        Path userDir = tempDir.resolve("users").resolve(userId);
        Files.createDirectories(userDir);
        Files.writeString(userDir.resolve("user.md"), """
                2026届计算机硕士，熟悉 Java、Spring Boot、MySQL、Redis、Kafka。
                核心项目：求职派分布式检索与缓存模块改造，QPS 达 5000。
                """, StandardCharsets.UTF_8);

        FileSystemResource workspace = new FileSystemResource(tempDir.toFile());
        PlanNotebook planNotebook = new PlanNotebook(workspace);
        PlanNotebookTool planNotebookTool = new PlanNotebookTool(planNotebook);

        ContextWindowProperties ctxProps = new ContextWindowProperties();
        ctxProps.setEpisodicEnabled(true);
        FileSystemEpisodicMemory episodicMemory = new FileSystemEpisodicMemory(
                workspace,
                ctxProps,
                new ClassPathResource("prompts/episodic-extract-prompt.md"),
                mock(LlmCaller.class)
        );

        OcJobInfo targetJob = stubJob(3001L, "阿里云", "云原生Java研发工程师", "Java,Redis,Kafka,分布式事务");
        IJobSearchService searchService = mock(IJobSearchService.class);
        when(searchService.getJobById(3001L)).thenReturn(java.util.Optional.of(targetJob));

        InterviewWeaknessMemoryRecorder recorder = new InterviewWeaknessMemoryRecorder(
                workspace, providerOf(episodicMemory)
        );
        MockInterviewStateService stateService = new MockInterviewStateService(
                planNotebook, providerOf(searchService), recorder, workspace
        );
        MockInterviewTools interviewTools = new MockInterviewTools(stateService, planNotebook);

        MockInterviewAgent agent = new MockInterviewAgent(
                null, null, null, null, workspace, List.of(),
                stateService, interviewTools, planNotebookTool
        );

        assertEquals(PresetAgentIntro.MOCK_INTERVIEW, agent.getAgentIntro());
        assertEquals(AgentPermission.VIP, agent.permission());
        assertNotNull(agent.getSystemPrompt());

        // 1. 通过 /interview 3001 启动模拟面试，验证 PlanNotebook 四阶段创建及阶段 0 激活
        UserConversationInfo conv = new UserConversationInfo(userId, "ws", "u88", false);
        ChannelReceiveMessage startMsg = new ChannelReceiveMessage();
        startMsg.setJobClawUserId(userId);
        startMsg.setMessage("/interview 3001");

        ChannelReceiveMessage prepared = agent.prepareInterviewMessageAndPlan(conv, startMsg);
        assertTrue(prepared.getMessage().contains("3001"));

        Plan initialPlan = planNotebook.getCurrent(userId).orElseThrow();
        assertEquals(4, initialPlan.subtasks().size());
        assertEquals(SubTaskState.IN_PROGRESS, initialPlan.subtasks().get(0).state());
        assertEquals(SubTaskState.TODO, initialPlan.subtasks().get(1).state());
        assertEquals(SubTaskState.TODO, initialPlan.subtasks().get(2).state());
        assertEquals(SubTaskState.TODO, initialPlan.subtasks().get(3).state());
        assertTrue(initialPlan.subtasks().get(0).description().contains("八股问答"));
        assertTrue(initialPlan.subtasks().get(1).description().contains("项目深挖"));
        assertTrue(initialPlan.subtasks().get(2).description().contains("场景设计"));
        assertTrue(initialPlan.subtasks().get(3).description().contains("综合复盘"));

        ToolContext toolCtx = new ToolContext(Map.of("jobClawUserId", userId));

        // 2. 候选人给出浅层敷衍回答 -> 停留在阶段 0 继续追问，不提前跳阶段
        String stayOut = interviewTools.evaluateAnswerAndAdvance("不太清楚", null, null, toolCtx);
        assertTrue(stayOut.contains("保持阶段 [0] IN_PROGRESS"));
        Plan afterShallow = planNotebook.getCurrent(userId).orElseThrow();
        assertEquals(SubTaskState.IN_PROGRESS, afterShallow.subtasks().get(0).state());
        assertEquals(SubTaskState.TODO, afterShallow.subtasks().get(1).state());

        // 3. 候选人给出深入原理回答 -> 阶段 0 DONE，阶段 1（项目深挖）IN_PROGRESS
        interviewTools.evaluateAnswerAndAdvance(
                "Redis 使用跳表加哈希表实现 ZSet，跳表平均查找时间复杂度 O(logN)，结合异步删除避免大 Key 阻塞主线程。",
                82,
                "掌握跳表与单线程阻塞治理机制",
                toolCtx
        );
        Plan atStage1 = planNotebook.getCurrent(userId).orElseThrow();
        assertEquals(SubTaskState.DONE, atStage1.subtasks().get(0).state());
        assertEquals(SubTaskState.IN_PROGRESS, atStage1.subtasks().get(1).state());

        // 4. 深入回答项目细节 -> 推进至阶段 2（场景设计）IN_PROGRESS
        interviewTools.evaluateAnswerAndAdvance(
                "在检索模块中对比了同步双写与基于 Kafka 本地消息表的最终一致性取舍，压测吞吐量达 5000 QPS，P99 耗时控制在 42ms。",
                85,
                "能讲清项目选型取舍与压测指标",
                toolCtx
        );
        Plan atStage2 = planNotebook.getCurrent(userId).orElseThrow();
        assertEquals(SubTaskState.DONE, atStage2.subtasks().get(1).state());
        assertEquals(SubTaskState.IN_PROGRESS, atStage2.subtasks().get(2).state());

        // 5. 回答场景设计 -> 推进至阶段 3（综合复盘）IN_PROGRESS
        interviewTools.evaluateAnswerAndAdvance(
                "针对热点岗位扣减与投递洪峰，采用本地缓存前置限流加分布式幂等令牌，数据库层通过乐观锁兜底防重。",
                76,
                "高可用限流思路清晰，跨机房容灾细节偏弱",
                toolCtx
        );
        Plan atStage3 = planNotebook.getCurrent(userId).orElseThrow();
        assertEquals(SubTaskState.DONE, atStage3.subtasks().get(2).state());
        assertEquals(SubTaskState.IN_PROGRESS, atStage3.subtasks().get(3).state());

        // 6. 收尾输出综合评分卡，并校验 FileSystemEpisodicMemory 读取到 category="weakness" 的薄弱点
        String scorecardMd = interviewTools.concludeInterviewWithScorecard(
                82, 85, 74, 80,
                "Redis底层结构扎实；项目量化指标明确",
                "Kafka分区重平衡脑裂防护细节不熟；异地多活数据冲突解决机制薄弱",
                "建议精读 Kafka Consumer 协调器源码并补齐跨机房容灾方案",
                toolCtx
        );

        assertTrue(scorecardMd.contains("模拟面试综合评分卡"));
        assertTrue(scorecardMd.contains("3001"));

        Plan completedPlan = planNotebook.getCurrent(userId).orElseThrow();
        assertTrue(completedPlan.subtasks().stream().allMatch(t -> t.state() == SubTaskState.DONE),
                "收尾后四阶段子任务应全部标记为 DONE");

        List<EpisodicFact> storedFacts = episodicMemory.getAll(userId);
        assertEquals(2, storedFacts.size());
        assertTrue(storedFacts.stream().allMatch(f -> "weakness".equals(f.category())));
        assertTrue(storedFacts.stream().anyMatch(f -> f.content().contains("Kafka分区重平衡")));

        String retrievedText = episodicMemory.retrieve(userId, new UserMessage("复习一下我的Kafka薄弱点"));
        assertNotNull(retrievedText);
        assertTrue(retrievedText.contains("[weakness]"));
    }

    @Test
    void shouldEnforceVipPermissionInInterviewCommandHandler() {
        SessionAgentBinder binder = mock(SessionAgentBinder.class);
        IUserService userService = mock(IUserService.class);
        when(userService.getRole("normal_u1")).thenReturn(UserRoleEnum.NORMAL);
        when(userService.getRole("vip_u2")).thenReturn(UserRoleEnum.VIP);

        MockInterviewCommandHandler handler = new MockInterviewCommandHandler(binder, providerOf(userService));

        UserConversationInfo normalConv = new UserConversationInfo("normal_u1", "ws", "u1", false);
        ChannelReceiveMessage msg = new ChannelReceiveMessage();
        AtomicReference<String> normalReply = new AtomicReference<>();
        boolean handledForNormal = handler.handle(msg, normalConv, "/interview 3001", s -> {
            normalReply.set(s);
            return true;
        });
        assertTrue(handledForNormal, "普通用户执行 /interview 应被拦截并返回 VIP 引导文案");
        assertNotNull(normalReply.get());
        assertTrue(normalReply.get().contains("VIP"));
        verify(binder, never()).bind("normal_u1", normalConv.conversationId(), PresetAgentIntro.MOCK_INTERVIEW.getAgentId());

        UserConversationInfo vipConv = new UserConversationInfo("vip_u2", "ws", "u2", false);
        boolean handledForVipWithArg = handler.handle(msg, vipConv, "/interview 3001", s -> true);
        assertFalse(handledForVipWithArg, "VIP 用户携带岗位ID调用 /interview 应绑定会话后继续交由 MockInterviewAgent 处理");
        verify(binder).bind("vip_u2", vipConv.conversationId(), PresetAgentIntro.MOCK_INTERVIEW.getAgentId());
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> providerOf(T instance) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(instance);
        return provider;
    }

    private static OcJobInfo stubJob(Long id, String company, String position, String techTags) {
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
                return "云计算";
            }

            @Override
            public String getJobLocation() {
                return "杭州";
            }

            @Override
            public String getRecruitmentType() {
                return "校招";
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
                return "招聘中";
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
                return "https://talent.aliyun.com/jobs/" + id;
            }

            @Override
            public String getJobAnnouncement() {
                return "负责云原生核心分布式调度与高并发存储服务研发";
            }

            @Override
            public String getInternalReferralCode() {
                return "ALI888";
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
            public String getTechTags() {
                return techTags;
            }
        };
    }
}
