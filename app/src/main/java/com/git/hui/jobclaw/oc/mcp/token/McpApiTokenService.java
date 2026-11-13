package com.git.hui.jobclaw.oc.mcp.token;

import com.git.hui.jobclaw.core.apis.context.UserBo;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.micrometer.common.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP Server SHA-256 哈希令牌签发、吊销与每分钟滑动桶限流服务
 */
@Slf4j
@Service
public class McpApiTokenService {

    public static final String TOKEN_PREFIX = "jc_mcp_";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final McpApiTokenRepository tokenRepository;
    private final IUserService userService;
    private final Cache<String, AtomicInteger> minuteRateBuckets;

    @Autowired
    public McpApiTokenService(McpApiTokenRepository tokenRepository,
                              @Autowired(required = false) IUserService userService) {
        this.tokenRepository = tokenRepository;
        this.userService = userService;
        this.minuteRateBuckets = CacheBuilder.newBuilder()
                .expireAfterWrite(2, TimeUnit.MINUTES)
                .maximumSize(20_000)
                .build();
    }

    public record IssuedMcpToken(
            Long id,
            String tokenName,
            String rawToken,
            String tokenPrefix,
            String scopes,
            int rateLimitPerMin,
            Date expireTime
    ) {
    }

    public record McpTokenSummary(
            Long id,
            String tokenName,
            String tokenPrefix,
            String scopes,
            int rateLimitPerMin,
            Date expireTime,
            Date createTime
    ) {
    }

    public record VerifiedMcpPrincipal(
            McpApiTokenEntity tokenEntity,
            UserBo user
    ) {
    }

    // AI-GENERATED AIDEV-NOTE: 仅返回一次明文令牌，落库只保存 SHA-256 摘要与短前缀
    @Transactional
    public IssuedMcpToken issueToken(Long userId,
                                     String tokenName,
                                     String scopes,
                                     Integer rateLimitPerMin,
                                     Integer expireDays) {
        if (userId == null) {
            throw new BizException(StatusEnum.FORBID_NOTLOGIN);
        }
        byte[] randomBytes = new byte[24];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = TOKEN_PREFIX + HexFormat.of().formatHex(randomBytes);
        String sha256 = sha256Hex(rawToken);
        String prefix = rawToken.substring(0, Math.min(14, rawToken.length()));

        String safeName = StringUtils.isBlank(tokenName) ? "默认MCP令牌" : truncate(tokenName.trim(), 64);
        String safeScopes = StringUtils.isBlank(scopes) ? "oc:read" : truncate(scopes.trim(), 255);
        int safeRate = (rateLimitPerMin == null || rateLimitPerMin <= 0) ? 60 : Math.min(rateLimitPerMin, 6000);
        Date now = new Date();
        Date expireTime = (expireDays == null || expireDays <= 0)
                ? new Date(now.getTime() + 90L * 86400_000L)
                : new Date(now.getTime() + expireDays * 86400_000L);

        McpApiTokenEntity entity = new McpApiTokenEntity()
                .setUserId(userId)
                .setTokenName(safeName)
                .setTokenPrefix(prefix)
                .setTokenSha256(sha256)
                .setScopes(safeScopes)
                .setRateLimitPerMin(safeRate)
                .setExpireTime(expireTime)
                .setState(1)
                .setCreateTime(now)
                .setUpdateTime(now);
        tokenRepository.saveAndFlush(entity);

        return new IssuedMcpToken(
                entity.getId(),
                safeName,
                rawToken,
                prefix,
                safeScopes,
                safeRate,
                expireTime
        );
    }

    // AI-GENERATED AIDEV-NOTE: 校验 SHA-256 哈希、有效期与分钟级调用频次配额
    public Optional<VerifiedMcpPrincipal> verifyAndConsume(String rawToken) {
        if (StringUtils.isBlank(rawToken) || !rawToken.startsWith(TOKEN_PREFIX)) {
            return Optional.empty();
        }
        String sha256 = sha256Hex(rawToken.trim());
        Optional<McpApiTokenEntity> opt = tokenRepository.findByTokenSha256AndState(sha256, 1);
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        McpApiTokenEntity entity = opt.get();
        if (entity.getExpireTime() != null && entity.getExpireTime().before(new Date())) {
            log.info("MCP 令牌已过期: tokenId={}, prefix={}", entity.getId(), entity.getTokenPrefix());
            return Optional.empty();
        }

        int limit = entity.getRateLimitPerMin() == null || entity.getRateLimitPerMin() <= 0
                ? 60
                : entity.getRateLimitPerMin();
        String bucketKey = sha256 + ":" + (System.currentTimeMillis() / 60_000L);
        try {
            AtomicInteger counter = minuteRateBuckets.get(bucketKey, () -> new AtomicInteger(0));
            int current = counter.incrementAndGet();
            if (current > limit) {
                throw new BizException(StatusEnum.RATE_LIMITED,
                        "MCP 令牌请求超过每分钟限流上限(" + limit + "次/分)");
            }
        } catch (ExecutionException e) {
            log.warn("MCP 限流计数缓存异常: tokenId={}", entity.getId(), e);
        }

        UserBo user = null;
        if (userService != null) {
            user = userService.getUser(String.valueOf(entity.getUserId()));
            if (user == null) {
                return Optional.empty();
            }
        }
        return Optional.of(new VerifiedMcpPrincipal(entity, user));
    }

    @Transactional
    public boolean revokeToken(Long userId, Long tokenId) {
        Optional<McpApiTokenEntity> opt = tokenRepository.findByIdAndUserId(tokenId, userId);
        if (opt.isEmpty()) {
            return false;
        }
        McpApiTokenEntity entity = opt.get();
        entity.setState(-1);
        entity.setUpdateTime(new Date());
        tokenRepository.saveAndFlush(entity);
        return true;
    }

    public List<McpTokenSummary> listUserTokens(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return tokenRepository.findByUserIdAndStateOrderByCreateTimeDesc(userId, 1)
                .stream()
                .map(e -> new McpTokenSummary(
                        e.getId(),
                        e.getTokenName(),
                        e.getTokenPrefix(),
                        e.getScopes(),
                        e.getRateLimitPerMin(),
                        e.getExpireTime(),
                        e.getCreateTime()
                ))
                .toList();
    }

    public static String sha256Hex(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少 SHA-256 算法支持", e);
        }
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
