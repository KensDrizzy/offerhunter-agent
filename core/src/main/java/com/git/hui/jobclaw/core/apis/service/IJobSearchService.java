package com.git.hui.jobclaw.core.apis.service;

import com.git.hui.jobclaw.core.apis.PageListVo;
import com.git.hui.jobclaw.core.apis.models.OcJobInfo;
import com.git.hui.jobclaw.core.apis.req.UserInterestRecommendReq;

import java.util.List;
import java.util.Optional;

/**
 * 职位检索与索引通知共享服务契约
 *
 * @author YiHui
 * @date 2026/4/21
 */
public interface IJobSearchService {

    PageListVo<OcJobInfo> recommend(UserInterestRecommendReq req);

    default Optional<OcJobInfo> getJobById(Long ocId) {
        return Optional.empty();
    }

    default List<OcJobInfo> findIncrementalJobs(Long afterOcId, UserInterestRecommendReq filter, int limit) {
        return List.of();
    }

    default List<OcJobInfo> listAllPublishedForIndex(int page, int size) {
        return List.of();
    }

    default void onJobPublished(OcJobInfo job) {
    }
}
