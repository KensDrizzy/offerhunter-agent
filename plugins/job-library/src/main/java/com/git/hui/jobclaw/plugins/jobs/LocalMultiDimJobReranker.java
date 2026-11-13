package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.models.OcJobInfo;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 默认本地多维职位精排实现。
 * 结合 RRF 基础得分、核心岗位与技能标签重合度、薪资及链接信息完整度、发布时效性综合排序。
 *
 * // AI-GENERATED AIDEV-NOTE: 综合 RRF 分、技能岗位重合率、薪资完整度与时效衰减执行本地精排
 */
public class LocalMultiDimJobReranker implements JobReranker {

    private final CjkBigramAnalyzer analyzer = new CjkBigramAnalyzer();

    @Override
    public List<ScoredJob> rerank(JobSearchQuery query, List<ScoredJob> candidates, int topN) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        int limit = topN > 0 ? topN : 10;
        double maxRrf = candidates.stream()
                .mapToDouble(ScoredJob::rrfScore)
                .max()
                .orElse(1.0d);
        if (maxRrf <= 0.0d) {
            maxRrf = 1.0d;
        }

        Set<String> focusKeywords = extractFocusKeywords(query);
        List<ScoredJob> reranked = new ArrayList<>(candidates.size());

        for (ScoredJob candidate : candidates) {
            OcJobInfo job = candidate.job();
            double normRrf = candidate.rrfScore() / maxRrf;
            double skillOverlap = computeSkillAndTitleOverlap(job, focusKeywords);
            double completeness = computeCompleteness(job, query);
            double freshness = computeFreshness(job);

            double finalScore = 0.40d * normRrf
                    + 0.38d * skillOverlap
                    + 0.12d * completeness
                    + 0.10d * freshness;

            if (isExpiredProgress(job)) {
                finalScore *= 0.35d;
            }

            String breakdown = String.format(Locale.ROOT,
                    "rrf=%.3f,skill=%.3f,comp=%.3f,fresh=%.3f",
                    normRrf, skillOverlap, completeness, freshness);
            reranked.add(candidate.withFinalScore(finalScore, breakdown));
        }

        reranked.sort(Comparator.comparingDouble(ScoredJob::finalScore).reversed()
                .thenComparing(Comparator.comparingDouble(ScoredJob::rrfScore).reversed()));
        return reranked.size() > limit ? List.copyOf(reranked.subList(0, limit)) : reranked;
    }

    private Set<String> extractFocusKeywords(JobSearchQuery query) {
        Set<String> keywords = new LinkedHashSet<>();
        if (query == null) {
            return keywords;
        }
        for (String skill : query.techSkills()) {
            addSplitKeywords(keywords, skill);
        }
        for (String pos : query.positions()) {
            addSplitKeywords(keywords, pos);
        }
        if (query.queryText() != null && !query.queryText().isBlank()) {
            addSplitKeywords(keywords, query.queryText());
            keywords.addAll(analyzer.tokenize("query", query.queryText()));
        }
        return keywords;
    }

    private void addSplitKeywords(Set<String> target, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        for (String part : text.split("[,，/、;；\\s]+")) {
            String trimmed = part.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) {
                target.add(trimmed);
            }
        }
    }

    private double computeSkillAndTitleOverlap(OcJobInfo job, Set<String> focusKeywords) {
        if (focusKeywords.isEmpty()) {
            return 0.5d;
        }
        String posAndTags = (safe(job.getPosition()) + " " + safe(job.getTechTags()) + " " + safe(job.getCompanyName())).toLowerCase(Locale.ROOT);
        String announcement = (safe(job.getJobAnnouncement()) + " " + safe(job.getRemarks()) + " " + safe(job.getCompanyType()) + " " + safe(job.getJobLocation())).toLowerCase(Locale.ROOT);

        double weightedHits = 0.0d;
        for (String kw : focusKeywords) {
            if (posAndTags.contains(kw)) {
                weightedHits += 1.0d;
            } else if (announcement.contains(kw)) {
                weightedHits += 0.25d;
            }
        }
        return Math.min(1.0d, weightedHits / focusKeywords.size());
    }

    private double computeCompleteness(OcJobInfo job, JobSearchQuery query) {
        double score = 0.0d;
        String salary = safe(job.getSalary());
        Integer sMin = job.getSalaryMin();
        Integer sMax = job.getSalaryMax();
        boolean hasExplicitSalary = (sMin != null && sMin > 0)
                || (sMax != null && sMax > 0)
                || (!salary.isBlank() && !salary.contains("面议"));
        if (hasExplicitSalary) {
            score += 0.45d;
            if (query != null && query.minSalary() != null && sMin != null && sMin >= query.minSalary()) {
                score += 0.15d;
            }
        }
        if (!safe(job.getRelatedLink()).isBlank()) {
            score += 0.25d;
        }
        if (!safe(job.getTechTags()).isBlank() || !safe(job.getEducation()).isBlank()) {
            score += 0.15d;
        }
        return Math.min(1.0d, score);
    }

    private double computeFreshness(OcJobInfo job) {
        Date refDate = job.getLastUpdatedTime();
        if (refDate == null) {
            refDate = job.getUpdateTime();
        }
        if (refDate == null) {
            refDate = job.getCreateTime();
        }
        if (refDate == null) {
            return 0.5d;
        }
        long ageDays = Math.max(0L, Duration.between(refDate.toInstant(), Instant.now()).toDays());
        if (ageDays <= 3) {
            return 1.0d;
        }
        if (ageDays <= 14) {
            return 0.85d;
        }
        if (ageDays <= 30) {
            return 0.70d;
        }
        if (ageDays <= 90) {
            return 0.45d;
        }
        return 0.20d;
    }

    private static boolean isExpiredProgress(OcJobInfo job) {
        String progress = safe(job.getDeliveryProgress());
        return progress.contains("截止") || progress.contains("结束") || progress.contains("关闭");
    }

    private static String safe(String val) {
        return val == null ? "" : val.trim();
    }
}
