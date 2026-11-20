package com.git.hui.jobclaw.provider.gemini;

import com.git.hui.jobclaw.core.providers.ModelProvider;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityPredicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Gemini 模型提供者自动装配配置。
 */
@AutoConfiguration
public class GeminiProviderConfiguration {

    @Bean
    public ModelProvider geminiModelProvider(ObjectProvider<ToolCallingManager> toolCallingManager,
                                             ObjectProvider<ObservationRegistry> observationRegistry,
                                             ObjectProvider<ToolExecutionEligibilityPredicate> geminiToolExecutionEligibilityPredicate) {
        return new GeminiModelProvider(
                toolCallingManager,
                observationRegistry,
                geminiToolExecutionEligibilityPredicate
        );
    }
}
