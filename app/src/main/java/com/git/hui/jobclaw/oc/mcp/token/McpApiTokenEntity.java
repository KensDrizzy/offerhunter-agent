package com.git.hui.jobclaw.oc.mcp.token;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Data;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicUpdate;

import java.util.Date;

/**
 * MCP 安全访问令牌实体
 */
@Data
@Accessors(chain = true)
@DynamicUpdate
@Entity(name = "mcp_api_token")
@Table(name = "mcp_api_token",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_mcp_token_sha256", columnNames = {"token_sha256"})
        })
public class McpApiTokenEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "token_name", length = 64, nullable = false)
    private String tokenName;

    @Column(name = "token_prefix", length = 16, nullable = false)
    private String tokenPrefix;

    @Column(name = "token_sha256", length = 64, nullable = false)
    private String tokenSha256;

    @Column(name = "scopes", length = 255, nullable = false)
    private String scopes = "oc:read";

    @Column(name = "rate_limit_per_min", nullable = false)
    private Integer rateLimitPerMin = 60;

    @Column(name = "expire_time")
    private Date expireTime;

    @Column(name = "state", nullable = false)
    private Integer state = 1;

    @Column(name = "create_time", nullable = false)
    private Date createTime;

    @Column(name = "update_time", nullable = false)
    private Date updateTime;
}
