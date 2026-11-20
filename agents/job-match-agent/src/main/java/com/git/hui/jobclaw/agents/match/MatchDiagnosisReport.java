package com.git.hui.jobclaw.agents.match;

import java.util.List;

/**
 * 人岗多维匹配与简历差距结构化诊断报告。
 *
 * // AI-GENERATED AIDEV-NOTE: 封装硬门槛、技能重合度、证据缺口与简历优化建议。
 */
public record MatchDiagnosisReport(
        Long ocId,
        String companyName,
        String position,
        HardThresholdResult hardThreshold,
        int overallScore,
        List<String> matchedSkills,
        List<String> missingSkills,
        List<String> evidenceGaps,
        List<String> resumeOptimizationTips,
        String deliveryAdvice
) {

    public record HardThresholdResult(
            boolean passed,
            String educationRequirement,
            String candidateEducation,
            String experienceRequirement,
            String locationRequirement,
            List<String> blockReasons
    ) {
    }

    public String toMarkdownSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append("### 岗位匹配度诊断报告：")
                .append(nullToDash(companyName)).append(" - ").append(nullToDash(position))
                .append("（岗位ID: ").append(ocId).append("）\n");
        sb.append("- **综合匹配得分**：").append(overallScore).append(" / 100\n");
        sb.append("- **硬门槛核验**：").append(hardThreshold.passed() ? "通过" : "存在硬性门槛风险");
        if (!hardThreshold.blockReasons().isEmpty()) {
            sb.append("（").append(String.join("；", hardThreshold.blockReasons())).append("）");
        }
        sb.append("\n");
        sb.append("  - 岗位学历/经验/城市要求：")
                .append(nullToDash(hardThreshold.educationRequirement())).append(" / ")
                .append(nullToDash(hardThreshold.experienceRequirement())).append(" / ")
                .append(nullToDash(hardThreshold.locationRequirement())).append("\n");
        sb.append("- **已命中核心技能**：")
                .append(matchedSkills.isEmpty() ? "暂无明确命中项" : String.join("、", matchedSkills)).append("\n");
        sb.append("- **待补齐技能缺口**：")
                .append(missingSkills.isEmpty() ? "核心技能基本覆盖" : String.join("、", missingSkills)).append("\n");
        sb.append("- **项目证据缺口**：\n");
        for (String gap : evidenceGaps) {
            sb.append("  - ").append(gap).append("\n");
        }
        sb.append("- **简历针对性改写建议**：\n");
        for (String tip : resumeOptimizationTips) {
            sb.append("  - ").append(tip).append("\n");
        }
        sb.append("- **投递建议**：").append(deliveryAdvice).append("\n");
        return sb.toString();
    }

    public String compactGapSummary() {
        String missing = missingSkills.isEmpty() ? "核心技能已覆盖" : "缺口技能:" + String.join("/", missingSkills);
        String gap = evidenceGaps.isEmpty() ? "" : "；证据待补强:" + evidenceGaps.getFirst();
        String summary = missing + gap;
        return summary.length() > 200 ? summary.substring(0, 200) : summary;
    }

    private static String nullToDash(String text) {
        return text == null || text.isBlank() ? "不限" : text.trim();
    }
}
