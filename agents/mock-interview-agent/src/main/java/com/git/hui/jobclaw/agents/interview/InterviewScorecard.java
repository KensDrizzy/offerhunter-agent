package com.git.hui.jobclaw.agents.interview;

import java.util.List;

/**
 * 模拟面试四维综合评分卡。
 *
 * // AI-GENERATED AIDEV-NOTE: 汇总四维得分、亮点与薄弱项并输出结构化面评。
 */
public record InterviewScorecard(
        Long ocId,
        String targetPosition,
        int principleScore,
        int projectDepthScore,
        int scenarioDesignScore,
        int communicationScore,
        int overallScore,
        List<String> strengths,
        List<String> weaknesses,
        String reviewAdvice
) {

    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("### 模拟面试综合评分卡：").append(targetPosition == null ? "目标技术岗" : targetPosition);
        if (ocId != null && ocId > 0) {
            sb.append("（岗位ID: ").append(ocId).append("）");
        }
        sb.append("\n");
        sb.append("- **综合总评**：").append(overallScore).append(" / 100\n");
        sb.append("- **维度得分**：\n");
        sb.append("  - 技术原理深度：").append(principleScore).append(" / 100\n");
        sb.append("  - 项目实战深挖：").append(projectDepthScore).append(" / 100\n");
        sb.append("  - 复杂场景设计：").append(scenarioDesignScore).append(" / 100\n");
        sb.append("  - 逻辑表达条理：").append(communicationScore).append(" / 100\n");
        sb.append("- **表现亮点**：")
                .append(strengths == null || strengths.isEmpty() ? "基础沟通顺畅" : String.join("；", strengths))
                .append("\n");
        sb.append("- **待补强薄弱点（已沉淀至个人记忆）**：\n");
        if (weaknesses == null || weaknesses.isEmpty()) {
            sb.append("  - 暂无明显知识盲区\n");
        } else {
            for (String w : weaknesses) {
                sb.append("  - ").append(w).append("\n");
            }
        }
        sb.append("- **复盘改进建议**：").append(reviewAdvice == null ? "" : reviewAdvice).append("\n");
        return sb.toString();
    }
}
