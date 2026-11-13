package com.git.hui.jobclaw.core.guardrails;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * 输入与输出双层安全护栏配置属性
 */
@Data
@ConfigurationProperties(prefix = "agent.guardrails")
public class GuardrailProperties {

    private boolean enabled = true;

    /**
     * 单用户每窗口最大请求次数（默认每分钟 30 次）
     */
    private int maxRequestsPerWindow = 30;

    /**
     * 滑动限流时间窗口（默认 1 分钟）
     */
    private Duration rateLimitWindow = Duration.ofMinutes(1);

    /**
     * 单条输入最大字符数，超长自动截断保护上下文预算
     */
    private int maxInputChars = 32_000;

    /**
     * 是否开启高危提示词注入拦截
     */
    private boolean blockPromptInjection = true;

    /**
     * 是否开启输出岗位 URL 防幻觉核验
     */
    private boolean outputUrlVerificationEnabled = true;
}
