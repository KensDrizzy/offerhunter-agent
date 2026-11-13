package com.git.hui.jobclaw.user.dao.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.Date;

/**
 * 三阶段幂等配额流水实体
 */
@Data
@Accessors(chain = true)
@Entity(name = "quota_ledger")
@Table(name = "quota_ledger",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_quota_ledger_biz_phase", columnNames = {"biz_id", "phase"})
        },
        indexes = {
                @Index(name = "idx_quota_ledger_user_time", columnList = "user_id, create_time")
        })
public class QuotaLedgerEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "biz_id", length = 64, nullable = false)
    private String bizId;

    @Column(name = "phase", length = 16, nullable = false)
    private String phase;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "agent_id", length = 64, nullable = false)
    private String agentId = "";

    @Column(name = "model_key", length = 128, nullable = false)
    private String modelKey = "";

    @Column(name = "reserved_tokens", nullable = false)
    private Long reservedTokens = 0L;

    @Column(name = "actual_tokens", nullable = false)
    private Long actualTokens = 0L;

    @Column(name = "delta_free", nullable = false)
    private Long deltaFree = 0L;

    @Column(name = "delta_vip", nullable = false)
    private Long deltaVip = 0L;

    @Column(name = "delta_addon", nullable = false)
    private Long deltaAddon = 0L;

    @Column(name = "status", length = 16, nullable = false)
    private String status = "SUCCESS";

    @Column(name = "remark", length = 255, nullable = false)
    private String remark = "";

    @Column(name = "create_time", nullable = false)
    private Date createTime;
}
