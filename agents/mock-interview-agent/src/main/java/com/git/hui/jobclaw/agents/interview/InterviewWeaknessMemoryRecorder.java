package com.git.hui.jobclaw.agents.interview;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.git.hui.jobclaw.core.agent.memory.episodic.EpisodicFact;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.utils.FileUtils;
import com.git.hui.jobclaw.core.utils.files.YamlDocument;
import com.git.hui.jobclaw.core.utils.files.YamlParser;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模拟面试薄弱点记忆持久化器，以 category="weakness" 写入 FileSystemEpisodicMemory 存储格式。
 *
 * // AI-GENERATED AIDEV-NOTE: 兼容 episodic-memory.yaml 结构，同步沉淀面试薄弱点。
 */
@Slf4j
@Component
public class InterviewWeaknessMemoryRecorder {

    public static final String CATEGORY_WEAKNESS = "weakness";
    private static final int MAX_FACTS = 60;

    private final Resource workspaceResource;
    private final ObjectProvider<FileSystemEpisodicMemory> episodicMemoryProvider;

    public InterviewWeaknessMemoryRecorder(
            @Value("${agent.workspace:workspace}") Resource workspaceResource,
            ObjectProvider<FileSystemEpisodicMemory> episodicMemoryProvider) {
        this.workspaceResource = workspaceResource;
        this.episodicMemoryProvider = episodicMemoryProvider;
    }

    /**
     * 将面试暴露的薄弱点去重写入用户的 episodic-memory.yaml（分类为 weakness）。
     */
    public List<EpisodicFact> recordWeaknesses(String userId, String sourceId, List<String> weaknesses) {
        if (userId == null || userId.isBlank() || !userId.matches("^[a-zA-Z0-9_-]+$")) {
            return List.of();
        }
        if (weaknesses == null || weaknesses.isEmpty()) {
            return List.of();
        }

        List<EpisodicFact> existing = loadExistingFacts(userId);
        List<EpisodicFact> merged = new ArrayList<>(existing);
        List<EpisodicFact> added = new ArrayList<>();

        for (String raw : weaknesses) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String content = raw.trim();
            boolean duplicate = merged.stream().anyMatch(f ->
                    CATEGORY_WEAKNESS.equals(f.category()) && f.content().equalsIgnoreCase(content));
            if (!duplicate) {
                EpisodicFact fact = EpisodicFact.of(CATEGORY_WEAKNESS, content, sourceId);
                merged.add(fact);
                added.add(fact);
            }
        }

        if (added.isEmpty()) {
            return List.of();
        }

        if (merged.size() > MAX_FACTS) {
            merged = new ArrayList<>(merged.subList(merged.size() - MAX_FACTS, merged.size()));
        }

        saveFactsCompatibleWithEpisodicMemory(userId, merged);
        log.info("Recorded {} interview weakness facts for user {}", added.size(), userId);
        return added;
    }

    private List<EpisodicFact> loadExistingFacts(String userId) {
        FileSystemEpisodicMemory memory = episodicMemoryProvider.getIfAvailable();
        if (memory != null) {
            try {
                return new ArrayList<>(memory.getAll(userId));
            } catch (Exception e) {
                log.debug("Fallback to direct file read for episodic memory of user {}", userId, e);
            }
        }
        try {
            Path file = resolveMemoryFile(userId);
            if (!Files.exists(file)) {
                return new ArrayList<>();
            }
            YamlDocument doc = YamlParser.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (doc.body() == null || doc.body().isBlank()) {
                return new ArrayList<>();
            }
            JSONArray arr = JSONUtil.parseArray(doc.body());
            List<EpisodicFact> facts = new ArrayList<>();
            for (int i = 0; i < arr.size(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                facts.add(new EpisodicFact(
                        obj.getStr("category", "info"),
                        obj.getStr("content", ""),
                        Instant.parse(obj.getStr("createdAt", Instant.now().toString())),
                        obj.getStr("sourceId", null)
                ));
            }
            return facts;
        } catch (Exception e) {
            log.warn("Failed to read existing episodic-memory.yaml for user {}", userId, e);
            return new ArrayList<>();
        }
    }

    private void saveFactsCompatibleWithEpisodicMemory(String userId, List<EpisodicFact> facts) {
        try {
            Path file = resolveMemoryFile(userId);
            FileUtils.ensureDirectory(file.getParent());

            JSONArray arr = new JSONArray();
            for (EpisodicFact fact : facts) {
                JSONObject obj = new JSONObject();
                obj.set("category", fact.category());
                obj.set("content", fact.content());
                obj.set("createdAt", fact.createdAt().toString());
                obj.set("sourceId", fact.sourceId());
                arr.add(obj);
            }

            Map<String, String> frontmatter = new LinkedHashMap<>();
            frontmatter.put("updatedAt", Instant.now().toString());
            frontmatter.put("factCount", String.valueOf(facts.size()));

            String serialized = YamlParser.serialize(new YamlDocument(frontmatter, arr.toString()));
            Files.writeString(file, serialized, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            log.error("Failed to persist weakness facts for user {}", userId, e);
        }
    }

    private Path resolveMemoryFile(String userId) throws IOException {
        return workspaceResource.getFile().toPath()
                .resolve("users")
                .resolve(userId)
                .resolve("episodic-memory.yaml")
                .toAbsolutePath()
                .normalize();
    }
}
