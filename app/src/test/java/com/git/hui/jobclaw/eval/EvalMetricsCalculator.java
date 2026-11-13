package com.git.hui.jobclaw.eval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 离线基准评测指标计算器（Recall@K、NDCG@K、RRF 倒数秩融合与字段级 P/R/F1）
 */
public final class EvalMetricsCalculator {

    private EvalMetricsCalculator() {
    }

    public record Prf1(int tp, int fp, int fn, double precision, double recall, double f1) {
    }

    public static double recallAtK(List<Long> rankedIds, Set<Long> relevantIds, int k) {
        if (relevantIds == null || relevantIds.isEmpty()) {
            return 1.0;
        }
        if (rankedIds == null || rankedIds.isEmpty() || k <= 0) {
            return 0.0;
        }
        int limit = Math.min(k, rankedIds.size());
        long hits = 0L;
        for (int i = 0; i < limit; i++) {
            if (relevantIds.contains(rankedIds.get(i))) {
                hits++;
            }
        }
        return (double) hits / relevantIds.size();
    }

    // AI-GENERATED AIDEV-NOTE: 按多级相关性标签计算归一化折损累计增益 NDCG@K
    public static double ndcgAtK(List<Long> rankedIds, Map<Long, Integer> relevanceGrades, int k) {
        if (relevanceGrades == null || relevanceGrades.isEmpty() || k <= 0) {
            return 0.0;
        }
        double dcg = 0.0;
        if (rankedIds != null) {
            int limit = Math.min(k, rankedIds.size());
            for (int i = 0; i < limit; i++) {
                int rel = relevanceGrades.getOrDefault(rankedIds.get(i), 0);
                if (rel > 0) {
                    dcg += ((1 << rel) - 1.0) / log2(i + 2.0);
                }
            }
        }
        List<Integer> idealGrades = relevanceGrades.values().stream()
                .filter(g -> g != null && g > 0)
                .sorted(Comparator.reverseOrder())
                .toList();
        double idcg = 0.0;
        int idealLimit = Math.min(k, idealGrades.size());
        for (int i = 0; i < idealLimit; i++) {
            int rel = idealGrades.get(i);
            idcg += ((1 << rel) - 1.0) / log2(i + 2.0);
        }
        return idcg == 0.0 ? 0.0 : dcg / idcg;
    }

    public static List<Long> reciprocalRankFusion(List<List<Long>> rankedLists, int rrfK, int topN) {
        Map<Long, Double> fusedScores = new LinkedHashMap<>();
        for (List<Long> list : rankedLists) {
            if (list == null) {
                continue;
            }
            for (int rank = 0; rank < list.size(); rank++) {
                Long docId = list.get(rank);
                double delta = 1.0 / (rrfK + rank + 1.0);
                fusedScores.merge(docId, delta, Double::sum);
            }
        }
        List<Map.Entry<Long, Double>> sorted = new ArrayList<>(fusedScores.entrySet());
        sorted.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
        return sorted.stream().limit(topN).map(Map.Entry::getKey).toList();
    }

    public static Prf1 computePrf1(int tp, int fp, int fn) {
        double precision = (tp + fp) == 0 ? 0.0 : (double) tp / (tp + fp);
        double recall = (tp + fn) == 0 ? 0.0 : (double) tp / (tp + fn);
        double f1 = (precision + recall) == 0.0 ? 0.0 : 2.0 * precision * recall / (precision + recall);
        return new Prf1(tp, fp, fn, precision, recall, f1);
    }

    private static double log2(double val) {
        return Math.log(val) / Math.log(2.0);
    }
}
