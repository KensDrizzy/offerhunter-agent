package com.git.hui.jobclaw.plugins.jobs;

import java.util.List;

/**
 * 职位候选集重排扩展接口（SPI）。
 */
public interface JobReranker {

    /**
     * 对 RRF 融合后的候选集执行多维精排或远程 Cross-Encoder 重排。
     *
     * @param query      检索条件
     * @param candidates RRF 候选列表
     * @param topN       返回上限
     * @return 精排后的 Top-N 结果
     */
    List<ScoredJob> rerank(JobSearchQuery query, List<ScoredJob> candidates, int topN);
}
