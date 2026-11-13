package com.git.hui.jobclaw.agents.hitl;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DraftHitlReviewRepository extends JpaRepository<DraftHitlReviewEntity, Long> {

    Page<DraftHitlReviewEntity> findByReviewStatusOrderByCreateTimeDesc(String reviewStatus, Pageable pageable);

    List<DraftHitlReviewEntity> findByReviewStatusOrderByCreateTimeDesc(String reviewStatus);

    Optional<DraftHitlReviewEntity> findByThreadIdAndCheckpointId(String threadId, String checkpointId);

    Optional<DraftHitlReviewEntity> findFirstByThreadIdOrderByIdDesc(String threadId);
}
