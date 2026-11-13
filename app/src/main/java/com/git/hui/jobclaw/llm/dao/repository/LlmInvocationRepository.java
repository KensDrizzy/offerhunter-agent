package com.git.hui.jobclaw.llm.dao.repository;

import com.git.hui.jobclaw.llm.dao.entity.LlmInvocationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LlmInvocationRepository extends JpaRepository<LlmInvocationEntity, String>, JpaSpecificationExecutor<LlmInvocationEntity> {

    @Query("""
            select new com.git.hui.jobclaw.llm.dao.repository.LlmOverviewStats(
                count(i),
                sum(case when i.outcome = 'SUCCESS' then 1L else 0L end),
                sum(i.durationMs),
                sum(i.totalTokens),
                sum(i.estimatedCost)
            )
            from llm_invocation i
            where (:userId is null or i.jobClawUserId = :userId)
            """)
    LlmOverviewStats aggregateOverview(@Param("userId") String userId);
}
