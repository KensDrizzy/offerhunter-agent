package com.git.hui.jobclaw.agents.impl;

import com.git.hui.jobclaw.agents.OcAgentState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 人工断点审批门禁节点（配合 CompileConfig.interruptBefore 实现低置信度挂起）
 */
@Slf4j
@Service
public class HitlReviewGateNode extends BaseAgent {
    public static final String AGENT_NAME = "hitl_review_gate";

    @Override
    public String agentName() {
        return AGENT_NAME;
    }

    public Map<String, Object> apply(OcAgentState state) {
        DraftWasherAgent.WasherRecords records = state.getWasherRecords();
        printAgentStartLog(records);
        log.info("HITL 人工审批门禁已放行，待入库草稿数={}", records == null ? 0 : records.ids().size());
        Map<String, Object> out = Map.of();
        printAgentEndLog(out);
        return out;
    }
}
