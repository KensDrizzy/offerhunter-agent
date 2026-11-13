package com.git.hui.jobclaw.oc.dao.entity;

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
import org.hibernate.annotations.DynamicUpdate;

import java.util.Date;

/**
 * 多租户个人投递跟进看板实体
 */
@Data
@Accessors(chain = true)
@DynamicUpdate
@Entity(name = "user_job_application")
@Table(name = "user_job_application",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_job_app_user_oc", columnNames = {"user_id", "oc_id"})
        },
        indexes = {
                @Index(name = "idx_user_job_app_user_stage", columnList = "user_id, stage, update_time"),
                @Index(name = "idx_user_job_app_next_time", columnList = "next_action_time")
        })
public class UserJobApplicationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "oc_id", nullable = false)
    private Long ocId;

    @Column(name = "stage", length = 32, nullable = false)
    private String stage = "SAVED";

    @Column(name = "match_score")
    private Integer matchScore;

    @Column(name = "gap_summary", length = 1000, nullable = false)
    private String gapSummary = "";

    @Column(name = "referral_used", nullable = false)
    private Integer referralUsed = 0;

    @Column(name = "next_action_time")
    private Date nextActionTime;

    @Column(name = "remind_task_id", length = 64, nullable = false)
    private String remindTaskId = "";

    @Column(name = "notes", length = 2000, nullable = false)
    private String notes = "";

    @Column(name = "state", nullable = false)
    private Integer state = 1;

    @Column(name = "create_time", nullable = false)
    private Date createTime;

    @Column(name = "update_time", nullable = false)
    private Date updateTime;
}
