package com.git.hui.jobclaw.agents.checkpoint;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicUpdate;

import java.util.Date;

/**
 * LangGraph4J 状态图持久化快照实体
 * AI-GENERATED AIDEV-NOTE: 大文本列统一使用标准 @Lob 注解映射，交由 Liquibase 维护表结构。
 */
@Data
@Accessors(chain = true)
@DynamicUpdate
@Entity(name = "langgraph_checkpoint")
@Table(name = "langgraph_checkpoint",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_lg_cp_thread_cp", columnNames = {"thread_id", "checkpoint_id"})
        },
        indexes = {
                @Index(name = "idx_lg_cp_thread_seq", columnList = "thread_id, released, seq_no")
        })
public class LangGraphCheckpointEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "thread_id", length = 128, nullable = false)
    private String threadId;

    @Column(name = "checkpoint_id", length = 128, nullable = false)
    private String checkpointId;

    @Column(name = "node_id", length = 64, nullable = false)
    private String nodeId = "";

    @Column(name = "next_node_id", length = 64, nullable = false)
    private String nextNodeId = "";

    @Lob
    @Column(name = "state_json", nullable = false)
    private String stateJson;

    @Column(name = "released", nullable = false)
    private Integer released = 0;

    @Column(name = "seq_no", nullable = false)
    private Long seqNo;

    @Column(name = "create_time", nullable = false)
    private Date createTime;
}
