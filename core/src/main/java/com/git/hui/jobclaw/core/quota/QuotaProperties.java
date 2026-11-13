package com.git.hui.jobclaw.core.quota;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 算力配额管控配置项
 */
@Data
@ConfigurationProperties(prefix = "jobclaw.quota")
public class QuotaProperties {

    /**
     * 是否开启算力配额拦截
     */
    private boolean enabled = true;

    /**
     * 每日免费默认 Token 上限
     */
    private long defaultDailyFreeTokens = 50_000L;

    /**
     * 单次调用默认预占最大 Token 数（当请求未显式指定较小上限时使用）
     */
    private long defaultEstimatedMaxTokens = 2_000L;
}
