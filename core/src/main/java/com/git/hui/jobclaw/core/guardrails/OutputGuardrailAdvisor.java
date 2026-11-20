package com.git.hui.jobclaw.core.guardrails;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 后置输出安全围栏 Advisor（Order=80，紧邻 ReActAdvisor=100 外层）：
 * 核验模型回复中的岗位投递 URL 是否存在于当轮 {@link GuardrailContext} 工具真实召回白名单中，
 * 自动拦截模型虚构死链，并脱敏误输出的密钥片段。
 */
@Slf4j
public class OutputGuardrailAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int DEFAULT_ORDER = 80;
    public static final String BLOCKED_URL_PLACEHOLDER = "[该链接未经职位库真实性核验已拦截]";

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s<>\"'\\]）)】》，。；！`]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern API_KEY_LEAK_PATTERN = Pattern.compile("\\bsk-[A-Za-z0-9_-]{16,}\\b");

    private final GuardrailProperties properties;
    private final int order;

    public OutputGuardrailAdvisor() {
        this(new GuardrailProperties(), DEFAULT_ORDER);
    }

    public OutputGuardrailAdvisor(GuardrailProperties properties) {
        this(properties, DEFAULT_ORDER);
    }

    public OutputGuardrailAdvisor(GuardrailProperties properties, int order) {
        this.properties = properties != null ? properties : new GuardrailProperties();
        this.order = order;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        GuardrailContext.WhitelistHolder capturedHolder = GuardrailContext.currentOrInit();
        ChatClientResponse response = chain.nextCall(request);
        if (!properties.isEnabled() || !properties.isOutputUrlVerificationEnabled()) {
            return response;
        }
        return sanitizeChatClientResponse(response, request != null ? request.context() : null, capturedHolder);
    }

    // AI-GENERATED AIDEV-NOTE: 流式缓冲跨分片 URL 前缀，核验白名单后再向下游发射，阻断虚构链接泄漏
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        GuardrailContext.WhitelistHolder capturedHolder = GuardrailContext.currentOrInit();
        Flux<ChatClientResponse> upstream = chain.nextStream(request);
        if (!properties.isEnabled() || !properties.isOutputUrlVerificationEnabled()) {
            return upstream;
        }

        Map<String, Object> reqCtx = request != null ? request.context() : null;
        StringBuilder pendingText = new StringBuilder();
        AtomicReference<ChatClientResponse> lastTemplateRef = new AtomicReference<>();

        return upstream.concatMap(chunk -> {
            if (chunk == null || chunk.chatResponse() == null || chunk.chatResponse().getResult() == null) {
                return Flux.just(chunk);
            }
            AssistantMessage output = chunk.chatResponse().getResult().getOutput();
            if (output == null) {
                return Flux.just(chunk);
            }
            // 工具调用分片与工具结果合成分片直接透传
            if ((output.getToolCalls() != null && !output.getToolCalls().isEmpty())
                    || Boolean.TRUE.equals(output.getMetadata().get("toolResult"))) {
                return Flux.just(chunk);
            }

            String text = output.getText();
            if (text == null || text.isEmpty()) {
                return Flux.just(chunk);
            }

            lastTemplateRef.set(chunk);
            pendingText.append(text);

            int safeCut = findSafeFlushIndex(pendingText);
            if (safeCut <= 0) {
                return Flux.empty();
            }
            String readyPart = pendingText.substring(0, safeCut);
            pendingText.delete(0, safeCut);
            String sanitized = sanitizeOutput(readyPart, mergeContext(reqCtx, chunk.context()), capturedHolder);
            return Flux.just(replaceChunkText(chunk, sanitized));
        }).concatWith(Flux.defer(() -> {
            if (pendingText.isEmpty()) {
                return Flux.empty();
            }
            String tail = pendingText.toString();
            pendingText.setLength(0);
            ChatClientResponse template = lastTemplateRef.get();
            String sanitized = sanitizeOutput(tail, mergeContext(reqCtx, template != null ? template.context() : null), capturedHolder);
            if (template != null) {
                return Flux.just(replaceChunkText(template, sanitized));
            }
            ChatResponse fallbackResp = new ChatResponse(List.of(new Generation(new AssistantMessage(sanitized))));
            return Flux.just(ChatClientResponse.builder().chatResponse(fallbackResp).context(reqCtx != null ? reqCtx : Map.of()).build());
        }));
    }

    /**
     * 对输出文本中的外部 URL 与敏感凭证进行核验与清洗
     */
    public String sanitizeOutput(String text, Map<String, Object> context) {
        return sanitizeOutput(text, context, null);
    }

    private String sanitizeOutput(String text, Map<String, Object> context, GuardrailContext.WhitelistHolder capturedHolder) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String cleaned = API_KEY_LEAK_PATTERN.matcher(text).replaceAll("sk-***");
        if (!properties.isOutputUrlVerificationEnabled()) {
            return cleaned;
        }

        Set<String> rawAllowed = new HashSet<>(GuardrailContext.getAllowedUrls(context));
        if (capturedHolder != null && capturedHolder.getAllowedUrls() != null) {
            rawAllowed.addAll(capturedHolder.getAllowedUrls());
        }
        Set<String> allowedNormalized = normalizeUrlSet(rawAllowed);
        Matcher matcher = URL_PATTERN.matcher(cleaned);
        StringBuilder sb = null;

        while (matcher.find()) {
            String rawMatch = matcher.group();
            // 剥离尾随右括号或英文句号标点，保留原始尾部符号不吞字
            int trimEnd = rawMatch.length();
            while (trimEnd > 0) {
                char last = rawMatch.charAt(trimEnd - 1);
                if (last == ')' || last == '.' || last == ',' || last == ';' || last == ':') {
                    if (last == ')' && countChar(rawMatch.substring(0, trimEnd), '(') > countChar(rawMatch.substring(0, trimEnd - 1), ')')) {
                        break;
                    }
                    trimEnd--;
                } else {
                    break;
                }
            }
            String candidateUrl = rawMatch.substring(0, trimEnd);
            String trailingPunct = rawMatch.substring(trimEnd);

            if (!isUrlAllowed(candidateUrl, allowedNormalized)) {
                if (sb == null) {
                    sb = new StringBuilder(cleaned.length() + 32);
                }
                log.warn("[OutputGuardrail] Blocked unverified hallucinated URL: {}", candidateUrl);
                matcher.appendReplacement(sb, Matcher.quoteReplacement(BLOCKED_URL_PLACEHOLDER + trailingPunct));
            } else if (sb != null) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(rawMatch));
            }
        }
        if (sb != null) {
            matcher.appendTail(sb);
            return sb.toString();
        }
        return cleaned;
    }

    private ChatClientResponse sanitizeChatClientResponse(ChatClientResponse response,
                                                          Map<String, Object> reqCtx,
                                                          GuardrailContext.WhitelistHolder capturedHolder) {
        if (response == null || response.chatResponse() == null || response.chatResponse().getResults() == null) {
            return response;
        }
        Map<String, Object> mergedCtx = mergeContext(reqCtx, response.context());
        List<Generation> origGens = response.chatResponse().getResults();
        List<Generation> updatedGens = new ArrayList<>(origGens.size());
        boolean modified = false;

        for (Generation gen : origGens) {
            AssistantMessage msg = gen.getOutput();
            if (msg != null && (msg.getToolCalls() == null || msg.getToolCalls().isEmpty())
                    && !Boolean.TRUE.equals(msg.getMetadata().get("toolResult"))
                    && msg.getText() != null && !msg.getText().isEmpty()) {
                String cleanText = sanitizeOutput(msg.getText(), mergedCtx, capturedHolder);
                if (!cleanText.equals(msg.getText())) {
                    AssistantMessage cleanMsg = AssistantMessage.builder()
                            .content(cleanText)
                            .properties(msg.getMetadata())
                            .toolCalls(msg.getToolCalls() != null ? msg.getToolCalls() : List.of())
                            .media(msg.getMedia() != null ? msg.getMedia() : List.of())
                            .build();
                    updatedGens.add(new Generation(cleanMsg, gen.getMetadata()));
                    modified = true;
                    continue;
                }
            }
            updatedGens.add(gen);
        }

        if (!modified) {
            return response;
        }
        ChatResponse updatedChatResp = ChatResponse.builder()
                .from(response.chatResponse())
                .generations(updatedGens)
                .build();
        return response.mutate().chatResponse(updatedChatResp).build();
    }

    private static ChatClientResponse replaceChunkText(ChatClientResponse chunk, String sanitizedText) {
        Generation origGen = chunk.chatResponse().getResult();
        AssistantMessage origMsg = origGen.getOutput();
        if (sanitizedText.equals(origMsg.getText())) {
            return chunk;
        }
        AssistantMessage cleanMsg = AssistantMessage.builder()
                .content(sanitizedText)
                .properties(origMsg.getMetadata())
                .toolCalls(origMsg.getToolCalls() != null ? origMsg.getToolCalls() : List.of())
                .media(origMsg.getMedia() != null ? origMsg.getMedia() : List.of())
                .build();
        ChatResponse updated = ChatResponse.builder()
                .from(chunk.chatResponse())
                .generations(List.of(new Generation(cleanMsg, origGen.getMetadata())))
                .build();
        return chunk.mutate().chatResponse(updated).build();
    }

    /**
     * 计算流式缓冲区中可安全立即发射的下标：
     * - 若缓冲区末尾正在拼写 "http..." 且尚未遇到空白或闭合符，则暂留该尾部片段等待后续分片补全再校验
     */
    private static int findSafeFlushIndex(StringBuilder buf) {
        int len = buf.length();
        // 检查末尾是否可能是尚未拼完的 "http://" / "https://" 前缀（如 "h", "ht", "htt", "http", "https", "https:", "https:/"）
        String[] prefixes = {"https://", "http://"};
        for (int pLen = Math.min(7, len); pLen >= 1; pLen--) {
            String tail = buf.substring(len - pLen).toLowerCase();
            for (String p : prefixes) {
                if (p.startsWith(tail)) {
                    return len - pLen;
                }
            }
        }
        // 检查最后一个 http:// 或 https:// 是否尚未遇到结束边界符
        int lastHttp = Math.max(buf.lastIndexOf("http://"), buf.lastIndexOf("https://"));
        if (lastHttp >= 0) {
            boolean terminated = false;
            for (int i = lastHttp; i < len; i++) {
                char c = buf.charAt(i);
                if (Character.isWhitespace(c) || c == ')' || c == ']' || c == '>' || c == '"'
                        || c == '\'' || c == '，' || c == '。' || c == '；' || c == '）') {
                    terminated = true;
                }
            }
            if (!terminated) {
                return lastHttp;
            }
        }
        return len;
    }

    private static boolean isUrlAllowed(String candidateUrl, Set<String> allowedNormalized) {
        if (candidateUrl == null || candidateUrl.isBlank()) {
            return true;
        }
        String norm = normalizeUrl(candidateUrl);
        return allowedNormalized.contains(norm);
    }

    private static Set<String> normalizeUrlSet(Set<String> rawUrls) {
        if (rawUrls == null || rawUrls.isEmpty()) {
            return Set.of();
        }
        Set<String> set = new HashSet<>(rawUrls.size());
        for (String u : rawUrls) {
            if (u != null && !u.isBlank()) {
                set.add(normalizeUrl(u));
            }
        }
        return set;
    }

    private static String normalizeUrl(String url) {
        String s = url.trim();
        while (s.endsWith("/") && s.length() > "https://a".length()) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static int countChar(String s, char target) {
        int c = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == target) {
                c++;
            }
        }
        return c;
    }

    private static Map<String, Object> mergeContext(Map<String, Object> first, Map<String, Object> second) {
        if (second != null && !second.isEmpty()) {
            return second;
        }
        return first;
    }

    @Override
    public String getName() {
        return "OutputGuardrailAdvisor";
    }

    @Override
    public int getOrder() {
        return this.order;
    }
}
