package com.git.hui.jobclaw.agents.checkpoint;

import com.git.hui.jobclaw.agents.OcAgentState;
import lombok.extern.slf4j.Slf4j;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.Checkpoint;
import org.bsc.langgraph4j.serializer.StateSerializer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.Base64;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * 基于 JPA 与类型安全 StateSerializer 的 LangGraph4J 持久化快照存储器
 */
@Slf4j
@Component
public class JpaCheckpointSaver implements BaseCheckpointSaver {

    private final LangGraphCheckpointRepository repository;
    private final StateSerializer<OcAgentState> stateSerializer;

    public JpaCheckpointSaver(LangGraphCheckpointRepository repository) {
        this.repository = repository;
        this.stateSerializer = OcAgentState.serializer();
    }

    @Override
    public Collection<Checkpoint> list(RunnableConfig config) {
        String threadId = resolveThreadId(config);
        return repository.findByThreadIdAndReleasedOrderBySeqNoDesc(threadId, 0)
                .stream()
                .map(this::toCheckpoint)
                .toList();
    }

    @Override
    public Optional<Checkpoint> get(RunnableConfig config) {
        String threadId = resolveThreadId(config);
        Optional<String> cpIdOpt = config == null ? Optional.empty() : config.checkPointId();
        if (cpIdOpt.isPresent()) {
            return repository.findByThreadIdAndCheckpointIdAndReleased(threadId, cpIdOpt.get(), 0)
                    .map(this::toCheckpoint);
        }
        return repository.findFirstByThreadIdAndReleasedOrderBySeqNoDesc(threadId, 0)
                .map(this::toCheckpoint);
    }

    // AI-GENERATED AIDEV-NOTE: 复用 OcAgentState.serializer() 与 Base64 保持业务类型元数据不丢失
    @Override
    @Transactional
    public RunnableConfig put(RunnableConfig config, Checkpoint checkpoint) throws Exception {
        String threadId = resolveThreadId(config);
        String encodedState = encodeState(checkpoint.getState());
        Date now = new Date();

        Optional<String> targetCpId = config == null ? Optional.empty() : config.checkPointId();
        if (targetCpId.isPresent()) {
            String cpId = targetCpId.get();
            LangGraphCheckpointEntity existing = repository
                    .findByThreadIdAndCheckpointIdAndReleased(threadId, cpId, 0)
                    .orElseThrow(() -> new NoSuchElementException(String.format("Checkpoint with id %s not found!", cpId)));
            existing.setCheckpointId(checkpoint.getId())
                    .setNodeId(nullToEmpty(checkpoint.getNodeId()))
                    .setNextNodeId(nullToEmpty(checkpoint.getNextNodeId()))
                    .setStateJson(encodedState)
                    .setCreateTime(now);
            repository.saveAndFlush(existing);
            return config;
        }

        Optional<LangGraphCheckpointEntity> sameCp = repository.findByThreadIdAndCheckpointId(threadId, checkpoint.getId());
        if (sameCp.isPresent()) {
            long nextSeq = repository.findMaxSeqNoByThreadId(threadId) + 1L;
            LangGraphCheckpointEntity existing = sameCp.get();
            existing.setNodeId(nullToEmpty(checkpoint.getNodeId()))
                    .setNextNodeId(nullToEmpty(checkpoint.getNextNodeId()))
                    .setStateJson(encodedState)
                    .setSeqNo(nextSeq)
                    .setReleased(0)
                    .setCreateTime(now);
            repository.saveAndFlush(existing);
            return RunnableConfig.builder(config)
                    .checkPointId(checkpoint.getId())
                    .build();
        }

        long nextSeq = repository.findMaxSeqNoByThreadId(threadId) + 1L;
        LangGraphCheckpointEntity entity = new LangGraphCheckpointEntity()
                .setThreadId(threadId)
                .setCheckpointId(checkpoint.getId())
                .setNodeId(nullToEmpty(checkpoint.getNodeId()))
                .setNextNodeId(nullToEmpty(checkpoint.getNextNodeId()))
                .setStateJson(encodedState)
                .setSeqNo(nextSeq)
                .setReleased(0)
                .setCreateTime(now);
        repository.saveAndFlush(entity);
        return RunnableConfig.builder(config)
                .checkPointId(checkpoint.getId())
                .build();
    }

    @Override
    @Transactional
    public Tag release(RunnableConfig config) throws Exception {
        String threadId = resolveThreadId(config);
        List<Checkpoint> checkpoints = repository.findByThreadIdAndReleasedOrderBySeqNoDesc(threadId, 0)
                .stream()
                .map(this::toCheckpoint)
                .toList();
        repository.markReleasedByThreadId(threadId);
        return new Tag(threadId, checkpoints);
    }

    private Checkpoint toCheckpoint(LangGraphCheckpointEntity entity) {
        Map<String, Object> state = decodeState(entity.getStateJson());
        return Checkpoint.builder()
                .id(entity.getCheckpointId())
                .state(state)
                .nodeId(emptyToNull(entity.getNodeId()))
                .nextNodeId(emptyToNull(entity.getNextNodeId()))
                .build();
    }

    private String encodeState(Map<String, Object> state) throws IOException {
        byte[] bytes = stateSerializer.dataToBytes(state == null ? Map.of() : state);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private Map<String, Object> decodeState(String base64) {
        if (base64 == null || base64.isBlank()) {
            return Map.of();
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            return stateSerializer.dataFromBytes(bytes);
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("反序列化 LangGraph4J Checkpoint 状态失败", e);
        }
    }

    private static String resolveThreadId(RunnableConfig config) {
        if (config == null) {
            return THREAD_ID_DEFAULT;
        }
        return config.threadId().filter(s -> !s.isBlank()).orElse(THREAD_ID_DEFAULT);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isEmpty()) ? null : s;
    }
}
