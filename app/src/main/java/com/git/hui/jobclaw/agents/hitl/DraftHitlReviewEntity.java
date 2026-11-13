package com.git.hui.jobclaw.agents.hitl;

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
 * 采集清洗人工断点审批单实体
 */
@Data
@Accessors(chain = true)
@DynamicUpdate
@Entity(name = "draft_hitl_review")
@Table(name = "draft_hitl_review",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_hitl_thread_cp", columnNames = {"thread_id", "checkpoint_id"})
        },
        indexes = {
                @Index(name = "idx_hitl_status_time", columnList = "review_status, create_time")
        })
public class DraftHitlReviewEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "thread_id", length = 128, nullable = false)
    private String threadId;

    @Column(name = "checkpoint_id", length = 128, nullable = false)
    private String checkpointId;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "draft_ids", length = 1000, nullable = false)
    private String draftIds;

    @Column(name = "confidence_score", nullable = false)
    private Integer confidenceScore = 0;

    @Column(name = "risk_reason", length = 512, nullable = false)
    private String riskReason = "";

    @Column(name = "review_status", length = 32, nullable = false)
    private String reviewStatus = "PENDING";

    @Column(name = "reviewer_id")
    private Long reviewerId;

    @Column(name = "review_comment", length = 512, nullable = false)
    private String reviewComment = "";

    @Column(name = "create_time", nullable = false)
    private Date createTime;

    @Column(name = "review_time")
    private Date reviewTime;
}
