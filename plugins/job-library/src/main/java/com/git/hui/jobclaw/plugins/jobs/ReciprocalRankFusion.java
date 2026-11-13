package com.git.hui.jobclaw.plugins.jobs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 倒数排名融合算法（Reciprocal Rank Fusion, RRF）。
 * 默认平滑常数 k = 60，将 BM25 稀疏检索排名与 HNSW 稠密向量检索排名无量纲融合。
 *
 * // AI-GENERATED AIDEV-NOTE: 以 k=60 融合稀疏与稠密检索排名，兼顾双路召回。
 */
public final class ReciprocalRankFusion {

    public static final int DEFAULT_K = 60;

    private ReciprocalRankFusion() {
    }

    public record RankedHit(Long ocId, float score) {
    }

    public record FusedHit(
            Long ocId,
            double rrfScore,
            Integer bm25Rank,
            Integer vectorRank,
            Float bm25Score,
            Float vectorScore
    ) {
    }

    public static List<FusedHit> fuse(List<RankedHit> bm25Hits, List<RankedHit> vectorHits) {
        return fuse(bm25Hits, vectorHits, DEFAULT_K);
    }

    public static List<FusedHit> fuse(List<RankedHit> bm25Hits, List<RankedHit> vectorHits, int k) {
        if (k <= 0) {
            throw new IllegalArgumentException("RRF smoothing constant k must be positive");
        }

        Map<Long, MutableEntry> accumulator = new LinkedHashMap<>();

        if (bm25Hits != null) {
            int rank = 1;
            for (RankedHit hit : bm25Hits) {
                if (hit == null || hit.ocId() == null) {
                    continue;
                }
                MutableEntry entry = accumulator.computeIfAbsent(hit.ocId(), MutableEntry::new);
                if (entry.bm25Rank == null) {
                    entry.bm25Rank = rank;
                    entry.bm25Score = hit.score();
                    entry.rrfScore += 1.0d / (k + rank);
                    rank++;
                }
            }
        }

        if (vectorHits != null) {
            int rank = 1;
            for (RankedHit hit : vectorHits) {
                if (hit == null || hit.ocId() == null) {
                    continue;
                }
                MutableEntry entry = accumulator.computeIfAbsent(hit.ocId(), MutableEntry::new);
                if (entry.vectorRank == null) {
                    entry.vectorRank = rank;
                    entry.vectorScore = hit.score();
                    entry.rrfScore += 1.0d / (k + rank);
                    rank++;
                }
            }
        }

        List<FusedHit> merged = new ArrayList<>(accumulator.size());
        for (MutableEntry e : accumulator.values()) {
            merged.add(new FusedHit(
                    e.ocId,
                    e.rrfScore,
                    e.bm25Rank,
                    e.vectorRank,
                    e.bm25Score,
                    e.vectorScore
            ));
        }

        merged.sort(Comparator.comparingDouble(FusedHit::rrfScore).reversed()
                .thenComparingInt(ReciprocalRankFusion::bestRank)
                .thenComparing(FusedHit::ocId, Comparator.reverseOrder()));
        return merged;
    }

    private static int bestRank(FusedHit hit) {
        int b = hit.bm25Rank() != null ? hit.bm25Rank() : Integer.MAX_VALUE;
        int v = hit.vectorRank() != null ? hit.vectorRank() : Integer.MAX_VALUE;
        return Math.min(b, v);
    }

    private static final class MutableEntry {
        final Long ocId;
        double rrfScore;
        Integer bm25Rank;
        Integer vectorRank;
        Float bm25Score;
        Float vectorScore;

        MutableEntry(Long ocId) {
            this.ocId = ocId;
        }
    }
}
