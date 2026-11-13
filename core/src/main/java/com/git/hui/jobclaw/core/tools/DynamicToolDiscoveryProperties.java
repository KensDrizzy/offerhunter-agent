package com.git.hui.jobclaw.core.tools;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "agent.tools.dynamic-discovery")
public record DynamicToolDiscoveryProperties(
        Boolean enabled,
        Integer maxResults,
        Float luceneMinScoreThreshold,
        Integer candidateThreshold
) {

    public DynamicToolDiscoveryProperties {
        if (enabled == null) enabled = true;
        if (maxResults == null) maxResults = 6;
        if (luceneMinScoreThreshold == null) luceneMinScoreThreshold = 0.25f;
        if (candidateThreshold == null) candidateThreshold = 8;
    }

    public DynamicToolDiscoveryProperties(Boolean enabled, Integer maxResults, Float luceneMinScoreThreshold) {
        this(enabled, maxResults, luceneMinScoreThreshold, 8);
    }
}
