package com.git.hui.jobclaw.user.dao.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicUpdate;

import java.util.Date;

/**
 * 多租户算力配额账户实体
 */
@Data
@Accessors(chain = true)
@DynamicUpdate
@Entity(name = "user_quota_account")
@Table(name = "user_quota_account",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_quota_account_user", columnNames = {"user_id"})
        })
public class UserQuotaAccountEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "tier_code", length = 32, nullable = false)
    private String tierCode = "FREE";

    @Column(name = "daily_free_tokens", nullable = false)
    private Long dailyFreeTokens = 50000L;

    @Column(name = "daily_used_tokens", nullable = false)
    private Long dailyUsedTokens = 0L;

    @Column(name = "daily_reset_date", length = 16, nullable = false)
    private String dailyResetDate = "";

    @Column(name = "vip_package_tokens", nullable = false)
    private Long vipPackageTokens = 0L;

    @Column(name = "addon_tokens", nullable = false)
    private Long addonTokens = 0L;

    @Column(name = "frozen_tokens", nullable = false)
    private Long frozenTokens = 0L;

    @Column(name = "total_consumed_tokens", nullable = false)
    private Long totalConsumedTokens = 0L;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "create_time", nullable = false)
    private Date createTime;

    @Column(name = "update_time", nullable = false)
    private Date updateTime;
}
