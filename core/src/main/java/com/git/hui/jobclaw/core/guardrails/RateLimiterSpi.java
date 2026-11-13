package com.git.hui.jobclaw.core.guardrails;

/**
 * 用户级限流 SPI 接口（默认提供基于 Guava Cache 的进程内滑动窗口实现，后续可无感替换为分布式限流实现）
 */
public interface RateLimiterSpi {

    /**
     * 尝试为指定用户获取一次调用许可
     *
     * @param userId 用户标识
     * @return true 允许放行；false 触发限流拦截
     */
    boolean tryAcquire(String userId);
}
