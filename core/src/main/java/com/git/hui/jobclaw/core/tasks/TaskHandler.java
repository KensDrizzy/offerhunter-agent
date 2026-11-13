package com.git.hui.jobclaw.core.tasks;

import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import com.git.hui.jobclaw.core.bus.ChannelEventPublisher;
import com.git.hui.jobclaw.core.channel.ChannelRegistry;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.preference.AiUserPreferenceProperties;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.context.JobRunrDashboardLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 定时与异步任务执行处理器：
 * 1. 接入 {@link IJobSearchService} 检索真实职位库数据并登记 {@link GuardrailContext} 白名单，消除无数据凭空编造岗位幻觉；
 * 2. 支持主推送通道异常或离线时自动顺延切换到用户已连接的备用通道（如 WebSocket / 其他 IM）。
 */
@Component
public class TaskHandler {

    private static final Logger LOGGER = new JobRunrDashboardLogger(LoggerFactory.getLogger(TaskHandler.class));

    private final LlmCaller llmCaller;
    private final TaskRepository taskRepository;
    private final AiUserPreferenceProperties aiUserPreferenceProperties;
    private final ChannelEventPublisher channelEventPublisher;
    private final IJobSearchService jobSearchService;
    private final ChannelRegistry channelRegistry;

    public TaskHandler(LlmCaller simpleLlmCaller,
                       TaskRepository taskRepository,
                       AiUserPreferenceProperties aiModelProperties,
                       ChannelEventPublisher channelEventPublisher) {
        this(simpleLlmCaller, taskRepository, aiModelProperties, channelEventPublisher, (IJobSearchService) null, null);
    }

    @Autowired
    public TaskHandler(LlmCaller simpleLlmCaller,
                       TaskRepository taskRepository,
                       AiUserPreferenceProperties aiModelProperties,
                       ChannelEventPublisher channelEventPublisher,
                       ObjectProvider<IJobSearchService> jobSearchServiceProvider,
                       ObjectProvider<ChannelRegistry> channelRegistryProvider) {
        this(simpleLlmCaller,
                taskRepository,
                aiModelProperties,
                channelEventPublisher,
                jobSearchServiceProvider != null ? jobSearchServiceProvider.getIfAvailable() : null,
                channelRegistryProvider != null ? channelRegistryProvider.getIfAvailable() : null);
    }

    public TaskHandler(LlmCaller simpleLlmCaller,
                       TaskRepository taskRepository,
                       AiUserPreferenceProperties aiModelProperties,
                       ChannelEventPublisher channelEventPublisher,
                       IJobSearchService jobSearchService,
                       ChannelRegistry channelRegistry) {
        this.llmCaller = simpleLlmCaller;
        this.taskRepository = taskRepository;
        this.aiUserPreferenceProperties = aiModelProperties;
        this.channelEventPublisher = channelEventPublisher;
        this.jobSearchService = jobSearchService;
        this.channelRegistry = channelRegistry;
    }

    @Job(name = "%0", retries = 3)
    public void executeTask(String taskId) {
        Task task = taskRepository.getTaskById(taskId);

        if (!Task.Status.todo.equals(task.getStatus())) {
            throw new IllegalStateException(
                    "Cannot handle task '" + task.getName() + "' with status " + task.getStatus() + ". Only tasks that have status todo can be run");
        }

        Task inProgress = taskRepository.save(task.withStatus(Task.Status.in_progress));
        GuardrailContext.clear();
        GuardrailContext.currentOrInit();
        try {
            LOGGER.info("Starting task: {}", task);
            String agentInput = formatTaskForAgent(inProgress);
            UserConversationInfo taskConv = new UserConversationInfo(task.getJobClawUserId(), "task", task.getId(), false)
                    .setAgent("task");
            var result = llmCaller.call(taskConv, new Prompt(agentInput), TaskResult.class);
            taskRepository.save(inProgress.withFeedback(result.feedback()).withStatus(result.newStatus()));
            notifyUser(task, result);
            LOGGER.info("Finished task: {} with status {}", task.getName(), result.newStatus());
        } catch (Exception e) {
            taskRepository.save(inProgress.withStatus(Task.Status.todo));
            throw e;
        } finally {
            GuardrailContext.clear();
        }
    }

    // AI-GENERATED AIDEV-NOTE: 逐通道隔离异常并拼接已建立心跳的备用通道，主通道失败自动回退
    void notifyUser(Task task, TaskResult result) {
        String userId = task.getJobClawUserId();
        Set<String> candidateChannels = new LinkedHashSet<>();

        if (aiUserPreferenceProperties != null) {
            var pre = aiUserPreferenceProperties.getUserPreference(userId);
            if (pre != null && pre.getChannels() != null) {
                for (String ch : pre.getChannels()) {
                    if (ch != null && !ch.isBlank()) {
                        candidateChannels.add(ch.trim());
                    }
                }
            }
        }
        if (channelRegistry != null) {
            candidateChannels.addAll(channelRegistry.getAvailableChannelsForUser(userId));
        }

        if (candidateChannels.isEmpty()) {
            LOGGER.warn("Failed to notify user about task '{}': no candidate channels configured or online for user '{}'",
                    task.getName(), userId);
            return;
        }

        for (String channel : candidateChannels) {
            try {
                boolean delivered = channelEventPublisher.publishProactiveMessage(
                        "TRSP_" + task.getId(),
                        userId,
                        channel,
                        result.feedback()
                );
                if (delivered) {
                    LOGGER.info("Notified user '{}' about task '{}' via channel '{}'", userId, task.getName(), channel);
                    return;
                }
                LOGGER.warn("Primary channel '{}' returned false for task '{}', trying next backup channel", channel, task.getName());
            } catch (Exception e) {
                LOGGER.warn("Channel '{}' failed to notify user '{}' about task '{}' ({}), trying backup channel",
                        channel, userId, task.getName(), e.getMessage());
            }
        }
        LOGGER.warn("Failed to notify user '{}' about task '{}' across all candidate channels: {}",
                userId, task.getName(), candidateChannels);
    }

    // AI-GENERATED AIDEV-NOTE: 订阅推送任务前先查询真实职位库注入上下文，阻断模型凭空编造岗位与死链
    public String formatTaskForAgent(Task task) {
        String jobDataSection = buildGroundedJobSection(task);
        return String.format("""
                你是一个求职派智能任务助手，需要执行以下任务并返回结果。

                ## 任务信息
                - 任务名称: %s
                - 任务描述: %s
                %s
                ## 执行要求
                1. **语言要求**: 必须使用中文回复用户，语气专业自然
                2. **真实性准则**:
                   - 若任务涉及岗位推荐、订阅或上新推送，只能引用上方【职位库真实检索结果】中的公司、岗位与链接，严禁编造任何未列出的公司、岗位或外部 URL
                   - 若【职位库真实检索结果】显示暂无匹配岗位，请诚实告知用户当前暂无新增匹配岗位，后续有新岗位将继续跟进
                   - 若是纯日程或面试提醒类任务，直接明确告知提醒事项与时间
                3. **状态选择**:
                   - 任务完成 → 返回 'completed'
                   - 需要用户补充确认 → 返回 'awaiting_human_input'

                ## 返回格式
                请严格以 JSON 格式返回两个字段：
                - newStatus: 任务状态（'completed' 或 'awaiting_human_input'）
                - feedback: 给用户的反馈消息
                """, task.getName(), task.getDescription(), jobDataSection);
    }

    private String buildGroundedJobSection(Task task) {
        if (jobSearchService == null || !isJobRelatedTask(task)) {
            return "";
        }
        try {
            UserInterestRecommendReq req = new UserInterestRecommendReq();
            req.setPage(1);
            req.setSize(5);
            String queryText = ((task.getName() != null ? task.getName() : "") + " "
                    + (task.getDescription() != null ? task.getDescription() : "")).trim();
            List<OcJobInfo> jobs = fetchMatchedJobs(req, queryText);
            if (jobs.isEmpty()) {
                return """

                        ## 【职位库真实检索结果】
                        当前职位库中暂无符合该订阅条件的新增岗位（共 0 条）。请如实告知用户暂无新增匹配岗位，切勿编造任何岗位名称或链接。
                        """;
            }
            StringBuilder sb = new StringBuilder("\n## 【职位库真实检索结果】\n");
            int idx = 1;
            for (OcJobInfo job : jobs) {
                GuardrailContext.recordAllowedJob(job.getId(), job.getRelatedLink());
                sb.append(idx++).append(". 公司: ").append(nullSafe(job.getCompanyName()))
                        .append(" | 岗位: ").append(nullSafe(job.getPosition()))
                        .append(" | 地点: ").append(nullSafe(job.getJobLocation()))
                        .append(" | 招聘类型: ").append(nullSafe(job.getRecruitmentType()))
                        .append(" | 投递链接: ").append(nullSafe(job.getRelatedLink()))
                        .append("\n");
            }
            return sb.toString();
        } catch (Exception e) {
            LOGGER.warn("Failed to query IJobSearchService for task '{}': {}", task.getName(), e.getMessage());
            return """

                    ## 【职位库真实检索结果】
                    职位库检索暂不可用（共 0 条可核验岗位），请勿编造具体岗位或外部投递链接。
                    """;
        }
    }

    private List<OcJobInfo> fetchMatchedJobs(UserInterestRecommendReq req, String queryText) {
        List<OcJobInfo> incremental = jobSearchService.findIncrementalJobs(null, req, 5);
        if (incremental != null && !incremental.isEmpty()) {
            return incremental;
        }
        PageListVo<OcJobInfo> page = jobSearchService.recommend(req);
        if (page != null && page.getList() != null && !page.getList().isEmpty()) {
            return new ArrayList<>(page.getList());
        }
        return List.of();
    }

    private static boolean isJobRelatedTask(Task task) {
        String text = ((task.getName() != null ? task.getName() : "") + " "
                + (task.getDescription() != null ? task.getDescription() : "")).toLowerCase();
        return text.contains("岗") || text.contains("职位") || text.contains("校招")
                || text.contains("社招") || text.contains("实习") || text.contains("秋招")
                || text.contains("春招") || text.contains("订阅") || text.contains("推荐")
                || text.contains("job") || text.contains("offer");
    }

    private static String nullSafe(String v) {
        return (v == null || v.isBlank()) ? "未注明" : v.trim();
    }

    public record TaskResult(Task.Status newStatus, String feedback) {
    }
}
