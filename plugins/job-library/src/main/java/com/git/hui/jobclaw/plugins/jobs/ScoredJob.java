package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.models.OcJobInfo;

/**
 * 经过融合与精排打分后的职位命中条目。
 */
public record ScoredJob(
        OcJobInfo job,
        double rrfScore,
        double finalScore,
        Integer bm25Rank,
        Integer vectorRank,
        String scoreBreakdown
) {
    public ScoredJob withFinalScore(double updatedScore, String breakdown) {
        return new ScoredJob(job, rrfScore, updatedScore, bm25Rank, vectorRank, breakdown);
    }
}
