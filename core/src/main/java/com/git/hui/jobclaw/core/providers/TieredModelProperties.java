package com.git.hui.jobclaw.core.providers;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * 免费/VIP 分级模型路由与连续失败熔断 Failover 配置属性
 */
@Data
@ConfigurationProperties(prefix = "agent.ai.tiered-routing")
public class TieredModelProperties {

    /**
     * 是否启用会员分级路由与故障自动切换
     */
    private boolean enabled = true;

    /**
     * 普通免费用户默认文本模型（格式 provider#modelName；为空时自动选取 FREE 或最低单价模型）
     */
    private String freeTextModel;

    /**
     * VIP / 管理员默认高阶文本模型（格式 provider#modelName；为空时自动选取高阶模型或全局默认模型）
     */
    private String vipTextModel;

    /**
     * 备用模型故障转移有序列表（格式 provider#modelName；为空时自动纳入全局其他可用模型）
     */
    private List<String> fallbackModels = new ArrayList<>();

    /**
     * 触发熔断的连续调用失败次数阈值
     */
    private int failureThreshold = 3;

    /**
     * 熔断器打开后的冷却恢复窗口
     */
    private Duration openDuration = Duration.ofSeconds(60);
}
