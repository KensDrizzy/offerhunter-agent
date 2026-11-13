package com.git.hui.jobclaw.plugins.jobs;

import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;
import com.git.hui.jobclaw.core.apis.service.IJobSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lucene 职位索引启动初始化与新岗位发布增量同步器。
 *
 * // AI-GENERATED AIDEV-NOTE: 启动时全量分页构建索引，发布新岗或检索前支持增量追平
 */
public class JobIndexSynchronizer {

    private static final Logger log = LoggerFactory.getLogger(JobIndexSynchronizer.class);
    private static final int BOOTSTRAP_PAGE_SIZE = 200;
    private static final int INCREMENTAL_BATCH_SIZE = 100;

    private final HybridJobSearchEngine searchEngine;
    private final IJobSearchService jobSearchService;
    private final AtomicBoolean bootstrapped = new AtomicBoolean(false);

    public JobIndexSynchronizer(HybridJobSearchEngine searchEngine, IJobSearchService jobSearchService) {
        this.searchEngine = Objects.requireNonNull(searchEngine, "searchEngine must not be null");
        this.jobSearchService = jobSearchService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        ensureBootstrappedAndIncrementalSync();
    }

    /**
     * 支持业务层通过 Spring ApplicationEventPublisher 发布 OcJobInfo 事件时实时写入索引。
     */
    @EventListener
    public void onJobPublishedEvent(OcJobInfo publishedJob) {
        onJobPublished(publishedJob);
    }

    /**
     * 供新岗入库钩子显式调用，实时增量写入 Lucene 近实时索引。
     */
    public void onJobPublished(OcJobInfo publishedJob) {
        if (publishedJob == null || publishedJob.getId() == null) {
            return;
        }
        searchEngine.indexJob(publishedJob);
        log.info("[JobIndexSync] Indexed published job ocId={}, position={}",
                publishedJob.getId(), publishedJob.getPosition());
    }

    public synchronized void ensureBootstrappedAndIncrementalSync() {
        if (jobSearchService == null) {
            return;
        }
        if (bootstrapped.compareAndSet(false, true)) {
            bootstrapAllPublishedJobs();
        } else {
            syncIncrementalJobs();
        }
    }

    public int bootstrapAllPublishedJobs() {
        if (jobSearchService == null) {
            return 0;
        }
        int totalIndexed = 0;
        int page = 1;
        try {
            while (true) {
                List<OcJobInfo> batch = jobSearchService.listAllPublishedForIndex(page, BOOTSTRAP_PAGE_SIZE);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                searchEngine.indexJobs(batch);
                totalIndexed += batch.size();
                if (batch.size() < BOOTSTRAP_PAGE_SIZE) {
                    break;
                }
                page++;
            }

            // Fallback when IJobSearchService has not overridden default listAllPublishedForIndex
            if (totalIndexed == 0 && searchEngine.docCount() == 0) {
                UserInterestRecommendReq fallbackReq = new UserInterestRecommendReq();
                fallbackReq.setPage(1);
                fallbackReq.setSize(BOOTSTRAP_PAGE_SIZE);
                PageListVo<OcJobInfo> fallbackPage = jobSearchService.recommend(fallbackReq);
                if (fallbackPage != null && fallbackPage.getList() != null && !fallbackPage.getList().isEmpty()) {
                    searchEngine.indexJobs(fallbackPage.getList());
                    totalIndexed += fallbackPage.getList().size();
                }
            }
            if (totalIndexed > 0) {
                log.info("[JobIndexSync] Bootstrapped {} published jobs into Lucene index at {}",
                        totalIndexed, searchEngine.getIndexDir());
            }
        } catch (Exception e) {
            log.warn("[JobIndexSync] Bootstrap job index encountered error: {}", e.getMessage());
        }
        return totalIndexed;
    }

    public int syncIncrementalJobs() {
        if (jobSearchService == null) {
            return 0;
        }
        try {
            long cursor = searchEngine.getMaxIndexedOcId();
            List<OcJobInfo> incremental = jobSearchService.findIncrementalJobs(cursor, null, INCREMENTAL_BATCH_SIZE);
            if (incremental != null && !incremental.isEmpty()) {
                searchEngine.indexJobs(incremental);
                log.info("[JobIndexSync] Synced {} incremental jobs after ocId={}", incremental.size(), cursor);
                return incremental.size();
            }
        } catch (Exception e) {
            log.debug("[JobIndexSync] Incremental sync skipped: {}", e.getMessage());
        }
        return 0;
    }
}
