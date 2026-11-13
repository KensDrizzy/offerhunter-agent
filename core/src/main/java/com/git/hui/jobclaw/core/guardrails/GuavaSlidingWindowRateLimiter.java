package com.git.hui.jobclaw.core.guardrails;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/**
 * 基于 Guava Cache 的线程安全用户级滑动时间窗口限流默认实现
 */
public class GuavaSlidingWindowRateLimiter implements RateLimiterSpi {

    private final int maxRequests;
    private final long windowMillis;
    private final Clock clock;
    private final Cache<String, Deque<Long>> userWindows;

    public GuavaSlidingWindowRateLimiter(int maxRequests, Duration window) {
        this(maxRequests, window, Clock.systemUTC());
    }

    public GuavaSlidingWindowRateLimiter(int maxRequests, Duration window, Clock clock) {
        if (maxRequests <= 0) {
            throw new IllegalArgumentException("maxRequests must be positive");
        }
        Objects.requireNonNull(window, "window cannot be null");
        this.maxRequests = maxRequests;
        this.windowMillis = Math.max(100L, window.toMillis());
        this.clock = Objects.requireNonNull(clock, "clock cannot be null");
        this.userWindows = CacheBuilder.newBuilder()
                .expireAfterAccess(window.multipliedBy(2).plusSeconds(10))
                .maximumSize(20_000)
                .build();
    }

    @Override
    public boolean tryAcquire(String userId) {
        String key = (userId == null || userId.isBlank()) ? "guest" : userId.trim();
        Deque<Long> timestamps;
        try {
            timestamps = userWindows.get(key, ArrayDeque::new);
        } catch (ExecutionException e) {
            return true;
        }
        long now = clock.millis();
        long cutoff = now - windowMillis;
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }
}
