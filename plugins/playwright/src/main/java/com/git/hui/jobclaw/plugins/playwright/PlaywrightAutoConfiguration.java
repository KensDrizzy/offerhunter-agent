package com.git.hui.jobclaw.plugins.playwright;

import com.git.hui.jobclaw.core.tools.AutoDiscoveredTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnProperty(name = "agent.tools.playwright.enabled", havingValue = "true")
public class PlaywrightAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public UrlSafetyValidator urlSafetyValidator() {
        return new UrlSafetyValidator();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public BrowserContextPool browserContextPool(
            UrlSafetyValidator urlSafetyValidator,
            @Value("${agent.tools.playwright.headless:true}") boolean headless,
            @Value("${agent.tools.playwright.max-concurrency:4}") int maxConcurrency,
            @Value("${agent.tools.playwright.timeout-ms:15000}") long timeoutMs) {
        return new BrowserContextPool(headless, maxConcurrency, timeoutMs, timeoutMs, urlSafetyValidator);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public PlaywrightBrowserTool playwrightBrowserTool(BrowserContextPool browserContextPool) {
        return new PlaywrightBrowserTool(browserContextPool);
    }

    @Bean
    public AutoDiscoveredTool<PlaywrightBrowserTool> autoDiscoveredPlaywrightBrowserTool(PlaywrightBrowserTool playwrightBrowserTool) {
        return new AutoDiscoveredTool<>(playwrightBrowserTool);
    }
}
