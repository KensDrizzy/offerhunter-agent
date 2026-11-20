package com.git.hui.jobclaw.core.agent.memory;

import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.memory.archive.SessionSummarizer;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.quota.QuotaGuardMiddleware;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Context Engineering 与 Prefix Cache 前缀对齐 Advisor（Order=10）。
 * <p>
 * 强制将模型输入按稳定度从高到低组装为固定六层结构：
 * <ol>
 *   <li>Layer 1：静态安全与全局运行规则（Static Rules）</li>
 *   <li>Layer 2：Agent 业务角色与工具指令（Role Instructions）</li>
 *   <li>Layer 3：三层用户画像（Info / Identity / Soul）</li>
 *   <li>Layer 4：历史会话压缩摘要（Session Summary）</li>
 *   <li>Layer 5：与当前 Query 强相关的情景记忆（Query-Aware Episodic Memory）</li>
 *   <li>Layer 6：预算裁剪后的最近滑动窗口对话与当前输入（Sliding Window）</li>
 * </ol>
 * 前三层保持稳定前缀顺序，最大化服务商 Prefix Cache 命中率；动态记忆与历史轮次超预算时从旧到新裁剪。
 */
@Slf4j
@Component
public class ContextBudgetAdvisor implements CallAdvisor, StreamAdvisor {

    public static final int DEFAULT_ORDER = 10;

    public static final String CTX_STATIC_RULES = "jobclaw.context.staticRules";
    public static final String CTX_ROLE_INSTRUCTIONS = "jobclaw.context.roleInstructions";
    public static final String CTX_USER_PROFILE = "jobclaw.context.userProfile";
    public static final String CTX_SESSION_SUMMARY = "jobclaw.context.sessionSummary";
    public static final String CTX_EPISODIC_MEMORY = "jobclaw.context.episodicMemory";

    private static final String SUMMARY_MARKER = "[对话摘要]";
    private static final String EPISODIC_MARKER = "以下是关于该用户的历史记忆";

    private final ContextWindowProperties properties;
    private final IIdentityAgent identityAgent;
    private final SessionSummarizer sessionSummarizer;
    private final FileSystemEpisodicMemory episodicMemory;
    private final int order;

    // AIDEV-NOTE: AI-GENERATED 多构造器时显式指定生产装配入口。
    @Autowired
    public ContextBudgetAdvisor(ContextWindowProperties properties,
                                IIdentityAgent identityAgent,
                                SessionSummarizer sessionSummarizer,
                                FileSystemEpisodicMemory episodicMemory) {
        this(properties, identityAgent, sessionSummarizer, episodicMemory, DEFAULT_ORDER);
    }

    public ContextBudgetAdvisor(ContextWindowProperties properties,
                                IIdentityAgent identityAgent,
                                SessionSummarizer sessionSummarizer,
                                FileSystemEpisodicMemory episodicMemory,
                                int order) {
        this.properties = properties != null ? properties : new ContextWindowProperties();
        this.identityAgent = identityAgent;
        this.sessionSummarizer = sessionSummarizer;
        this.episodicMemory = episodicMemory;
        this.order = order;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        ChatClientRequest budgeted = assembleWithBudget(request);
        return chain.nextCall(budgeted);
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        ChatClientRequest budgeted = assembleWithBudget(request);
        return chain.nextStream(budgeted);
    }

    // AI-GENERATED AIDEV-NOTE: 固定六层前缀顺序组装上下文并执行 Token 预算裁剪，保障 Prefix Cache 命中
    public ChatClientRequest assembleWithBudget(ChatClientRequest request) {
        if (request == null || request.prompt() == null || request.prompt().getInstructions() == null) {
            return request;
        }

        List<Message> rawMessages = request.prompt().getInstructions();
        if (rawMessages.isEmpty()) {
            return request;
        }

        Map<String, Object> ctx = request.context() != null ? request.context() : Map.of();
        UserConversationInfo user = QuotaGuardMiddleware.extractUser(request);

        String staticRules = getString(ctx, CTX_STATIC_RULES);
        String roleInstructions = getString(ctx, CTX_ROLE_INSTRUCTIONS);
        String userProfile = getString(ctx, CTX_USER_PROFILE);
        String sessionSummary = getString(ctx, CTX_SESSION_SUMMARY);
        String episodicContext = getString(ctx, CTX_EPISODIC_MEMORY);

        Set<String> otherSystemBlocks = new LinkedHashSet<>();
        List<Message> conversationTurns = new ArrayList<>();
        UserMessage latestUserMessage = null;

        for (Message msg : rawMessages) {
            if (msg instanceof SystemMessage sys) {
                String text = sys.getText() != null ? sys.getText().trim() : "";
                if (text.isEmpty()) {
                    continue;
                }
                if (text.startsWith(SUMMARY_MARKER) || text.contains(SUMMARY_MARKER)) {
                    if (isBlank(sessionSummary)) {
                        sessionSummary = text;
                    }
                } else if (text.startsWith(EPISODIC_MARKER) || text.contains(EPISODIC_MARKER)) {
                    if (isBlank(episodicContext)) {
                        episodicContext = text;
                    }
                } else {
                    otherSystemBlocks.add(text);
                }
            } else {
                conversationTurns.add(msg);
                if (msg instanceof UserMessage um) {
                    latestUserMessage = um;
                }
            }
        }

        // 若未显式传入 CTX_STATIC_RULES，则将首个默认 SystemMessage 归入 Layer 1 静态规则
        if (isBlank(staticRules) && !otherSystemBlocks.isEmpty()) {
            String firstBlock = otherSystemBlocks.iterator().next();
            otherSystemBlocks.remove(firstBlock);
            staticRules = firstBlock;
        }

        // 若未在消息流中携带但启用了组件，按当前用户与最新 Query 补充画像、摘要和情景记忆
        if (user != null && !isBlank(user.jobClawUserId()) && !"system".equalsIgnoreCase(user.channel())) {
            if (isBlank(userProfile) && identityAgent != null) {
                userProfile = identityAgent.buildSystemPrompt(user.jobClawUserId());
            }
            if (isBlank(sessionSummary) && sessionSummarizer != null && properties.isSummaryEnabled()) {
                String rawSum = sessionSummarizer.getSummaryInfo(user);
                if (!isBlank(rawSum)) {
                    sessionSummary = SUMMARY_MARKER + " 以下是之前对话的摘要，请基于此继续对话：" + rawSum;
                }
            }
            if (isBlank(episodicContext) && episodicMemory != null && properties.isEpisodicEnabled() && latestUserMessage != null) {
                episodicContext = episodicMemory.retrieve(user.jobClawUserId(), latestUserMessage);
            }
        }

        int totalBudget = Math.max(512, properties.getMaxTokens());

        // 组装稳定前缀（Layer 1 -> Layer 2 -> Layer 3）
        List<String> systemSections = new ArrayList<>(6);
        if (!isBlank(staticRules)) {
            systemSections.add("<!-- Layer1:StaticRules -->\n" + staticRules.trim());
        }
        if (!isBlank(roleInstructions)) {
            systemSections.add("<!-- Layer2:RoleInstructions -->\n" + roleInstructions.trim());
        }
        for (String block : otherSystemBlocks) {
            if ((isBlank(staticRules) || !block.contains(staticRules.trim()))
                    && (isBlank(roleInstructions) || !block.contains(roleInstructions.trim()))) {
                systemSections.add(block);
            }
        }
        String trimmedUserProfile = userProfile == null ? "" : userProfile.trim();
        if (!trimmedUserProfile.isEmpty() && otherSystemBlocks.stream().noneMatch(b -> b.contains(trimmedUserProfile))) {
            systemSections.add("<!-- Layer3:UserProfile -->\n" + trimmedUserProfile);
        }

        String stablePrefix = String.join("\n\n", systemSections);
        int usedTokens = estimateTokens(stablePrefix);

        // 最新一条用户输入保底预留预算
        int latestUserTokens = latestUserMessage != null ? estimateTokens(latestUserMessage.getText()) : 0;
        int dynamicBudget = Math.max(0, totalBudget - usedTokens - latestUserTokens);

        // Layer 4：会话摘要（控制在动态预算 25% 以内）
        String boundedSummary = trimTextToTokenBudget(sessionSummary, Math.max(64, dynamicBudget / 4));
        if (!isBlank(boundedSummary)) {
            int sumTokens = estimateTokens(boundedSummary);
            if (sumTokens <= dynamicBudget) {
                systemSections.add("<!-- Layer4:SessionSummary -->\n" + boundedSummary.trim());
                dynamicBudget -= sumTokens;
            }
        }

        // Layer 5：查询相关情景记忆（控制在剩余动态预算 30% 以内）
        String boundedEpisodic = trimTextToTokenBudget(episodicContext, Math.max(64, (dynamicBudget * 3) / 10));
        if (!isBlank(boundedEpisodic)) {
            int epTokens = estimateTokens(boundedEpisodic);
            if (epTokens <= dynamicBudget) {
                systemSections.add("<!-- Layer5:EpisodicMemory -->\n" + boundedEpisodic.trim());
                dynamicBudget -= epTokens;
            }
        }

        // Layer 6：滑动窗口历史对话（从最新往旧回溯，保留预算范围内的最近轮次 + 最新一条用户消息）
        List<Message> trimmedTurns = trimConversationWindow(conversationTurns, dynamicBudget + latestUserTokens);

        List<Message> finalMessages = new ArrayList<>(trimmedTurns.size() + 1);
        String finalSystemText = String.join("\n\n", systemSections).trim();
        if (!finalSystemText.isEmpty()) {
            finalMessages.add(new SystemMessage(finalSystemText));
        }
        finalMessages.addAll(trimmedTurns);

        return request.mutate()
                .prompt(request.prompt().mutate().messages(finalMessages).build())
                .build();
    }

    private List<Message> trimConversationWindow(List<Message> turns, int windowTokenBudget) {
        if (turns.isEmpty()) {
            return List.of();
        }
        if (!properties.isTrimEnabled()) {
            return turns;
        }
        int maxMsgCount = Math.max(1, properties.getMaxMessages());
        List<Message> reversedKept = new ArrayList<>();
        int accumulated = 0;

        for (int i = turns.size() - 1; i >= 0; i--) {
            Message msg = turns.get(i);
            int msgTokens = estimateTokens(msg.getText());
            boolean isLatestMessage = (i == turns.size() - 1);
            if (!isLatestMessage && (reversedKept.size() >= maxMsgCount || accumulated + msgTokens > windowTokenBudget)) {
                break;
            }
            reversedKept.add(msg);
            accumulated += msgTokens;
        }

        List<Message> ordered = new ArrayList<>(reversedKept.size());
        for (int i = reversedKept.size() - 1; i >= 0; i--) {
            ordered.add(reversedKept.get(i));
        }
        return ordered;
    }

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fff') {
                cjk++;
            } else {
                other++;
            }
        }
        return cjk + (other + 3) / 4;
    }

    private static String trimTextToTokenBudget(String text, int maxTokens) {
        if (isBlank(text) || maxTokens <= 0) {
            return null;
        }
        if (estimateTokens(text) <= maxTokens) {
            return text;
        }
        int approxCharLimit = Math.min(text.length(), Math.max(16, maxTokens));
        return text.substring(0, approxCharLimit) + "...";
    }

    private static String getString(Map<String, Object> ctx, String key) {
        Object val = ctx.get(key);
        return val instanceof String s ? s : null;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public String getName() {
        return "ContextBudgetAdvisor";
    }

    @Override
    public int getOrder() {
        return this.order;
    }
}
