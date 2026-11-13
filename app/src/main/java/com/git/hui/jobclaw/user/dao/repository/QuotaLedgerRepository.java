package com.git.hui.jobclaw.user.dao.repository;

import com.git.hui.jobclaw.user.dao.entity.QuotaLedgerEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QuotaLedgerRepository extends JpaRepository<QuotaLedgerEntity, Long> {

    Optional<QuotaLedgerEntity> findByBizIdAndPhase(String bizId, String phase);

    Page<QuotaLedgerEntity> findByUserIdOrderByCreateTimeDesc(Long userId, Pageable pageable);
}
