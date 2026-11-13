package com.git.hui.jobclaw.core.quota;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 配额管理自动装配：当应用层未注入持久化 QuotaManager（如 JpaQuotaManager）时，默认回退到进程内实现
 */
@Configuration
@EnableConfigurationProperties(QuotaProperties.class)
public class QuotaConfiguration {

    @Bean
    @ConditionalOnMissingBean(QuotaManager.class)
    public QuotaManager inMemoryQuotaManager(QuotaProperties properties) {
        return new InMemoryQuotaManager(properties);
    }
}
