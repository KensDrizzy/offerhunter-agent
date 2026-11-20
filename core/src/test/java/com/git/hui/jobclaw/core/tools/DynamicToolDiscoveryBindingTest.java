package com.git.hui.jobclaw.core.tools;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class DynamicToolDiscoveryBindingTest {
    @Test
    void bindsConfiguredValuesAndKeepsDefaultsWithCompatibilityConstructor() {
        new ApplicationContextRunner().withUserConfiguration(PropertiesConfig.class)
                .withPropertyValues("agent.tools.dynamic-discovery.max-results=3",
                        "agent.tools.dynamic-discovery.candidate-threshold=12")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(DynamicToolDiscoveryProperties.class);
                    assertThat(properties.maxResults()).isEqualTo(3);
                    assertThat(properties.candidateThreshold()).isEqualTo(12);
                    assertThat(properties.enabled()).isTrue();
                    assertThat(properties.luceneMinScoreThreshold()).isEqualTo(0.25f);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(DynamicToolDiscoveryProperties.class)
    static class PropertiesConfig {
    }
}
