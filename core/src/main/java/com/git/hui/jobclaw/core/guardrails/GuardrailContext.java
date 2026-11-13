package com.git.hui.jobclaw.core.guardrails;

import com.alibaba.ttl.TransmittableThreadLocal;
import org.springframework.ai.chat.model.ToolContext;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 线程安全持有当轮工具已召回的真实职位 ID 与投递链接白名单上下文
 * AIDEV-NOTE: 供 plugins/job-library 写入白名单、core 输出护栏校验防幻觉链接
 */
public final class GuardrailContext {

    public static final String CTX_KEY_ALLOWED_OC_IDS = "jobclaw.guardrail.allowedOcIds";
    public static final String CTX_KEY_ALLOWED_URLS = "jobclaw.guardrail.allowedUrls";

    private static final TransmittableThreadLocal<WhitelistHolder> HOLDER = new TransmittableThreadLocal<>();

    private GuardrailContext() {
    }

    public static final class WhitelistHolder {
        private final Set<Long> allowedOcIds = ConcurrentHashMap.newKeySet();
        private final Set<String> allowedUrls = ConcurrentHashMap.newKeySet();

        public Set<Long> getAllowedOcIds() {
            return allowedOcIds;
        }

        public Set<String> getAllowedUrls() {
            return allowedUrls;
        }
    }

    public static WhitelistHolder currentOrInit() {
        WhitelistHolder holder = HOLDER.get();
        if (holder == null) {
            holder = new WhitelistHolder();
            HOLDER.set(holder);
        }
        return holder;
    }

    public static void bind(WhitelistHolder holder) {
        if (holder != null) {
            HOLDER.set(holder);
        }
    }

    public static void clear() {
        HOLDER.remove();
    }

    public static void initContextMap(Map<String, Object> mutableContext) {
        if (mutableContext == null) {
            return;
        }
        mutableContext.computeIfAbsent(CTX_KEY_ALLOWED_OC_IDS, k -> ConcurrentHashMap.newKeySet());
        mutableContext.computeIfAbsent(CTX_KEY_ALLOWED_URLS, k -> ConcurrentHashMap.newKeySet());
    }

    public static void recordAllowedJob(Long ocId, String relatedLinks) {
        WhitelistHolder holder = currentOrInit();
        if (ocId != null) {
            holder.getAllowedOcIds().add(ocId);
        }
        addParsedLinks(holder.getAllowedUrls(), relatedLinks);
    }

    @SuppressWarnings("unchecked")
    public static void recordAllowedJob(ToolContext toolContext, Long ocId, String relatedLinks) {
        recordAllowedJob(ocId, relatedLinks);
        if (toolContext == null || toolContext.getContext() == null) {
            return;
        }
        Map<String, Object> ctx = toolContext.getContext();
        Object idsObj = ctx.get(CTX_KEY_ALLOWED_OC_IDS);
        if (idsObj instanceof Set<?> set && ocId != null) {
            ((Set<Long>) set).add(ocId);
        }
        Object urlsObj = ctx.get(CTX_KEY_ALLOWED_URLS);
        if (urlsObj instanceof Set<?> set) {
            addParsedLinks((Set<String>) set, relatedLinks);
        }
    }

    @SuppressWarnings("unchecked")
    public static Set<Long> getAllowedOcIds(Map<String, Object> context) {
        if (context != null && context.get(CTX_KEY_ALLOWED_OC_IDS) instanceof Set<?> set && !set.isEmpty()) {
            return Collections.unmodifiableSet((Set<Long>) set);
        }
        WhitelistHolder holder = HOLDER.get();
        return holder == null ? Set.of() : Collections.unmodifiableSet(holder.getAllowedOcIds());
    }

    @SuppressWarnings("unchecked")
    public static Set<String> getAllowedUrls(Map<String, Object> context) {
        if (context != null && context.get(CTX_KEY_ALLOWED_URLS) instanceof Set<?> set && !set.isEmpty()) {
            return Collections.unmodifiableSet((Set<String>) set);
        }
        WhitelistHolder holder = HOLDER.get();
        return holder == null ? Set.of() : Collections.unmodifiableSet(holder.getAllowedUrls());
    }

    private static void addParsedLinks(Set<String> target, String relatedLinks) {
        if (relatedLinks == null || relatedLinks.isBlank()) {
            return;
        }
        for (String part : relatedLinks.split("[,，;；\\s]+")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                target.add(trimmed);
            }
        }
    }
}
