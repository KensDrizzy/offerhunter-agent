package com.git.hui.jobclaw.core.quota;

import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 进程内线程安全默认配额账本实现（本地开发及未挂载持久化账本时自动生效）
 * 支持每日免费额度跨天惰性重置、三阶段（reserve / settle / release）与发券幂等防重。
 */
@Slf4j
public class InMemoryQuotaManager implements QuotaManager {

    public static final String TIER_FREE = "FREE";

    private final QuotaProperties properties;
    private final Clock clock;

    private final Map<String, AccountState> accounts = new ConcurrentHashMap<>();
    private final Map<String, ReservationEntry> reservations = new ConcurrentHashMap<>();
    private final Set<String> processedGrantBizIds = ConcurrentHashMap.newKeySet();

    public InMemoryQuotaManager() {
        this(new QuotaProperties(), Clock.systemDefaultZone());
    }

    public InMemoryQuotaManager(QuotaProperties properties) {
        this(properties, Clock.systemDefaultZone());
    }

    public InMemoryQuotaManager(QuotaProperties properties, Clock clock) {
        this.properties = Objects.requireNonNull(properties, "properties cannot be null");
        this.clock = Objects.requireNonNull(clock, "clock cannot be null");
    }

    // AI-GENERATED AIDEV-NOTE: 账户级分段锁保障预占、结算、释放与跨天重置的原子性及幂等性
    @Override
    public QuotaTicket reserve(QuotaReserveReq req) {
        if (req == null || req.invocationId() == null || req.invocationId().isBlank()) {
            throw new IllegalArgumentException("invocationId is required for quota reserve");
        }
        String invocationId = req.invocationId();
        if (!properties.isEnabled()) {
            return new QuotaTicket(invocationId, true, 0L, null);
        }

        String userId = normalizeUserId(req.jobClawUserId());
        long estimated = Math.max(0L, req.estimatedMaxTokens());
        AccountState account = getOrCreateAccount(userId);

        account.lock.lock();
        try {
            ensureDailyResetLocked(account);

            ReservationEntry existing = reservations.get(invocationId);
            if (existing != null) {
                return existing.ticket;
            }

            long freeAvailable = Math.max(0L, account.dailyFreeTokens - account.dailyUsedTokens);
            long totalAvailable = freeAvailable + account.vipPackageTokens + account.addonTokens - account.frozenTokens;
            if (totalAvailable < estimated) {
                String denyReason = StatusEnum.QUOTA_EXHAUSTED.getMsg();
                QuotaTicket denied = new QuotaTicket(invocationId, false, 0L, denyReason);
                reservations.put(invocationId, new ReservationEntry(userId, 0L, Phase.DENIED, denied));
                log.info("[Quota] Reserve denied for user={}, invocationId={}, need={}, available={}",
                        userId, invocationId, estimated, totalAvailable);
                return denied;
            }

            account.frozenTokens += estimated;
            QuotaTicket allowed = new QuotaTicket(invocationId, true, estimated, null);
            reservations.put(invocationId, new ReservationEntry(userId, estimated, Phase.RESERVED, allowed));
            return allowed;
        } finally {
            account.lock.unlock();
        }
    }

    @Override
    public void settle(String invocationId, long actualInputTokens, long actualOutputTokens, String modelKey) {
        if (invocationId == null || invocationId.isBlank() || !properties.isEnabled()) {
            return;
        }
        ReservationEntry entry = reservations.get(invocationId);
        if (entry == null) {
            return;
        }
        AccountState account = getOrCreateAccount(entry.userId);
        account.lock.lock();
        try {
            ReservationEntry current = reservations.get(invocationId);
            if (current == null || current.phase != Phase.RESERVED) {
                // 已结算、已释放或预占被拒，幂等直接返回
                return;
            }
            ensureDailyResetLocked(account);

            account.frozenTokens = Math.max(0L, account.frozenTokens - current.reservedTokens);

            long actualTotal = Math.max(0L, actualInputTokens) + Math.max(0L, actualOutputTokens);
            long remainingToDeduct = actualTotal;

            // 优先级 1：当日免费可用额度
            long freeAvailable = Math.max(0L, account.dailyFreeTokens - account.dailyUsedTokens);
            long deductFree = Math.min(freeAvailable, remainingToDeduct);
            account.dailyUsedTokens += deductFree;
            remainingToDeduct -= deductFree;

            // 优先级 2：VIP 周期配额包
            if (remainingToDeduct > 0 && account.vipPackageTokens > 0) {
                long deductVip = Math.min(account.vipPackageTokens, remainingToDeduct);
                account.vipPackageTokens -= deductVip;
                remainingToDeduct -= deductVip;
            }

            // 优先级 3：加油包额度
            if (remainingToDeduct > 0 && account.addonTokens > 0) {
                long deductAddon = Math.min(account.addonTokens, remainingToDeduct);
                account.addonTokens -= deductAddon;
                remainingToDeduct -= deductAddon;
            }

            // 若实际消耗略超预占估算且所有桶均已触底，记入当日已用不穿透为负值
            if (remainingToDeduct > 0) {
                account.dailyUsedTokens = Math.min(account.dailyFreeTokens, account.dailyUsedTokens + remainingToDeduct);
            }

            account.totalConsumedTokens += actualTotal;
            current.phase = Phase.SETTLED;
        } finally {
            account.lock.unlock();
        }
    }

    @Override
    public void release(String invocationId, String reason) {
        if (invocationId == null || invocationId.isBlank() || !properties.isEnabled()) {
            return;
        }
        ReservationEntry entry = reservations.get(invocationId);
        if (entry == null) {
            return;
        }
        AccountState account = getOrCreateAccount(entry.userId);
        account.lock.lock();
        try {
            ReservationEntry current = reservations.get(invocationId);
            if (current == null || current.phase != Phase.RESERVED) {
                return;
            }
            account.frozenTokens = Math.max(0L, account.frozenTokens - current.reservedTokens);
            current.phase = Phase.RELEASED;
            log.debug("[Quota] Released {} frozen tokens for user={}, invocationId={}, reason={}",
                    current.reservedTokens, entry.userId, invocationId, reason);
        } finally {
            account.lock.unlock();
        }
    }

    @Override
    public QuotaSnapshot queryBalance(String jobClawUserId) {
        String userId = normalizeUserId(jobClawUserId);
        AccountState account = getOrCreateAccount(userId);
        account.lock.lock();
        try {
            ensureDailyResetLocked(account);
            long dailyRemaining = Math.max(0L, account.dailyFreeTokens - account.dailyUsedTokens);
            return new QuotaSnapshot(
                    account.tierCode,
                    account.dailyFreeTokens,
                    dailyRemaining,
                    account.vipPackageTokens,
                    account.addonTokens,
                    account.frozenTokens
            );
        } finally {
            account.lock.unlock();
        }
    }

    /**
     * 幂等发放会员周期包或加油包配额（供本地演示及单测验证使用）
     */
    public boolean grantPackage(String bizId, String jobClawUserId, String tierCode, long vipTokens, long addonTokens) {
        if (bizId == null || bizId.isBlank()) {
            throw new IllegalArgumentException("bizId is required for grantPackage");
        }
        String userId = normalizeUserId(jobClawUserId);
        AccountState account = getOrCreateAccount(userId);
        account.lock.lock();
        try {
            if (!processedGrantBizIds.add(bizId)) {
                return false;
            }
            ensureDailyResetLocked(account);
            if (tierCode != null && !tierCode.isBlank()) {
                account.tierCode = tierCode;
            }
            if (vipTokens > 0) {
                account.vipPackageTokens += vipTokens;
            }
            if (addonTokens > 0) {
                account.addonTokens += addonTokens;
            }
            return true;
        } finally {
            account.lock.unlock();
        }
    }

    private AccountState getOrCreateAccount(String userId) {
        return accounts.computeIfAbsent(userId, id -> new AccountState(
                properties.getDefaultDailyFreeTokens(),
                LocalDate.now(clock).toString()
        ));
    }

    private void ensureDailyResetLocked(AccountState account) {
        String today = LocalDate.now(clock).toString();
        if (!today.equals(account.dailyResetDate)) {
            account.dailyUsedTokens = 0L;
            account.dailyResetDate = today;
        }
    }

    private static String normalizeUserId(String userId) {
        return (userId == null || userId.isBlank()) ? "guest" : userId.trim();
    }

    private enum Phase {
        RESERVED,
        SETTLED,
        RELEASED,
        DENIED
    }

    private static final class ReservationEntry {
        final String userId;
        final long reservedTokens;
        volatile Phase phase;
        final QuotaTicket ticket;

        ReservationEntry(String userId, long reservedTokens, Phase phase, QuotaTicket ticket) {
            this.userId = userId;
            this.reservedTokens = reservedTokens;
            this.phase = phase;
            this.ticket = ticket;
        }
    }

    private static final class AccountState {
        final ReentrantLock lock = new ReentrantLock();
        String tierCode = TIER_FREE;
        long dailyFreeTokens;
        long dailyUsedTokens;
        String dailyResetDate;
        long vipPackageTokens;
        long addonTokens;
        long frozenTokens;
        long totalConsumedTokens;

        AccountState(long dailyFreeTokens, String dailyResetDate) {
            this.dailyFreeTokens = dailyFreeTokens;
            this.dailyResetDate = dailyResetDate;
        }
    }
}
