package com.git.hui.jobclaw.core.tools;

import org.springaicommunity.tool.search.ToolSearcher;
import org.springaicommunity.tool.searcher.LuceneToolSearcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 基于 Lucene 的动态工具发现与前置 Top-K 裁剪配置（与 ReActAdvisor 单循环协同）
 *
 * @author YiHui
 * @date 2026/4/24
 */
@Configuration
@EnableConfigurationProperties(DynamicToolDiscoveryProperties.class)
@ConditionalOnProperty(name = "agent.tools.dynamic-discovery.enabled", havingValue = "true", matchIfMissing = true)
public class DynamicToolDiscoveryConfiguration {

    @Bean
    @ConditionalOnMissingBean(ToolSearcher.class)
    public ToolSearcher toolSearcher(DynamicToolDiscoveryProperties properties) {
        return new LuceneToolSearcher(properties.luceneMinScoreThreshold());
    }

    @Bean
    @ConditionalOnMissingBean(LuceneDynamicToolAdvisor.class)
    public LuceneDynamicToolAdvisor luceneDynamicToolAdvisor(ToolSearcher toolSearcher,
                                                             DynamicToolDiscoveryProperties properties,
                                                             ToolAccessPolicy toolAccessPolicy) {
        return new LuceneDynamicToolAdvisor(toolSearcher, properties, toolAccessPolicy);
    }
}
