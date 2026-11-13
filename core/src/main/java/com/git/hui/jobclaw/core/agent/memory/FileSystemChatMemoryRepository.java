package com.git.hui.jobclaw.core.agent.memory;

import com.alibaba.ttl.TransmittableThreadLocal;
import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.memory.archive.ConversationArchiveRepository;
import com.git.hui.jobclaw.core.agent.memory.archive.SessionSummarizer;
import com.git.hui.jobclaw.core.agent.memory.episodic.FileSystemEpisodicMemory;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.utils.FileUtils;
import com.git.hui.jobclaw.core.utils.MD5Utils;
import com.git.hui.jobclaw.core.utils.files.YamlDocument;
import com.git.hui.jobclaw.core.utils.files.YamlParser;
import com.google.common.util.concurrent.Striped;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.memory.AppendableChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.Lock;
import java.util.stream.Stream;

/**
 * 基于文件系统的会话历史持久化仓储（线程安全分段锁 + 临时文件原子替换）。
 * 存储路径：{@code {workspace}/conversations/{jobClawUserId}/chat-{channel}-{md5}.yaml}
 */
@Component
public class FileSystemChatMemoryRepository implements AppendableChatMemoryRepository {

    private static final Logger log = LoggerFactory.getLogger(FileSystemChatMemoryRepository.class);

    /**
     * 供当前请求在进入 ChatMemory 读取前透传本轮真实用户提问，消除 episodicMemory.retrieve(userId, null) 盲检索问题
     */
    private static final TransmittableThreadLocal<Message> CURRENT_QUERY_HINT = new TransmittableThreadLocal<>();

    private final Path conversationsDir;
    private final SmartWindowChatMemory smartWindow;
    private final SessionSummarizer sessionSummarizer;
    private final IIdentityAgent identityAgent;
    private final ContextWindowProperties contextWindowProperties;
    private final FileSystemEpisodicMemory episodicMemory;
    private final ConversationArchiveRepository archiveRepository;
    private final Striped<Lock> conversationLocks = Striped.lock(128);

    public FileSystemChatMemoryRepository(
            @Value("${agent.workspace:Unknown}") Resource workspaceDir,
            SmartWindowChatMemory smartWindow,
            SessionSummarizer sessionSummarizer,
            IIdentityAgent identityAgent,
            ContextWindowProperties contextWindowProperties,
            FileSystemEpisodicMemory episodicMemory,
            ConversationArchiveRepository archiveRepository) throws IOException {
        this.conversationsDir = workspaceDir.getFile().toPath().resolve("conversations");
        this.smartWindow = smartWindow;
        this.sessionSummarizer = sessionSummarizer;
        this.identityAgent = identityAgent;
        this.contextWindowProperties = contextWindowProperties;
        this.episodicMemory = episodicMemory;
        this.archiveRepository = archiveRepository;
    }

    public static void setCurrentQueryHint(Message userQuery) {
        if (userQuery != null) {
            CURRENT_QUERY_HINT.set(userQuery);
        } else {
            CURRENT_QUERY_HINT.remove();
        }
    }

    public static void clearCurrentQueryHint() {
        CURRENT_QUERY_HINT.remove();
    }

    @Override
    public List<String> findConversationIds() {
        if (!Files.exists(conversationsDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(conversationsDir)) {
            List<String> total = new ArrayList<>();
            for (Path p : files.toList()) {
                if (!Files.isDirectory(p)) {
                    continue;
                }
                try (var sub = Files.list(p)) {
                    total.addAll(
                            sub.map(t -> t.getFileName().toString())
                                    .filter(name -> name.startsWith("chat-") && name.endsWith(".yaml"))
                                    .map(name -> name.substring("chat-".length(), name.length() - ".yaml".length()))
                                    .toList()
                    );
                }
            }
            return total;
        } catch (IOException e) {
            throw new RuntimeException("Failed to list conversations", e);
        }
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        return findByConversationId(conversationId, CURRENT_QUERY_HINT.get());
    }

    // AI-GENERATED AIDEV-NOTE: 分段锁保护读取并携带当轮真实 Query 检索情景记忆，消除空查询盲召回
    public List<Message> findByConversationId(String conversationId, Message queryOverride) {
        Path file = resolveFile(conversationId);
        Lock lock = lockFor(file);
        lock.lock();
        try {
            List<Message> allMessages = List.of();
            if (Files.exists(file)) {
                YamlDocument doc = YamlParser.parse(Files.readString(file));
                allMessages = ChatYamlSerializer.deserialize(doc.body());
            }

            UserConversationInfo conversationInfo = UserConversationInfo.parse(conversationId);
            List<Message> managedMessages = smartWindow != null ? smartWindow.manage(allMessages) : new ArrayList<>(allMessages);
            List<Message> result = new ArrayList<>();

            // 1. 注入历史会话压缩摘要
            if (sessionSummarizer != null) {
                String summary = sessionSummarizer.getSummaryInfo(conversationInfo);
                if (summary != null && !summary.isBlank()) {
                    Message summaryMessage = sessionSummarizer.createSummaryMessage(summary);
                    if (summaryMessage != null) {
                        result.add(summaryMessage);
                        log.debug("Injected session summary for conversation: {}", conversationId);
                    }
                }
            }

            // 2. 注入与当前提问相关的情景记忆（优先使用本轮 Query Hint，其次回退最近一条 UserMessage）
            if (contextWindowProperties != null && contextWindowProperties.isEpisodicEnabled() && episodicMemory != null) {
                try {
                    String userId = conversationInfo.jobClawUserId();
                    Message effectiveQuery = queryOverride != null ? queryOverride : findLatestUserMessage(allMessages);
                    String episodicContext = episodicMemory.retrieve(userId, effectiveQuery);
                    if (episodicContext != null && !episodicContext.isBlank()) {
                        result.add(new SystemMessage(episodicContext));
                        log.debug("Injected query-aware episodic memory for user: {}", userId);
                    }
                } catch (Exception e) {
                    log.warn("Failed to inject episodic memory for conversation: {}", conversationId, e);
                }
            }

            if (managedMessages.isEmpty() && !Files.exists(file)) {
                return result;
            }
            result.addAll(managedMessages);
            return result;
        } catch (IOException e) {
            throw new RuntimeException("Failed to read conversation: " + conversationId, e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * 读取原始全量历史消息（供单测与内部追加使用，不经过滑动窗口裁剪）
     */
    public List<Message> loadRawMessages(String conversationId) {
        Path file = resolveFile(conversationId);
        Lock lock = lockFor(file);
        lock.lock();
        try {
            return loadAllMessagesLocked(file, conversationId);
        } finally {
            lock.unlock();
        }
    }

    private List<Message> loadAllMessagesLocked(Path file, String conversationId) {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            YamlDocument doc = YamlParser.parse(Files.readString(file));
            return ChatYamlSerializer.deserialize(doc.body());
        } catch (IOException e) {
            throw new RuntimeException("Failed to read conversation: " + conversationId, e);
        }
    }

    // AI-GENERATED AIDEV-NOTE: 会话级分段锁串联读-合并-原子写全过程，彻底消除并发 appendAll 丢消息问题
    @Override
    public void appendAll(String conversationId, List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        Path file = resolveFile(conversationId);
        Lock lock = lockFor(file);
        lock.lock();
        List<Message> combined;
        UserConversationInfo conversation = UserConversationInfo.parse(conversationId);
        try {
            List<Message> existing = loadAllMessagesLocked(file, conversationId);
            combined = Stream.concat(existing.stream(), messages.stream()).toList();
            writeConversationLocked(file, conversationId, combined);
        } finally {
            lock.unlock();
        }
        triggerAsyncPostProcessors(conversationId, file, conversation, combined);
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        List<Message> safeMessages = messages == null ? List.of() : List.copyOf(messages);
        UserConversationInfo conversation = UserConversationInfo.parse(conversationId);
        Path file = resolveFile(conversationId);
        Lock lock = lockFor(file);
        lock.lock();
        try {
            writeConversationLocked(file, conversationId, safeMessages);
        } finally {
            lock.unlock();
        }
        triggerAsyncPostProcessors(conversationId, file, conversation, safeMessages);
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        Path file = resolveFile(conversationId);
        Lock lock = lockFor(file);
        lock.lock();
        try {
            Files.deleteIfExists(file);
            if (archiveRepository != null) {
                try {
                    UserConversationInfo conversationInfo = UserConversationInfo.parse(conversationId);
                    archiveRepository.deleteAllArchives(conversationInfo);
                    log.info("Deleted archives for conversation: {}", conversationId);
                } catch (Exception e) {
                    log.warn("Failed to delete archives for conversation: {}", conversationId, e);
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to delete conversation: " + conversationId, e);
        } finally {
            lock.unlock();
        }
    }

    private void writeConversationLocked(Path file, String conversationId, List<Message> messages) {
        FileUtils.ensureDirectory(file.getParent());
        String createdAt = readExistingCreatedAtLocked(file);
        Map<String, String> frontmatter = new LinkedHashMap<>();
        frontmatter.put("createdAt", createdAt);
        frontmatter.put("updatedAt", Instant.now().toString());

        String body = ChatYamlSerializer.serialize(messages);
        String content = YamlParser.serialize(new YamlDocument(frontmatter, body));
        writeAtomically(file, content, conversationId);
    }

    private void triggerAsyncPostProcessors(String conversationId, Path file,
                                            UserConversationInfo conversation, List<Message> snapshot) {
        int snapshotSize = snapshot.size();
        if (sessionSummarizer != null) {
            sessionSummarizer.autoAsyncSummarize(conversation, snapshot, compressedRecent -> {
                Lock lock = lockFor(file);
                lock.lock();
                try {
                    // 若摘要生成期间会话又追加了新消息，保留增量新消息不覆盖丢失
                    List<Message> latestOnDisk = loadAllMessagesLocked(file, conversationId);
                    List<Message> merged = new ArrayList<>(compressedRecent);
                    if (latestOnDisk.size() > snapshotSize) {
                        merged.addAll(latestOnDisk.subList(snapshotSize, latestOnDisk.size()));
                    }
                    writeConversationLocked(file, conversationId, merged);
                } finally {
                    lock.unlock();
                }
            });
        }
        if (identityAgent != null) {
            identityAgent.asyncUpdateUserIdentityAsync(conversation, snapshot);
        }
        if (episodicMemory != null) {
            episodicMemory.asyncRecord(conversation, snapshot);
        }
    }

    private static String readExistingCreatedAtLocked(Path file) {
        String createdAt = Instant.now().toString();
        if (Files.exists(file)) {
            try {
                Map<String, String> existing = YamlParser.parse(Files.readString(file)).frontmatter();
                if (existing.containsKey("createdAt")) {
                    createdAt = existing.get("createdAt");
                }
            } catch (IOException ignored) {
            }
        }
        return createdAt;
    }

    private static void writeAtomically(Path file, String content, String conversationId) {
        Path tempFile = file.resolveSibling(file.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            Files.writeString(tempFile, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException ignored) {
            }
            log.error("Failed to save conversation: {}", conversationId, e);
            throw new RuntimeException("Failed to save conversation: " + conversationId, e);
        }
    }

    private static Message findLatestUserMessage(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message msg = messages.get(i);
            if (msg instanceof UserMessage) {
                return msg;
            }
        }
        return null;
    }

    private Lock lockFor(Path file) {
        return conversationLocks.get(file.toAbsolutePath().normalize().toString());
    }

    private Path resolveFile(String conversationId) {
        UserConversationInfo userConversation = UserConversationInfo.parse(conversationId);
        String md5 = MD5Utils.md5(userConversation.conversationId());
        return conversationsDir.resolve(userConversation.jobClawUserId())
                .resolve("chat-" + userConversation.channel() + "-" + md5 + ".yaml");
    }
}
