package com.git.hui.jobclaw.llm.dao.repository;

import java.math.BigDecimal;

/**
 * LLM 调用监控 SQL 聚合下推投影
 */
public record LlmOverviewStats(
        Long totalCalls,
        Long successCalls,
        Long totalDurationMs,
        Long totalTokens,
        BigDecimal totalCost
) {
    public LlmOverviewStats {
        totalCalls = totalCalls == null ? 0L : totalCalls;
        successCalls = successCalls == null ? 0L : successCalls;
        totalDurationMs = totalDurationMs == null ? 0L : totalDurationMs;
        totalTokens = totalTokens == null ? 0L : totalTokens;
        totalCost = totalCost == null ? BigDecimal.ZERO : totalCost;
    }
}
