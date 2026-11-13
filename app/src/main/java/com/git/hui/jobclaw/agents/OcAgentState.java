package com.git.hui.jobclaw.agents;

import com.git.hui.jobclaw.agents.impl.DraftWasherAgent;
import com.git.hui.jobclaw.agents.serializer.JsonSerializer;
import com.git.hui.jobclaw.gather.dao.entity.GatherTaskEntity;
import com.git.hui.jobclaw.gather.model.GatherTaskProcessBo;
import com.git.hui.jobclaw.oc.dao.entity.OcDraftEntity;
import com.git.hui.jobclaw.oc.dao.entity.OcInfoEntity;
import com.git.hui.jobclaw.web.model.res.GatherVo;
import org.bsc.langgraph4j.serializer.StateSerializer;
import org.bsc.langgraph4j.serializer.std.ObjectStreamStateSerializer;
import org.bsc.langgraph4j.spring.ai.serializer.std.MessageSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.springframework.ai.chat.messages.Message;

import java.util.List;
import java.util.Map;

/**
 * 求职派职位采集状态图共享状态
 *
 * @author YiHui
 * @date 2025/8/13
 */
public class OcAgentState extends AgentState {

    public static final String INPUT = "input";
    public static final String TASK = "task";
    public static final String GATHER = "gather";
    public static final String WASHER = "washer";
    public static final String PUBLISH = "publish";
    public static final String HITL_REVIEW_ID = "hitlReviewId";
    public static final String THREAD_ID = "threadId";

    public OcAgentState(Map<String, Object> initData) {
        super(initData);
    }

    public GatherTaskEntity getInput() {
        return (GatherTaskEntity) value(INPUT).orElse(new GatherTaskEntity());
    }

    public GatherTaskProcessBo getTask() {
        return (GatherTaskProcessBo) value(TASK).orElse(null);
    }

    public GatherVo getGather() {
        return (GatherVo) value(GATHER).orElse(null);
    }

    public DraftWasherAgent.WasherRecords getWasherRecords() {
        return (DraftWasherAgent.WasherRecords) value(WASHER).orElse(new DraftWasherAgent.WasherRecords(List.of()));
    }

    @SuppressWarnings("unchecked")
    public List<OcInfoEntity> getPublishRecords() {
        return (List<OcInfoEntity>) value(PUBLISH).orElse(List.of());
    }

    public Long getHitlReviewId() {
        return value(HITL_REVIEW_ID)
                .map(v -> v instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(v)))
                .orElse(null);
    }

    public String getThreadId() {
        return value(THREAD_ID).map(String::valueOf).orElse(null);
    }

    public static StateSerializer<OcAgentState> serializer() {
        var serializer = new ObjectStreamStateSerializer<>(OcAgentState::new);
        serializer.mapper().register(Message.class, new MessageSerializer());
        serializer.mapper().register(GatherTaskEntity.class, new JsonSerializer<>(GatherTaskEntity.class));
        serializer.mapper().register(GatherTaskProcessBo.class, new JsonSerializer<>(GatherTaskProcessBo.class));
        serializer.mapper().register(GatherVo.class, new JsonSerializer<>(GatherVo.class));
        serializer.mapper().register(DraftWasherAgent.WasherRecords.class, new JsonSerializer<>(DraftWasherAgent.WasherRecords.class));
        serializer.mapper().register(OcDraftEntity.class, new JsonSerializer<>(OcDraftEntity.class));
        serializer.mapper().register(OcInfoEntity.class, new JsonSerializer<>(OcInfoEntity.class));
        return serializer;
    }
}
