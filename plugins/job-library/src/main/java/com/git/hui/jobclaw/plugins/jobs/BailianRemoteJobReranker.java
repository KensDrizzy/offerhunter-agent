package com.git.hui.jobclaw.plugins.jobs;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 阿里云百炼（DashScope gte-rerank）远程精排扩展实现。
 * 未配置 API Key 或远程请求超时/异常时平滑回退至 LocalMultiDimJobReranker。
 *
 * // AI-GENERATED AIDEV-NOTE: 可选调用百炼 text-rerank Cross-Encoder，异常自动降级本地精排
 */
public class BailianRemoteJobReranker implements JobReranker {

    private static final Logger log = LoggerFactory.getLogger(BailianRemoteJobReranker.class);
    private static final String DEFAULT_ENDPOINT =
            "https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank";

    private final String apiKey;
    private final String endpoint;
    private final String model;
    private final JobReranker fallbackReranker;
    private final HttpClient httpClient;

    public BailianRemoteJobReranker(String apiKey, String endpoint, String model, JobReranker fallbackReranker) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.endpoint = (endpoint == null || endpoint.isBlank()) ? DEFAULT_ENDPOINT : endpoint.trim();
        this.model = (model == null || model.isBlank()) ? "gte-rerank" : model.trim();
        this.fallbackReranker = Objects.requireNonNullElseGet(fallbackReranker, LocalMultiDimJobReranker::new);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .build();
    }

    @Override
    public List<ScoredJob> rerank(JobSearchQuery query, List<ScoredJob> candidates, int topN) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        String semanticQuery = query != null ? query.combinedSemanticQuery() : "";
        if (apiKey.isBlank() || semanticQuery.isBlank()) {
            return fallbackReranker.rerank(query, candidates, topN);
        }

        int limit = topN > 0 ? topN : 10;
        try {
            JSONArray docs = new JSONArray();
            for (ScoredJob item : candidates) {
                docs.add(buildDocSnippet(item.job()));
            }
            JSONObject payload = new JSONObject()
                    .set("model", model)
                    .set("input", new JSONObject()
                            .set("query", semanticQuery)
                            .set("documents", docs))
                    .set("parameters", new JSONObject()
                            .set("top_n", Math.min(limit, candidates.size()))
                            .set("return_documents", false));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(4))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                log.warn("[BailianRerank] Non-200 status={}, falling back to local reranker", response.statusCode());
                return fallbackReranker.rerank(query, candidates, topN);
            }

            JSONObject json = JSONUtil.parseObj(response.body());
            JSONObject output = json.getJSONObject("output");
            JSONArray results = output == null ? null : output.getJSONArray("results");
            if (results == null || results.isEmpty()) {
                return fallbackReranker.rerank(query, candidates, topN);
            }

            List<ScoredJob> reranked = new ArrayList<>();
            for (int i = 0; i < results.size(); i++) {
                JSONObject row = results.getJSONObject(i);
                int idx = row.getInt("index", -1);
                double score = row.getDouble("relevance_score", 0.0d);
                if (idx >= 0 && idx < candidates.size()) {
                    ScoredJob base = candidates.get(idx);
                    reranked.add(base.withFinalScore(score, "bailian_rerank=" + String.format("%.4f", score)));
                }
            }
            if (reranked.isEmpty()) {
                return fallbackReranker.rerank(query, candidates, topN);
            }
            reranked.sort(Comparator.comparingDouble(ScoredJob::finalScore).reversed());
            return reranked.size() > limit ? List.copyOf(reranked.subList(0, limit)) : reranked;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fallbackReranker.rerank(query, candidates, topN);
        } catch (Exception e) {
            log.warn("[BailianRerank] Remote rerank failed ({}), falling back to local reranker", e.getMessage());
            return fallbackReranker.rerank(query, candidates, topN);
        }
    }

    private static String buildDocSnippet(OcJobInfo job) {
        String announcement = job.getJobAnnouncement() == null ? "" : job.getJobAnnouncement();
        if (announcement.length() > 400) {
            announcement = announcement.substring(0, 400);
        }
        return String.format("%s | %s | %s | %s | %s | %s",
                nullToEmpty(job.getCompanyName()),
                nullToEmpty(job.getPosition()),
                nullToEmpty(job.getTechTags()),
                nullToEmpty(job.getJobLocation()),
                nullToEmpty(job.getSalary()),
                announcement);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
