package com.git.hui.jobclaw.core.guardrails;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 输入与输出双层安全围栏自动装配配置
 */
@Configuration
@EnableConfigurationProperties(GuardrailProperties.class)
public class GuardrailConfiguration {

    @Bean
    @ConditionalOnMissingBean(RateLimiterSpi.class)
    public RateLimiterSpi rateLimiterSpi(GuardrailProperties properties) {
        return new GuavaSlidingWindowRateLimiter(
                properties.getMaxRequestsPerWindow(),
                properties.getRateLimitWindow()
        );
    }

    @Bean
    @ConditionalOnMissingBean(InputGuardrailAdvisor.class)
    public InputGuardrailAdvisor inputGuardrailAdvisor(RateLimiterSpi rateLimiterSpi,
                                                       GuardrailProperties properties) {
        return new InputGuardrailAdvisor(rateLimiterSpi, properties);
    }

    @Bean
    @ConditionalOnMissingBean(OutputGuardrailAdvisor.class)
    public OutputGuardrailAdvisor outputGuardrailAdvisor(GuardrailProperties properties) {
        return new OutputGuardrailAdvisor(properties);
    }
}
