package com.git.hui.jobclaw.core.tools;

import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.tool.search.ToolReference;
import org.springaicommunity.tool.search.ToolSearchRequest;
import org.springaicommunity.tool.search.ToolSearchResponse;
import org.springaicommunity.tool.search.ToolSearcher;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基于 Lucene ToolSearcher 的前置动态工具裁剪 Advisor（Order=50，位于 ReActAdvisor=100 之前）。
 * 当候选工具数超过阈值（默认 8）时，按当前用户查询检索 Top-K 相关工具并替换 ToolCallingChatOptions，
 * 由下游 ReActAdvisor 统一驱动单重工具执行循环，彻底规避双循环冲突与全量 Schema Token 膨胀。
 */
@Slf4j
public class LuceneDynamicToolAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int DEFAULT_ORDER = 50;

    private final ToolSearcher toolSearcher;
    private final DynamicToolDiscoveryProperties properties;
    private final ToolAccessPolicy toolAccessPolicy;
    private final int order;
    private final Set<String> indexedSignatures = ConcurrentHashMap.newKeySet();

    public LuceneDynamicToolAdvisor(ToolSearcher toolSearcher,
                                    DynamicToolDiscoveryProperties properties,
                                    ToolAccessPolicy toolAccessPolicy) {
        this(toolSearcher, properties, toolAccessPolicy, DEFAULT_ORDER);
    }

    public LuceneDynamicToolAdvisor(ToolSearcher toolSearcher,
                                    DynamicToolDiscoveryProperties properties,
                                    ToolAccessPolicy toolAccessPolicy,
                                    int order) {
        this.toolSearcher = toolSearcher;
        this.properties = properties != null ? properties : new DynamicToolDiscoveryProperties(true, 6, 0.25f, 8);
        this.toolAccessPolicy = toolAccessPolicy;
        this.order = order;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientRequest pruned = pruneToolsIfNeeded(request);
        return chain.nextCall(pruned);
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        ChatClientRequest pruned = pruneToolsIfNeeded(request);
        return chain.nextStream(pruned);
    }

    // AI-GENERATED AIDEV-NOTE: 候选工具超阈值时通过 Lucene 检索 Top-K 裁剪 Schema，规避双循环冲突
    public ChatClientRequest pruneToolsIfNeeded(ChatClientRequest request) {
        if (request == null || request.prompt() == null) {
            return request;
        }
        ChatOptions options = request.prompt().getOptions();
        if (!(options instanceof ToolCallingChatOptions tcOptions)) {
            return request;
        }
        List<ToolCallback> rawCallbacks = tcOptions.getToolCallbacks();
        if (rawCallbacks == null || rawCallbacks.isEmpty()) {
            return request;
        }

        // 1. 先执行角色与高危工具安全过滤
        List<ToolCallback> candidates = toolAccessPolicy != null
                ? toolAccessPolicy.filterCallbacks(rawCallbacks, toolAccessPolicy.resolveCurrentRole())
                : new ArrayList<>(rawCallbacks);

        boolean securityFiltered = candidates.size() != rawCallbacks.size();
        int threshold = properties.candidateThreshold() != null ? properties.candidateThreshold() : 8;
        int maxResults = properties.maxResults() != null ? properties.maxResults() : 6;

        if (!Boolean.TRUE.equals(properties.enabled()) || toolSearcher == null || candidates.size() <= threshold) {
            if (!securityFiltered) {
                return request;
            }
            return rebuildRequestWithTools(request, tcOptions, candidates);
        }

        String userQuery = extractLatestUserQuery(request.prompt().getInstructions());
        if (userQuery == null || userQuery.isBlank()) {
            List<ToolCallback> fallback = candidates.subList(0, Math.min(maxResults, candidates.size()));
            return rebuildRequestWithTools(request, tcOptions, fallback);
        }

        Map<String, ToolCallback> byName = new LinkedHashMap<>();
        for (ToolCallback cb : candidates) {
            ToolDefinition def = cb.getToolDefinition();
            if (def != null && def.name() != null) {
                byName.putIfAbsent(def.name(), cb);
            }
        }

        String sessionId = ensureIndexed(byName);
        List<ToolCallback> selected = new ArrayList<>();
        try {
            ToolSearchResponse searchRes = toolSearcher.search(
                    new ToolSearchRequest(sessionId, userQuery, maxResults, null)
            );
            if (searchRes != null && searchRes.toolReferences() != null) {
                for (ToolReference ref : searchRes.toolReferences()) {
                    if (ref != null && ref.toolName() != null) {
                        ToolCallback matched = byName.get(ref.toolName());
                        if (matched != null && !selected.contains(matched)) {
                            selected.add(matched);
                            if (selected.size() >= maxResults) {
                                break;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[LuceneDynamicToolAdvisor] Lucene search failed, falling back to lexical overlap", e);
        }

        // 若中文短查询在 Lucene StandardAnalyzer 下命中不足，补充字符二元组重合度排序保底
        if (selected.size() < Math.min(maxResults, byName.size())) {
            List<ToolCallback> lexicalRanked = rankByLexicalOverlap(byName.values(), userQuery);
            for (ToolCallback cb : lexicalRanked) {
                if (!selected.contains(cb)) {
                    selected.add(cb);
                    if (selected.size() >= maxResults) {
                        break;
                    }
                }
            }
        }

        log.debug("[LuceneDynamicToolAdvisor] Pruned tools from {} -> {} for query '{}'",
                candidates.size(), selected.size(),
                userQuery.length() > 40 ? userQuery.substring(0, 40) + "..." : userQuery);
        return rebuildRequestWithTools(request, tcOptions, selected);
    }

    private String ensureIndexed(Map<String, ToolCallback> byName) {
        String signature = "sig-" + Integer.toHexString(new ArrayList<>(byName.keySet()).hashCode()) + "-" + byName.size();
        if (indexedSignatures.add(signature)) {
            for (ToolCallback cb : byName.values()) {
                ToolDefinition def = cb.getToolDefinition();
                String summary = (def.name() + " " + (def.description() != null ? def.description() : "")).trim();
                toolSearcher.indexTool(signature, ToolReference.builder()
                        .toolName(def.name())
                        .summary(summary)
                        .build());
            }
        }
        return signature;
    }

    private static List<ToolCallback> rankByLexicalOverlap(Iterable<ToolCallback> callbacks, String query) {
        Set<String> queryTokens = tokenizeQuery(query);
        record Scored(ToolCallback callback, int score) {
        }
        List<Scored> scoredList = new ArrayList<>();
        for (ToolCallback cb : callbacks) {
            ToolDefinition def = cb.getToolDefinition();
            String text = ((def.name() != null ? def.name() : "") + " "
                    + (def.description() != null ? def.description() : "")).toLowerCase(Locale.ROOT);
            int score = 0;
            for (String token : queryTokens) {
                if (text.contains(token)) {
                    score += token.length() >= 2 ? 2 : 1;
                }
            }
            scoredList.add(new Scored(cb, score));
        }
        scoredList.sort(Comparator.comparingInt(Scored::score).reversed());
        return scoredList.stream().map(Scored::callback).toList();
    }

    private static Set<String> tokenizeQuery(String query) {
        Set<String> tokens = new HashSet<>();
        String lower = query.toLowerCase(Locale.ROOT);
        // 中文二元组 + 单字，英文数字按词切分
        StringBuilder cjkRun = new StringBuilder();
        StringBuilder wordRun = new StringBuilder();
        for (int i = 0; i < lower.length(); i++) {
            char ch = lower.charAt(i);
            if (ch >= '\u4e00' && ch <= '\u9fa5') {
                if (wordRun.length() >= 2) {
                    tokens.add(wordRun.toString());
                }
                wordRun.setLength(0);
                cjkRun.append(ch);
            } else if (Character.isLetterOrDigit(ch)) {
                flushCjkBigrams(cjkRun, tokens);
                wordRun.append(ch);
            } else {
                flushCjkBigrams(cjkRun, tokens);
                if (wordRun.length() >= 2) {
                    tokens.add(wordRun.toString());
                }
                wordRun.setLength(0);
            }
        }
        flushCjkBigrams(cjkRun, tokens);
        if (wordRun.length() >= 2) {
            tokens.add(wordRun.toString());
        }
        return tokens;
    }

    private static void flushCjkBigrams(StringBuilder cjkRun, Set<String> tokens) {
        if (cjkRun.isEmpty()) {
            return;
        }
        if (cjkRun.length() == 1) {
            tokens.add(cjkRun.toString());
        } else {
            for (int i = 0; i < cjkRun.length() - 1; i++) {
                tokens.add(cjkRun.substring(i, i + 2));
            }
        }
        cjkRun.setLength(0);
    }

    private static String extractLatestUserQuery(List<Message> instructions) {
        if (instructions == null) {
            return null;
        }
        for (int i = instructions.size() - 1; i >= 0; i--) {
            Message m = instructions.get(i);
            if (m instanceof UserMessage && m.getText() != null && !m.getText().isBlank()) {
                return m.getText();
            }
        }
        return null;
    }

    private static ChatClientRequest rebuildRequestWithTools(ChatClientRequest request,
                                                             ToolCallingChatOptions tcOptions,
                                                             List<ToolCallback> selectedTools) {
        ToolCallingChatOptions copied = tcOptions.copy();
        copied.setToolCallbacks(new ArrayList<>(selectedTools));
        return request.mutate()
                .prompt(request.prompt().mutate().chatOptions(copied).build())
                .build();
    }

    @Override
    public String getName() {
        return "LuceneDynamicToolAdvisor";
    }

    @Override
    public int getOrder() {
        return this.order;
    }
}
