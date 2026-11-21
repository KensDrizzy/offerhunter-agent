package com.git.hui.jobclaw.user.service;

import com.git.hui.jobclaw.constants.user.RechargeLevelEnum;
import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.quota.QuotaManager;
import com.git.hui.jobclaw.user.dao.entity.QuotaLedgerEntity;
import com.git.hui.jobclaw.user.dao.entity.UserQuotaAccountEntity;
import com.git.hui.jobclaw.user.dao.repository.QuotaLedgerRepository;
import com.git.hui.jobclaw.user.dao.repository.UserQuotaAccountRepository;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.Date;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 基于数据库乐观锁与唯一流水键的三阶段算力配额管理器
 */
@Slf4j
@Primary
@Service
public class JpaQuotaManager implements QuotaManager {

    public static final String PHASE_RESERVE = "RESERVE";
    public static final String PHASE_SETTLE = "SETTLE";
    public static final String PHASE_RELEASE = "RELEASE";
    public static final String PHASE_GRANT = "GRANT";

    public static final long DEFAULT_DAILY_FREE_TOKENS = 50_000L;
    private static final int MAX_OPTIMISTIC_RETRIES = 8;

    private final UserQuotaAccountRepository accountRepository;
    private final QuotaLedgerRepository ledgerRepository;
    private final TransactionTemplate requiresNewTx;

    public JpaQuotaManager(UserQuotaAccountRepository accountRepository,
                           QuotaLedgerRepository ledgerRepository,
                           PlatformTransactionManager transactionManager) {
        this.accountRepository = accountRepository;
        this.ledgerRepository = ledgerRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // AI-GENERATED AIDEV-NOTE: 乐观锁重试预占算力并写入 RESERVE 幂等流水
    @Override
    public QuotaTicket reserve(QuotaReserveReq req) {
        if (req == null || StringUtils.isBlank(req.invocationId())) {
            return new QuotaTicket("", false, 0L, "invocationId 不能为空");
        }
        Long userId = parseUserId(req.jobClawUserId());
        long need = Math.max(0L, req.estimatedMaxTokens());

        return executeWithRetry(() -> {
            Optional<QuotaLedgerEntity> existing = ledgerRepository.findByBizIdAndPhase(req.invocationId(), PHASE_RESERVE);
            if (existing.isPresent()) {
                QuotaLedgerEntity row = existing.get();
                boolean ok = "SUCCESS".equals(row.getStatus());
                return new QuotaTicket(req.invocationId(), ok, row.getReservedTokens(), row.getRemark());
            }

            UserQuotaAccountEntity account = getOrCreateAccountInTx(userId);
            boolean resetChanged = refreshDailyIfNeeded(account);

            long dailyAvail = Math.max(0L, account.getDailyFreeTokens() - account.getDailyUsedTokens());
            long grossAvail = dailyAvail + account.getVipPackageTokens() + account.getAddonTokens();
            long netAvail = grossAvail - account.getFrozenTokens();

            if (netAvail < need) {
                if (resetChanged) {
                    account.setUpdateTime(new Date());
                    accountRepository.saveAndFlush(account);
                }
                String denyReason = String.format("算力配额不足：当前可用 %d Tokens，本次预估需要 %d Tokens",
                        Math.max(0L, netAvail), need);
                return new QuotaTicket(req.invocationId(), false, 0L, denyReason);
            }

            Date now = new Date();
            QuotaLedgerEntity ledger = new QuotaLedgerEntity()
                    .setBizId(req.invocationId())
                    .setPhase(PHASE_RESERVE)
                    .setUserId(userId)
                    .setAgentId(safeStr(req.agentId(), 64))
                    .setModelKey(safeStr(req.modelKey(), 128))
                    .setReservedTokens(need)
                    .setActualTokens(0L)
                    .setDeltaFree(0L)
                    .setDeltaVip(0L)
                    .setDeltaAddon(0L)
                    .setStatus("SUCCESS")
                    .setRemark("预占冻结")
                    .setCreateTime(now);
            try {
                ledgerRepository.saveAndFlush(ledger);
            } catch (DataIntegrityViolationException dup) {
                throw new DuplicateLedgerSignal(dup);
            }

            account.setFrozenTokens(account.getFrozenTokens() + need);
            account.setUpdateTime(now);
            accountRepository.saveAndFlush(account);
            return new QuotaTicket(req.invocationId(), true, need, "");
        }, () -> ledgerRepository.findByBizIdAndPhase(req.invocationId(), PHASE_RESERVE)
                .map(row -> new QuotaTicket(req.invocationId(), "SUCCESS".equals(row.getStatus()), row.getReservedTokens(), row.getRemark()))
                .orElse(new QuotaTicket(req.invocationId(), false, 0L, "并发预占冲突")));
    }

    // AI-GENERATED AIDEV-NOTE: 按免费日额度→VIP周期包→加油包顺序幂等实扣结算
    @Override
    public void settle(String invocationId, long actualInputTokens, long actualOutputTokens, String modelKey) {
        if (StringUtils.isBlank(invocationId)) {
            return;
        }
        long actualTotal = Math.max(0L, actualInputTokens) + Math.max(0L, actualOutputTokens);

        executeWithRetry(() -> {
            if (ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_SETTLE).isPresent()
                    || ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_RELEASE).isPresent()) {
                return Boolean.TRUE;
            }
            Optional<QuotaLedgerEntity> reserveOpt = ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_RESERVE);
            if (reserveOpt.isEmpty()) {
                return Boolean.FALSE;
            }
            QuotaLedgerEntity reserveRow = reserveOpt.get();
            UserQuotaAccountEntity account = getOrCreateAccountInTx(reserveRow.getUserId());
            refreshDailyIfNeeded(account);

            long unfreeze = Math.min(account.getFrozenTokens(), reserveRow.getReservedTokens());
            account.setFrozenTokens(Math.max(0L, account.getFrozenTokens() - unfreeze));

            long remaining = actualTotal;
            long dailyAvail = Math.max(0L, account.getDailyFreeTokens() - account.getDailyUsedTokens());
            long fromFree = Math.min(dailyAvail, remaining);
            account.setDailyUsedTokens(account.getDailyUsedTokens() + fromFree);
            remaining -= fromFree;

            long fromVip = Math.min(account.getVipPackageTokens(), remaining);
            account.setVipPackageTokens(account.getVipPackageTokens() - fromVip);
            remaining -= fromVip;

            long fromAddon = Math.min(account.getAddonTokens(), remaining);
            account.setAddonTokens(account.getAddonTokens() - fromAddon);
            remaining -= fromAddon;

            if (remaining > 0) {
                // 超出预估上限的尾差记入当日已用免费额度，防止负数余额
                account.setDailyUsedTokens(account.getDailyUsedTokens() + remaining);
                fromFree += remaining;
            }

            account.setTotalConsumedTokens(account.getTotalConsumedTokens() + actualTotal);
            Date now = new Date();
            account.setUpdateTime(now);

            QuotaLedgerEntity settleLedger = new QuotaLedgerEntity()
                    .setBizId(invocationId)
                    .setPhase(PHASE_SETTLE)
                    .setUserId(reserveRow.getUserId())
                    .setAgentId(reserveRow.getAgentId())
                    .setModelKey(StringUtils.isNotBlank(modelKey) ? safeStr(modelKey, 128) : reserveRow.getModelKey())
                    .setReservedTokens(reserveRow.getReservedTokens())
                    .setActualTokens(actualTotal)
                    .setDeltaFree(-fromFree)
                    .setDeltaVip(-fromVip)
                    .setDeltaAddon(-fromAddon)
                    .setStatus("SUCCESS")
                    .setRemark("实扣结算")
                    .setCreateTime(now);
            try {
                ledgerRepository.saveAndFlush(settleLedger);
            } catch (DataIntegrityViolationException dup) {
                throw new DuplicateLedgerSignal(dup);
            }

            accountRepository.saveAndFlush(account);
            return Boolean.TRUE;
        }, () -> Boolean.TRUE);
    }

    @Override
    public void release(String invocationId, String reason) {
        if (StringUtils.isBlank(invocationId)) {
            return;
        }
        executeWithRetry(() -> {
            if (ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_SETTLE).isPresent()
                    || ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_RELEASE).isPresent()) {
                return Boolean.TRUE;
            }
            Optional<QuotaLedgerEntity> reserveOpt = ledgerRepository.findByBizIdAndPhase(invocationId, PHASE_RESERVE);
            if (reserveOpt.isEmpty()) {
                return Boolean.FALSE;
            }
            QuotaLedgerEntity reserveRow = reserveOpt.get();
            UserQuotaAccountEntity account = getOrCreateAccountInTx(reserveRow.getUserId());
            refreshDailyIfNeeded(account);

            long unfreeze = Math.min(account.getFrozenTokens(), reserveRow.getReservedTokens());
            account.setFrozenTokens(Math.max(0L, account.getFrozenTokens() - unfreeze));
            Date now = new Date();
            account.setUpdateTime(now);

            QuotaLedgerEntity releaseLedger = new QuotaLedgerEntity()
                    .setBizId(invocationId)
                    .setPhase(PHASE_RELEASE)
                    .setUserId(reserveRow.getUserId())
                    .setAgentId(reserveRow.getAgentId())
                    .setModelKey(reserveRow.getModelKey())
                    .setReservedTokens(reserveRow.getReservedTokens())
                    .setActualTokens(0L)
                    .setDeltaFree(0L)
                    .setDeltaVip(0L)
                    .setDeltaAddon(0L)
                    .setStatus("RELEASED")
                    .setRemark(safeStr(reason == null ? "异常释放" : reason, 255))
                    .setCreateTime(now);
            try {
                ledgerRepository.saveAndFlush(releaseLedger);
            } catch (DataIntegrityViolationException dup) {
                throw new DuplicateLedgerSignal(dup);
            }

            accountRepository.saveAndFlush(account);
            return Boolean.TRUE;
        }, () -> Boolean.TRUE);
    }

    @Override
    public QuotaSnapshot queryBalance(String jobClawUserId) {
        Long userId = parseUserId(jobClawUserId);
        UserQuotaAccountEntity account = getOrCreateAccount(userId);
        String today = todayStr();
        long dailyUsed = today.equals(account.getDailyResetDate()) ? account.getDailyUsedTokens() : 0L;
        long dailyRem = Math.max(0L, account.getDailyFreeTokens() - dailyUsed);
        return new QuotaSnapshot(
                account.getTierCode(),
                account.getDailyFreeTokens(),
                dailyRem,
                account.getVipPackageTokens(),
                account.getAddonTokens(),
                account.getFrozenTokens()
        );
    }

    // AI-GENERATED AIDEV-NOTE: 依赖 (biz_id, phase) 唯一约束阻断微信回调与主动查单并发重复发券
    public boolean grantVipPackage(String bizId, Long userId, RechargeLevelEnum vipLevel) {
        if (StringUtils.isBlank(bizId) || userId == null || vipLevel == null) {
            return false;
        }
        VipGrantSpec spec = toVipGrantSpec(vipLevel);
        return executeWithRetry(() -> {
            if (ledgerRepository.findByBizIdAndPhase(bizId, PHASE_GRANT).isPresent()) {
                return Boolean.FALSE;
            }
            Date now = new Date();
            QuotaLedgerEntity grantLedger = new QuotaLedgerEntity()
                    .setBizId(safeStr(bizId, 64))
                    .setPhase(PHASE_GRANT)
                    .setUserId(userId)
                    .setAgentId("RECHARGE")
                    .setModelKey("")
                    .setReservedTokens(0L)
                    .setActualTokens(spec.vipTokens())
                    .setDeltaFree(0L)
                    .setDeltaVip(spec.vipTokens())
                    .setDeltaAddon(0L)
                    .setStatus("SUCCESS")
                    .setRemark("开通" + vipLevel.getDesc() + "发放算力包")
                    .setCreateTime(now);
            try {
                ledgerRepository.saveAndFlush(grantLedger);
            } catch (DataIntegrityViolationException dup) {
                throw new DuplicateLedgerSignal(dup);
            }

            UserQuotaAccountEntity account = getOrCreateAccountInTx(userId);
            refreshDailyIfNeeded(account);
            account.setTierCode(spec.tierCode());
            account.setDailyFreeTokens(Math.max(account.getDailyFreeTokens(), spec.dailyFreeTokens()));
            account.setVipPackageTokens(account.getVipPackageTokens() + spec.vipTokens());
            account.setUpdateTime(now);
            accountRepository.saveAndFlush(account);
            log.info("会员算力包发放成功: bizId={}, userId={}, tier={}, tokens={}",
                    bizId, userId, spec.tierCode(), spec.vipTokens());
            return Boolean.TRUE;
        }, () -> Boolean.FALSE);
    }

    public boolean grantAddonTokens(String bizId, Long userId, long addonTokens, String remark) {
        if (StringUtils.isBlank(bizId) || userId == null || addonTokens <= 0) {
            return false;
        }
        return executeWithRetry(() -> {
            if (ledgerRepository.findByBizIdAndPhase(bizId, PHASE_GRANT).isPresent()) {
                return Boolean.FALSE;
            }
            Date now = new Date();
            QuotaLedgerEntity grantLedger = new QuotaLedgerEntity()
                    .setBizId(safeStr(bizId, 64))
                    .setPhase(PHASE_GRANT)
                    .setUserId(userId)
                    .setAgentId("ADDON")
                    .setModelKey("")
                    .setReservedTokens(0L)
                    .setActualTokens(addonTokens)
                    .setDeltaFree(0L)
                    .setDeltaVip(0L)
                    .setDeltaAddon(addonTokens)
                    .setStatus("SUCCESS")
                    .setRemark(safeStr(remark == null ? "发放加油包" : remark, 255))
                    .setCreateTime(now);
            try {
                ledgerRepository.saveAndFlush(grantLedger);
            } catch (DataIntegrityViolationException dup) {
                throw new DuplicateLedgerSignal(dup);
            }

            UserQuotaAccountEntity account = getOrCreateAccountInTx(userId);
            refreshDailyIfNeeded(account);
            account.setAddonTokens(account.getAddonTokens() + addonTokens);
            account.setUpdateTime(now);
            accountRepository.saveAndFlush(account);
            return Boolean.TRUE;
        }, () -> Boolean.FALSE);
    }

    public PageListVo<QuotaLedgerEntity> listUserLedger(Long userId, int page, int size) {
        if (userId == null) {
            return PageListVo.emptyVo();
        }
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        Page<QuotaLedgerEntity> ans = ledgerRepository.findByUserIdOrderByCreateTimeDesc(
                userId, PageRequest.of(safePage - 1, safeSize));
        return PageListVo.of(ans.getContent(), ans.getTotalElements(), safePage, safeSize);
    }

    public UserQuotaAccountEntity getOrCreateAccount(Long userId) {
        Optional<UserQuotaAccountEntity> existing = accountRepository.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return requiresNewTx.execute(status -> createNewAccount(userId));
        } catch (DataIntegrityViolationException dup) {
            return accountRepository.findByUserId(userId)
                    .orElseThrow(() -> dup);
        }
    }

    private UserQuotaAccountEntity getOrCreateAccountInTx(Long userId) {
        Optional<UserQuotaAccountEntity> existing = accountRepository.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        try {
            return requiresNewTx.execute(status -> createNewAccount(userId));
        } catch (DataIntegrityViolationException dup) {
            return accountRepository.findByUserId(userId)
                    .orElseThrow(() -> dup);
        }
    }

    private UserQuotaAccountEntity createNewAccount(Long userId) {
        return accountRepository.findByUserId(userId).orElseGet(() -> {
            Date now = new Date();
            UserQuotaAccountEntity created = new UserQuotaAccountEntity()
                    .setUserId(userId)
                    .setTierCode("FREE")
                    .setDailyFreeTokens(DEFAULT_DAILY_FREE_TOKENS)
                    .setDailyUsedTokens(0L)
                    .setDailyResetDate(todayStr())
                    .setVipPackageTokens(0L)
                    .setAddonTokens(0L)
                    .setFrozenTokens(0L)
                    .setTotalConsumedTokens(0L)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            return accountRepository.saveAndFlush(created);
        });
    }

    private boolean refreshDailyIfNeeded(UserQuotaAccountEntity account) {
        String today = todayStr();
        if (!today.equals(account.getDailyResetDate())) {
            account.setDailyResetDate(today);
            account.setDailyUsedTokens(0L);
            return true;
        }
        return false;
    }

    private <T> T executeWithRetry(Supplier<T> txWork, Supplier<T> onDuplicate) {
        OptimisticLockingFailureException lastEx = null;
        for (int attempt = 0; attempt < MAX_OPTIMISTIC_RETRIES; attempt++) {
            try {
                return requiresNewTx.execute(status -> txWork.get());
            } catch (DuplicateLedgerSignal dup) {
                return onDuplicate.get();
            } catch (OptimisticLockingFailureException ex) {
                lastEx = ex;
                if (attempt + 1 < MAX_OPTIMISTIC_RETRIES) {
                    try {
                        Thread.sleep(5L * (attempt + 1));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ex;
                    }
                }
            }
        }
        throw lastEx;
    }

    public static VipGrantSpec toVipGrantSpec(RechargeLevelEnum vipLevel) {
        return switch (vipLevel) {
            case MONTH -> new VipGrantSpec("VIP_MONTH", 2_000_000L, 100_000L);
            case QUARTER -> new VipGrantSpec("VIP_QUARTER", 7_000_000L, 150_000L);
            case YEAR -> new VipGrantSpec("VIP_YEAR", 30_000_000L, 200_000L);
            case LIFE -> new VipGrantSpec("VIP_LIFE", 100_000_000L, 500_000L);
        };
    }

    public record VipGrantSpec(String tierCode, long vipTokens, long dailyFreeTokens) {
    }

    private static Long parseUserId(String raw) {
        if (StringUtils.isBlank(raw)) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return (long) Math.abs(raw.trim().hashCode());
        }
    }

    private static String todayStr() {
        return LocalDate.now().toString();
    }

    private static String safeStr(String val, int maxLen) {
        if (val == null) {
            return "";
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    private static final class DuplicateLedgerSignal extends RuntimeException {
        private DuplicateLedgerSignal(Throwable cause) {
            super(cause);
        }
    }
}
