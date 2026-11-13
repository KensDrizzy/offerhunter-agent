package com.git.hui.jobclaw.agents.checkpoint;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LangGraphCheckpointRepository extends JpaRepository<LangGraphCheckpointEntity, Long> {

    List<LangGraphCheckpointEntity> findByThreadIdAndReleasedOrderBySeqNoDesc(String threadId, Integer released);

    Optional<LangGraphCheckpointEntity> findFirstByThreadIdAndReleasedOrderBySeqNoDesc(String threadId, Integer released);

    Optional<LangGraphCheckpointEntity> findByThreadIdAndCheckpointIdAndReleased(String threadId, String checkpointId, Integer released);

    Optional<LangGraphCheckpointEntity> findByThreadIdAndCheckpointId(String threadId, String checkpointId);

    @Query("select coalesce(max(c.seqNo), 0) from langgraph_checkpoint c where c.threadId = :threadId")
    long findMaxSeqNoByThreadId(@Param("threadId") String threadId);

    @Modifying(clearAutomatically = true)
    @Query("update langgraph_checkpoint c set c.released = 1 where c.threadId = :threadId and c.released = 0")
    int markReleasedByThreadId(@Param("threadId") String threadId);
}
