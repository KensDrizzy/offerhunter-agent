package com.git.hui.jobclaw.oc.mcp.token;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface McpApiTokenRepository extends JpaRepository<McpApiTokenEntity, Long> {

    Optional<McpApiTokenEntity> findByTokenSha256AndState(String tokenSha256, Integer state);

    List<McpApiTokenEntity> findByUserIdAndStateOrderByCreateTimeDesc(Long userId, Integer state);

    Optional<McpApiTokenEntity> findByIdAndUserId(Long id, Long userId);
}
