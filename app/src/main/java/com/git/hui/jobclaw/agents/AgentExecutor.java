package com.git.hui.jobclaw.agents;

import com.git.hui.jobclaw.agents.checkpoint.JpaCheckpointSaver;
import com.git.hui.jobclaw.agents.hitl.DraftHitlReviewEntity;
import com.git.hui.jobclaw.agents.hitl.DraftHitlReviewRepository;
import com.git.hui.jobclaw.agents.impl.DraftPublishAgent;
import com.git.hui.jobclaw.agents.impl.DraftWasherAgent;
import com.git.hui.jobclaw.agents.impl.HitlReviewGateNode;
import com.git.hui.jobclaw.agents.impl.TaskClassifyAgent;
import com.git.hui.jobclaw.agents.impl.TaskGatherAgent;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.gather.dao.entity.GatherTaskEntity;
import com.git.hui.jobclaw.oc.service.GatherService;
import com.git.hui.jobclaw.web.model.req.DraftOcUpdateReq;
import com.git.hui.jobclaw.web.model.res.GatherVo;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.GraphRepresentation;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.StateSnapshot;
import org.bsc.langgraph4j.utils.EdgeMappings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * 求职派职位采集状态图执行器（集成持久化 Checkpointer 与 HITL 人工断点审批）
 *
 * @author YiHui
 * @date 2025/8/13
 */
@Slf4j
@Service
public class AgentExecutor {
    private static final String EDGE_AUTO_PUBLISH = "auto_publish";
    private static final String EDGE_HITL_REVIEW = "hitl_review";

    private final DraftPublishAgent draftPublishAgent;
    private final DraftWasherAgent draftWasherAgent;
    private final TaskClassifyAgent taskClassifyAgent;
    private final TaskGatherAgent taskGatherAgent;
    private final HitlReviewGateNode hitlReviewGateNode;
    private final BaseCheckpointSaver checkpointSaver;
    private final DraftHitlReviewRepository hitlReviewRepository;
    private final GatherService gatherService;
    private final ApplicationEventPublisher eventPublisher;

    @Getter
    private final CompiledGraph<OcAgentState> compiledGraph;

    public AgentExecutor(DraftPublishAgent draftPublishAgent,
                         DraftWasherAgent draftWasherAgent,
                         TaskClassifyAgent taskClassifyAgent,
                         TaskGatherAgent taskGatherAgent) throws GraphStateException {
        this(draftPublishAgent, draftWasherAgent, taskClassifyAgent, taskGatherAgent,
                new HitlReviewGateNode(), new MemorySaver(), null, null, null);
    }

    @Autowired
    public AgentExecutor(DraftPublishAgent draftPublishAgent,
                         DraftWasherAgent draftWasherAgent,
                         TaskClassifyAgent taskClassifyAgent,
                         TaskGatherAgent taskGatherAgent,
                         HitlReviewGateNode hitlReviewGateNode,
                         BaseCheckpointSaver checkpointSaver,
                         DraftHitlReviewRepository hitlReviewRepository,
                         GatherService gatherService,
                         ApplicationEventPublisher eventPublisher) throws GraphStateException {
        this.draftPublishAgent = draftPublishAgent;
        this.draftWasherAgent = draftWasherAgent;
        this.taskClassifyAgent = taskClassifyAgent;
        this.taskGatherAgent = taskGatherAgent;
        this.hitlReviewGateNode = hitlReviewGateNode == null ? new HitlReviewGateNode() : hitlReviewGateNode;
        this.checkpointSaver = checkpointSaver == null ? new MemorySaver() : checkpointSaver;
        this.hitlReviewRepository = hitlReviewRepository;
        this.gatherService = gatherService;
        this.eventPublisher = eventPublisher;

        CompileConfig compileConfig = CompileConfig.builder()
                .checkpointSaver(this.checkpointSaver)
                .interruptBefore(HitlReviewGateNode.AGENT_NAME)
                .build();
        this.compiledGraph = new GraphBuilder().build().compile(compileConfig);
        this.printPlantUml();
    }

    public OcAgentState invoke(GatherTaskEntity input) {
        String threadId = "gather_" + (input != null && input.getId() != null ? input.getId() : "adhoc")
                + "_" + UUID.randomUUID().toString().substring(0, 8);
        return invoke(input, threadId);
    }

    // AI-GENERATED AIDEV-NOTE: 低置信度或无有效链接时在 hitl_review_gate 前持久化挂起并生成待审单
    public OcAgentState invoke(GatherTaskEntity input, String threadId) {
        SseEmitter sseEmitter = currentEmitter();
        boolean success = false;
        String safeThreadId = (threadId == null || threadId.isBlank())
                ? "gather_" + UUID.randomUUID()
                : threadId;
        RunnableConfig config = RunnableConfig.builder().threadId(safeThreadId).build();
        try {
            Map<String, Object> initMap = new HashMap<>();
            initMap.put(OcAgentState.INPUT, input);
            initMap.put(OcAgentState.THREAD_ID, safeThreadId);

            OcAgentState state = this.compiledGraph
                    .invoke(initMap, config)
                    .orElseGet(() -> new OcAgentState(Map.of("Error", "NoDataResponse")));

            Optional<StateSnapshot<OcAgentState>> snapshotOpt = this.compiledGraph.stateOf(config);
            if (snapshotOpt.isPresent() && HitlReviewGateNode.AGENT_NAME.equals(snapshotOpt.get().next())) {
                StateSnapshot<OcAgentState> snapshot = snapshotOpt.get();
                DraftHitlReviewEntity review = createPendingHitlReview(safeThreadId, snapshot, input);
                Map<String, Object> suspendedData = new HashMap<>(snapshot.state().data());
                suspendedData.put(OcAgentState.THREAD_ID, safeThreadId);
                if (review != null && review.getId() != null) {
                    suspendedData.put(OcAgentState.HITL_REVIEW_ID, review.getId());
                }
                sendSse(sseEmitter, Map.of(
                        "cmd", "hitl_pending",
                        "threadId", safeThreadId,
                        "reviewId", review == null || review.getId() == null ? 0L : review.getId(),
                        "confidenceScore", review == null ? 0 : review.getConfidenceScore()
                ));
                success = true;
                return new OcAgentState(suspendedData);
            }

            this.checkpointSaver.release(config);
            success = true;
            return state;
        } catch (Exception e) {
            String message = terminalMessage(e);
            log.error("Agent执行失败: taskId={}, threadId={}", input == null ? null : input.getId(), safeThreadId, e);
            sendSse(sseEmitter, Map.of("cmd", "error", "info", "Agent执行失败: " + message));
            return new OcAgentState(Map.of("Error", message));
        } finally {
            if (success) {
                sendSse(sseEmitter, Map.of("cmd", "over"));
            }
            completeSse(sseEmitter);
        }
    }

    // AI-GENERATED AIDEV-NOTE: 管理员修订批准后通过 updateState 与 GraphInput.resume() 从断点恢复入库
    @Transactional
    public OcAgentState approveHitlReview(Long reviewId,
                                          Long reviewerId,
                                          List<DraftOcUpdateReq> draftUpdates,
                                          List<Long> approvedDraftIds,
                                          String reviewComment) {
        if (hitlReviewRepository == null) {
            throw new BizException(StatusEnum.UNEXPECT_ERROR, "审批仓储未初始化");
        }
        DraftHitlReviewEntity review = hitlReviewRepository.findById(reviewId)
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, reviewId));
        if (!"PENDING".equals(review.getReviewStatus())) {
            throw new BizException(StatusEnum.ILLEGAL_ARGUMENTS_MIXED, "审批单已处理，状态：" + review.getReviewStatus());
        }

        if (gatherService != null && !CollectionUtils.isEmpty(draftUpdates)) {
            for (DraftOcUpdateReq edit : draftUpdates) {
                if (edit != null && edit.getId() != null) {
                    gatherService.updateDraft(edit);
                }
            }
        }

        List<Long> finalIds = !CollectionUtils.isEmpty(approvedDraftIds)
                ? approvedDraftIds
                : parseDraftIds(review.getDraftIds());
        DraftWasherAgent.WasherRecords approvedRecords = new DraftWasherAgent.WasherRecords(
                finalIds, finalIds, 100, true, "管理员审批通过"
        );

        try {
            RunnableConfig config = RunnableConfig.builder().threadId(review.getThreadId()).build();
            RunnableConfig updatedConfig = this.compiledGraph.updateState(
                    config,
                    Map.of(OcAgentState.WASHER, approvedRecords),
                    DraftWasherAgent.AGENT_NAME
            );
            OcAgentState resumedState = this.compiledGraph.invoke(GraphInput.resume(), updatedConfig)
                    .orElseGet(() -> new OcAgentState(Map.of()));

            review.setReviewStatus("APPROVED")
                    .setReviewerId(reviewerId)
                    .setReviewComment(reviewComment == null ? "批准入库" : truncate(reviewComment, 512))
                    .setReviewTime(new Date());
            hitlReviewRepository.saveAndFlush(review);
            this.checkpointSaver.release(config);
            return resumedState;
        } catch (Exception e) {
            log.error("HITL 断点恢复执行失败: reviewId={}, threadId={}", reviewId, review.getThreadId(), e);
            throw new BizException(StatusEnum.UNEXPECT_ERROR, "断点恢复执行失败: " + terminalMessage(e));
        }
    }

    @Transactional
    public DraftHitlReviewEntity rejectHitlReview(Long reviewId, Long reviewerId, String reviewComment) {
        if (hitlReviewRepository == null) {
            throw new BizException(StatusEnum.UNEXPECT_ERROR, "审批仓储未初始化");
        }
        DraftHitlReviewEntity review = hitlReviewRepository.findById(reviewId)
                .orElseThrow(() -> new BizException(StatusEnum.RECORDS_NOT_EXISTS, reviewId));
        if (!"PENDING".equals(review.getReviewStatus())) {
            throw new BizException(StatusEnum.ILLEGAL_ARGUMENTS_MIXED, "审批单已处理，状态：" + review.getReviewStatus());
        }
        review.setReviewStatus("REJECTED")
                .setReviewerId(reviewerId)
                .setReviewComment(reviewComment == null ? "驳回草稿" : truncate(reviewComment, 512))
                .setReviewTime(new Date());
        hitlReviewRepository.saveAndFlush(review);
        try {
            this.checkpointSaver.release(RunnableConfig.builder().threadId(review.getThreadId()).build());
        } catch (Exception e) {
            log.warn("释放已驳回审批单 Checkpoint 异常: threadId={}", review.getThreadId(), e);
        }
        return review;
    }

    public PageListVo<DraftHitlReviewEntity> listPendingReviews(int page, int size) {
        if (hitlReviewRepository == null) {
            return PageListVo.emptyVo();
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<DraftHitlReviewEntity> ans = hitlReviewRepository.findByReviewStatusOrderByCreateTimeDesc(
                "PENDING", PageRequest.of(safePage - 1, safeSize));
        return PageListVo.of(ans.getContent(), ans.getTotalElements(), safePage, safeSize);
    }

    private DraftHitlReviewEntity createPendingHitlReview(String threadId,
                                                          StateSnapshot<OcAgentState> snapshot,
                                                          GatherTaskEntity input) {
        String checkpointId = snapshot.config() != null
                ? snapshot.config().checkPointId().orElse("cp_latest")
                : "cp_latest";
        DraftWasherAgent.WasherRecords records = snapshot.state().getWasherRecords();
        List<Long> candidateIds = records == null ? List.of() : records.candidateIds();
        String draftIdCsv = candidateIds.stream().map(String::valueOf).collect(Collectors.joining(","));
        int confidence = records == null ? 0 : records.confidenceScore();
        String reason = records == null || records.riskReason().isBlank()
                ? "清洗置信度低于自动发布阈值"
                : truncate(records.riskReason(), 512);
        long taskId = (input != null && input.getId() != null) ? input.getId() : 0L;

        DraftHitlReviewEntity candidate = new DraftHitlReviewEntity()
                .setThreadId(threadId)
                .setCheckpointId(checkpointId)
                .setTaskId(taskId)
                .setDraftIds(truncate(draftIdCsv, 1000))
                .setConfidenceScore(confidence)
                .setRiskReason(reason)
                .setReviewStatus("PENDING")
                .setReviewComment("")
                .setCreateTime(new Date());

        DraftHitlReviewEntity entity = candidate;
        if (hitlReviewRepository != null) {
            entity = hitlReviewRepository.findByThreadIdAndCheckpointId(threadId, checkpointId)
                    .orElseGet(() -> hitlReviewRepository.saveAndFlush(candidate));
        }
        log.warn("岗位采集触发 HITL 人工断点挂起：threadId={}, checkpointId={}, confidence={}, reason={}",
                threadId, checkpointId, confidence, reason);
        if (eventPublisher != null) {
            try {
                eventPublisher.publishEvent(entity);
            } catch (Exception e) {
                log.warn("发送 HITL 管理员提醒事件异常: threadId={}", threadId, e);
            }
        }
        return entity;
    }

    private static List<Long> parseDraftIds(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .toList();
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private SseEmitter currentEmitter() {
        ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
        if (reqInfo == null) {
            return null;
        }
        Object emitter = reqInfo.getContextVar(ReqInfoContext.REQ_INFO_KEY);
        return emitter instanceof SseEmitter sseEmitter ? sseEmitter : null;
    }

    private void sendSse(SseEmitter sseEmitter, Map<String, Object> data) {
        if (sseEmitter == null) {
            return;
        }
        try {
            sseEmitter.send(data);
        } catch (IOException e) {
            log.warn("同步 Agent 终止信息给前端失败: {}", data, e);
        }
    }

    private void completeSse(SseEmitter sseEmitter) {
        if (sseEmitter == null) {
            return;
        }
        try {
            sseEmitter.complete();
        } catch (RuntimeException e) {
            log.warn("关闭 Agent SSE 连接失败", e);
        }
    }

    private String terminalMessage(Exception e) {
        BizException bizException = findBizException(e);
        if (bizException != null && bizException.getMsg() != null && !bizException.getMsg().isBlank()) {
            return bizException.getMsg();
        }
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return e.getClass().getSimpleName();
        }
        return message;
    }

    private BizException findBizException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof BizException bizException) {
                return bizException;
            }
            current = current.getCause();
        }
        return null;
    }

    public class GraphBuilder {
        public StateGraph<OcAgentState> build() throws GraphStateException {
            return new StateGraph<>(OcAgentState.serializer())
                    .addNode(TaskClassifyAgent.AGENT_NAME, node_async(taskClassifyAgent::apply))
                    .addNode(TaskGatherAgent.AGENT_NAME, node_async(taskGatherAgent::apply))
                    .addNode(DraftWasherAgent.AGENT_NAME, node_async(draftWasherAgent::apply))
                    .addNode(HitlReviewGateNode.AGENT_NAME, node_async(hitlReviewGateNode::apply))
                    .addNode(DraftPublishAgent.AGENT_NAME, node_async(draftPublishAgent::apply))
                    .addEdge(START, TaskClassifyAgent.AGENT_NAME)
                    .addConditionalEdges(TaskClassifyAgent.AGENT_NAME,
                            edge_async(state -> state.getTask() == null ? END : "采集"),
                            EdgeMappings.builder().to(TaskGatherAgent.AGENT_NAME, "采集").toEND().build())
                    .addConditionalEdges(TaskGatherAgent.AGENT_NAME,
                            edge_async(state -> {
                                GatherVo vo = state.getGather();
                                if (vo == null || (CollectionUtils.isEmpty(vo.getInsertList()) && CollectionUtils.isEmpty(vo.getUpdateList()))) {
                                    return END;
                                } else {
                                    return "清洗";
                                }
                            }),
                            EdgeMappings.builder().to(DraftWasherAgent.AGENT_NAME, "清洗").toEND().build())
                    .addConditionalEdges(DraftWasherAgent.AGENT_NAME,
                            edge_async(state -> {
                                DraftWasherAgent.WasherRecords records = state.getWasherRecords();
                                if (records == null || (CollectionUtils.isEmpty(records.ids()) && CollectionUtils.isEmpty(records.candidateIds()))) {
                                    return END;
                                }
                                if (records.confidenceScore() >= DraftWasherAgent.AUTO_PUBLISH_CONFIDENCE_THRESHOLD
                                        && records.allLinksValid()
                                        && !CollectionUtils.isEmpty(records.ids())) {
                                    return EDGE_AUTO_PUBLISH;
                                }
                                return EDGE_HITL_REVIEW;
                            }),
                            Map.of(
                                    EDGE_AUTO_PUBLISH, DraftPublishAgent.AGENT_NAME,
                                    EDGE_HITL_REVIEW, HitlReviewGateNode.AGENT_NAME,
                                    END, END
                            ))
                    .addEdge(HitlReviewGateNode.AGENT_NAME, DraftPublishAgent.AGENT_NAME)
                    .addEdge(DraftPublishAgent.AGENT_NAME, END);
        }
    }

    private String printPlantUml() {
        GraphRepresentation representation = compiledGraph.getGraph(
                GraphRepresentation.Type.PLANTUML, "JobClawGatherGraph", true);
        log.debug("JobClawGatherGraph PlantUML:\n{}", representation.content());
        return representation.content();
    }
}
