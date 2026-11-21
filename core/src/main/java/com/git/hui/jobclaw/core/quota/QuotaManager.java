package com.git.hui.jobclaw.core.quota;

/**
 * 多租户大模型算力配额三阶段管理契约（RESERVE / SETTLE / RELEASE）
 */
public interface QuotaManager {

    record QuotaReserveReq(
            String invocationId,
            String jobClawUserId,
            String agentId,
            String modelKey,
            long estimatedMaxTokens
    ) {
    }

    record QuotaTicket(
            String invocationId,
            boolean allowed,
            long reservedTokens,
            String denyReason
    ) {
    }

    record QuotaSnapshot(
            String tierCode,
            long dailyFreeTokens,
            long dailyRemaining,
            long vipRemaining,
            long addonRemaining,
            long frozenTokens
    ) {
    }

    QuotaTicket reserve(QuotaReserveReq req);

    void settle(String invocationId, long actualInputTokens, long actualOutputTokens, String modelKey);

    void release(String invocationId, String reason);

    QuotaSnapshot queryBalance(String jobClawUserId);
}
