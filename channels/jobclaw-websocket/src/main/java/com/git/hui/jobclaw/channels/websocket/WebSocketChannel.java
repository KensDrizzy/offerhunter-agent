package com.git.hui.jobclaw.channels.websocket;

import com.git.hui.jobclaw.core.agent.models.LlmRspCell;
import com.git.hui.jobclaw.core.bus.ChannelEventPublisher;
import com.git.hui.jobclaw.core.channel.AbsStreamChannel;
import com.git.hui.jobclaw.core.channel.ChannelConfig;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.channel.ChannelRegistry;
import com.git.hui.jobclaw.core.channel.ChannelResponseMessage;
import com.git.hui.jobclaw.core.configuration.ConfigurationManager;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.io.Resource;
import reactor.core.publisher.Flux;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * WebSocket 通道实现
 * <p>
 * 通过 STOMP over WebSocket 与前端浏览器通信，
 * 支持流式返回、文件/图片消息处理。
 * <p>
 * 消息流程：
 * 前端 WebSocket → adaptToReceive → reportToAgent → MsgRouter → Agent → responseToUser → WebSocket 推送
 */
@Slf4j
public class WebSocketChannel extends AbsStreamChannel<WsMessage> {

    private final WsSessionManager sessionManager;
    private final WebSocketProperties properties;
    private final Resource agentWorkspace;

    public WebSocketChannel(Resource agentWorkspace,
                            ChannelRegistry channelRegistry,
                            ChannelEventPublisher channelEventPublisher,
                            ConfigurationManager configurationManager,
                            WsSessionManager sessionManager,
                            WebSocketProperties properties) {
        super(agentWorkspace, channelRegistry, channelEventPublisher, configurationManager);
        this.agentWorkspace = agentWorkspace;
        this.sessionManager = sessionManager;
        this.properties = properties;
    }

    @Override
    public ChannelConfig.ChannelEnum channel() {
        return ChannelConfig.ChannelEnum.WEBSOCKET;
    }

    @Override
    public void activeChannelAccounts() {
        log.info("[WebSocket] Channel activating...");
        // WebSocket 通道由前端主动连接，无需主动轮询
        channelRegistry.registerChannel(this);
        log.info("[WebSocket] Channel registered successfully");
    }

    /**
     * 将前端发来的 WsMessage 转换为 ChannelReceiveMessage
     */
    @Override
    public ChannelReceiveMessage adaptToReceive(MsgWrapper<WsMessage> msgWrapper) {
        if (msgWrapper == null || msgWrapper.getMsg() == null) {
            return null;
        }

        WsMessage wsMsg = msgWrapper.getMsg();
        String jobClawUserId = msgWrapper.getJobClawUserId();
        String fromUserId = jobClawUserId;

        if (StringUtils.isBlank(wsMsg.getMessage()) && isBlankMediaAndFiles(wsMsg)) {
            log.debug("[WebSocket] Skipping empty message");
            return null;
        }

        // 处理文件引用
        List<ChannelReceiveMessage.FileMsg> files = new ArrayList<>();
        if (wsMsg.getFiles() != null) {
            for (String fileId : wsMsg.getFiles()) {
                Path filePath = resolveFileReference(jobClawUserId, fileId);
                if (filePath != null) {
                    files.add(ChannelReceiveMessage.FileMsg.builder()
                            .fileName(fileId)
                            .filePath(filePath)
                            .mimeType("application/octet-stream")
                            .build());
                }
            }
        }

        // 处理媒体引用（图片等）
        List<ChannelReceiveMessage.MediaMsg> medias = new ArrayList<>();
        if (wsMsg.getMedias() != null) {
            for (String mediaId : wsMsg.getMedias()) {
                Path filePath = resolveFileReference(jobClawUserId, mediaId);
                if (filePath != null) {
                    medias.add(ChannelReceiveMessage.MediaMsg.builder()
                            .filePath(filePath)
                            .mimeType("image/jpeg")
                            .build());
                }
            }
        }

        return ChannelReceiveMessage.builder()
                .msgId(StringUtils.isNotBlank(wsMsg.getMsgId()) ? wsMsg.getMsgId() : "WS_" + System.currentTimeMillis())
                .channel(name())
                .message(wsMsg.getMessage())
                .fromUserId(fromUserId)
                .jobClawUserId(jobClawUserId)
                .medias(medias.isEmpty() ? null : medias)
                .files(files.isEmpty() ? null : files)
                .stream(true)
                .passThrough(Map.of(
                        "sessionId", jobClawUserId,
                        "msgId", wsMsg.getMsgId() != null ? wsMsg.getMsgId() : "WS_" + System.currentTimeMillis()
                ))
                .build();
    }

    /**
     * 向用户推送响应消息
     */
    @Override
    public boolean responseToUser(ChannelResponseMessage message) {
        if (message == null) {
            return false;
        }

        String userId = message.getJobClawUserId();
        if (StringUtils.isBlank(userId)) {
            log.warn("[WebSocket] Missing jobClawUserId in response");
            return false;
        }

        String msgId = message.getPassThrough() != null
                ? (String) message.getPassThrough().get("msgId")
                : null;
        if (StringUtils.isBlank(msgId)) {
            msgId = "RSP_" + System.currentTimeMillis();
        }

        try {
            Flux<LlmRspCell> stream = message.getStreamContents();
            if (stream != null) {
                // 流式响应
                sendStreamResponse(userId, msgId, stream);
            } else {
                // 普通文本响应
                String content = StringUtils.isNotBlank(message.getContent())
                        ? message.getContent()
                        : "暂无回复内容";
                WsResponseMessage rsp = WsResponseMessage.text(msgId, content);
                sessionManager.sendToUser(userId, "/queue/rsp", rsp);
            }
            return true;
        } catch (Exception e) {
            log.error("[WebSocket] Failed to send response to user: {}", userId, e);
            return false;
        }
    }

    /**
     * 发送流式响应
     */
    private void sendStreamResponse(String userId, String msgId, Flux<LlmRspCell> stream) {
        StringBuilder thinkingBuf = new StringBuilder();
        StringBuilder contentBuf = new StringBuilder();
        StringBuilder toolBuf = new StringBuilder();
        StringBuilder toolResultBuf = new StringBuilder();

        stream.doOnNext(cell -> {
            if (StringUtils.isNotBlank(cell.thinking())) {
                thinkingBuf.append(cell.thinking());
                WsResponseMessage rsp = WsResponseMessage.streamChunk(msgId, cell.thinking(), null, null, null);
                sessionManager.sendToUser(userId, "/queue/rsp/stream", rsp);
            }
            if (StringUtils.isNotBlank(cell.content())) {
                contentBuf.append(cell.content());
                WsResponseMessage rsp = WsResponseMessage.streamChunk(msgId, null, cell.content(), null, null);
                sessionManager.sendToUser(userId, "/queue/rsp/stream", rsp);
            }
            if (StringUtils.isNotBlank(cell.tool())) {
                toolBuf.append(cell.tool()).append("\n");
                WsResponseMessage rsp = WsResponseMessage.streamChunk(msgId, null, null, cell.tool(), null);
                sessionManager.sendToUser(userId, "/queue/rsp/stream", rsp);
            }
            if (StringUtils.isNotBlank(cell.toolResult())) {
                toolResultBuf.append(cell.toolResult()).append("\n");
                WsResponseMessage rsp = WsResponseMessage.streamChunk(msgId, null, null, null, cell.toolResult());
                sessionManager.sendToUser(userId, "/queue/rsp/stream", rsp);
            }
        }).doOnError(error -> {
            log.error("[WebSocket] Stream error for user: {}", userId, error);
            WsResponseMessage errMsg = WsResponseMessage.error(msgId, "响应处理出错，请稍后重试");
            sessionManager.sendToUser(userId, "/queue/rsp/error", errMsg);
        }).doOnComplete(() -> {
            log.debug("[WebSocket] Stream completed for user: {}, contentLen={}", userId, contentBuf.length());
            WsResponseMessage doneMsg = WsResponseMessage.streamDone(msgId);
            sessionManager.sendToUser(userId, "/queue/rsp/done", doneMsg);
        }).subscribe();
    }

    /**
     * 保存心跳配置（WebSocket 使用 STOMP 心跳，此方法为 no-op）
     */
    @Override
    public boolean saveHeartBeatConfig(MsgWrapper<WsMessage> wrapper, boolean force) {
        return false;
    }

    /**
     * 构建心跳回调（WebSocket 不需要主动推送心跳）
     */
    @Override
    public Function<Object, ChannelResponseMessage> buildHeartBeatCallback(String jobClawUserId) {
        return null;
    }

    /**
     * 解析文件引用 ID 为实际文件路径
     */
    private Path resolveFileReference(String jobClawUserId, String fileId) {
        try {
            Path basePath = agentWorkspace.getFile().toPath().resolve("ws").resolve(jobClawUserId);
            Path filePath = basePath.resolve(fileId);
            if (Files.exists(filePath)) {
                return filePath;
            }
            // 尝试带扩展名查找
            var files = Files.list(basePath).filter(f -> f.getFileName().toString().startsWith(fileId)).findFirst();
            return files.orElse(null);
        } catch (Exception e) {
            log.warn("[WebSocket] Failed to resolve file reference: {}", fileId, e);
            return null;
        }
    }

    private boolean isBlankMediaAndFiles(WsMessage msg) {
        return (msg.getFiles() == null || msg.getFiles().isEmpty())
                && (msg.getMedias() == null || msg.getMedias().isEmpty());
    }
}
