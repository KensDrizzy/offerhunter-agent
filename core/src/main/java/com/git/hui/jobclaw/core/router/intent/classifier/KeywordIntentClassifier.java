package com.git.hui.jobclaw.core.router.intent.classifier;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.cli.SystemCommandDispatcher;
import com.git.hui.jobclaw.core.router.intent.IntentClassifier;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 基于关键词的意图分类器
 *
 * AIDEV-NOTE: 适用于明确业务场景，响应快，成本低
 * 支持配置化扩展
 *
 * @author YiHui
 * @date 2026/4/17
 */
@Slf4j
@Component
public class KeywordIntentClassifier implements IntentClassifier {

    private final SystemCommandDispatcher commandDispatcher;

    // 意图类型 -> 关键词列表（使用固定顺序 LinkedHashMap 保障同分裁决确定性）
    private static final Map<PresetAgentIntro, List<KeywordEntry>> KEYWORDS;

    static {
        Map<PresetAgentIntro, List<KeywordEntry>> map = new LinkedHashMap<>();
        map.put(PresetAgentIntro.MOCK_INTERVIEW, List.of(
                new KeywordEntry("模拟面试", 1.0),
                new KeywordEntry("模拟面评", 1.0),
                new KeywordEntry("面试追问", 1.0),
                new KeywordEntry("深挖追问", 0.95),
                new KeywordEntry("技术面模拟", 1.0),
                new KeywordEntry("压力面", 0.95),
                new KeywordEntry("面我", 0.95),
                new KeywordEntry("当面试官", 0.95),
                new KeywordEntry("八股抽查", 0.9)
        ));
        map.put(PresetAgentIntro.JOB_MATCH, List.of(
                new KeywordEntry("岗位匹配度诊断", 1.0),
                new KeywordEntry("岗位匹配度", 1.0),
                new KeywordEntry("人岗匹配", 1.0),
                new KeywordEntry("匹配度", 1.0),
                new KeywordEntry("差距诊断", 1.0),
                new KeywordEntry("匹配评分", 1.0),
                new KeywordEntry("简历诊断", 0.95),
                new KeywordEntry("差距分析", 0.95),
                new KeywordEntry("差距在哪", 0.95),
                new KeywordEntry("能力短板", 0.95),
                new KeywordEntry("诊断一下", 0.9),
                new KeywordEntry("简历匹配", 0.95),
                new KeywordEntry("适合投这个", 0.95)
        ));
        map.put(PresetAgentIntro.COLLECT, List.of(
                new KeywordEntry("爬取", 1.0),
                new KeywordEntry("抓取", 1.0),
                new KeywordEntry("提取职位", 1.0),
                new KeywordEntry("提取到草稿", 0.95),
                new KeywordEntry("采集录入", 1.0),
                new KeywordEntry("录入岗位", 1.0),
                new KeywordEntry("采集岗位", 1.0),
                new KeywordEntry("解析招聘", 0.95),
                new KeywordEntry("录入招聘", 0.95),
                new KeywordEntry("岗位信息", 0.85)
        ));
        map.put(PresetAgentIntro.RECOMMEND, List.of(
                new KeywordEntry("求推荐", 1.0),
                new KeywordEntry("工作推荐", 1.0),
                new KeywordEntry("岗位推荐", 1.0),
                new KeywordEntry("职位推荐", 1.0),
                new KeywordEntry("推荐", 0.95),
                new KeywordEntry("适合我的职位", 0.95),
                new KeywordEntry("适合我的岗位", 0.95),
                new KeywordEntry("帮我找", 0.9),
                new KeywordEntry("帮我看看", 0.85),
                new KeywordEntry("有什么岗位", 0.85),
                new KeywordEntry("有什么工作", 0.85)
        ));
        map.put(PresetAgentIntro.SUBSCRIBE, List.of(
                new KeywordEntry("订阅", 1.0),
                new KeywordEntry("定时推送", 1.0),
                new KeywordEntry("每天推送", 0.95),
                new KeywordEntry("上新提醒", 0.95),
                new KeywordEntry("通知", 0.8),
                new KeywordEntry("提醒", 0.8),
                new KeywordEntry("推送", 0.75)
        ));
        map.put(PresetAgentIntro.QUERY, List.of(
                new KeywordEntry("投递记录", 1.0),
                new KeywordEntry("面试状态", 1.0),
                new KeywordEntry("投递进度", 1.0),
                new KeywordEntry("面试进度", 1.0),
                new KeywordEntry("查询", 0.9),
                new KeywordEntry("查看进度", 0.9),
                new KeywordEntry("进度", 0.75),
                new KeywordEntry("状态", 0.7)
        ));
        map.put(PresetAgentIntro.PROFILE, List.of(
                new KeywordEntry("个人画像", 1.0),
                new KeywordEntry("求职偏好", 1.0),
                new KeywordEntry("修改偏好", 0.95),
                new KeywordEntry("偏好", 0.9),
                new KeywordEntry("修改信息", 0.85),
                new KeywordEntry("更新画像", 0.95),
                new KeywordEntry("设置", 0.75)
        ));
        KEYWORDS = Map.copyOf(map);
    }

    // 命令词映射
    private static final Map<String, PresetAgentIntro> COMMANDS = Map.of(
            "/collect", PresetAgentIntro.COLLECT,
            "/recommend", PresetAgentIntro.RECOMMEND,
            "/match", PresetAgentIntro.JOB_MATCH,
            "/interview", PresetAgentIntro.MOCK_INTERVIEW,
            "/subscribe", PresetAgentIntro.SUBSCRIBE,
            "/query", PresetAgentIntro.QUERY,
            "/profile", PresetAgentIntro.PROFILE
    );


    public KeywordIntentClassifier(SystemCommandDispatcher commandDispatcher) {
        this.commandDispatcher = commandDispatcher;
    }

    @Override
    public IntentClassificationRes classify(UserConversationInfo userConversationInfo, String message, List<String> conversationHistory) {
        if (message == null || message.isBlank()) {
            return IntentClassificationRes.unknown("空消息");
        }

        String normalized = message.toLowerCase().trim();

        // 1. 先检查系统命令CLI - 使用统一的命令调度器
        Optional<PresetAgentIntro> commandIntent = commandDispatcher.recognizeIntent(message);
        if (commandIntent.isPresent()) {
            return IntentClassificationRes.highConfidence(
                    commandIntent.get(),
                    "命令匹配");
        }

        // 2. 再检查预设的业务场景
        for (Map.Entry<String, PresetAgentIntro> entry : COMMANDS.entrySet()) {
            if (normalized.startsWith(entry.getKey())) {
                return IntentClassificationRes.highConfidence(
                        entry.getValue(),
                        "命令匹配: " + entry.getKey());
            }
        }

        // 3. 关键词匹配
        double maxScore = 0.0;
        PresetAgentIntro bestType = PresetAgentIntro.UNKNOWN;
        String matchedKeyword = "";

        for (Map.Entry<PresetAgentIntro, List<KeywordEntry>> entry : KEYWORDS.entrySet()) {
            PresetAgentIntro type = entry.getKey();
            List<KeywordEntry> keywords = entry.getValue();

            for (KeywordEntry kw : keywords) {
                if (normalized.contains(kw.keyword())) {
                    double score = kw.weight();
                    if (score > maxScore) {
                        maxScore = score;
                        bestType = type;
                        matchedKeyword = kw.keyword();
                    }
                }
            }
        }

        // 3. 根据置信度返回结果
        if (maxScore >= 0.9) {
            return IntentClassificationRes.highConfidence(bestType,
                    "关键词匹配: " + matchedKeyword);
        } else if (maxScore >= 0.7) {
            return new IntentClassificationRes(bestType, maxScore,
                    "关键词匹配: " + matchedKeyword);
        } else if (maxScore >= 0.5) {
            return new IntentClassificationRes(bestType, maxScore,
                    "关键词匹配(低置信): " + matchedKeyword);
        }

        // 4. 检查对话历史上下文
        if (conversationHistory != null && !conversationHistory.isEmpty()) {
            // AIDEV-NOTE: 可以根据最近几轮对话来推断意图
            // 这里简化处理，返回UNKNOWN让后续的LLM分类器处理
        }

        return IntentClassificationRes.unknown("未匹配到关键词");
    }

    /**
     * 关键词条目
     *
     * @param keyword 关键词
     * @param weight 权重 0-1
     */
    private record KeywordEntry(String keyword, double weight) {
    }
}