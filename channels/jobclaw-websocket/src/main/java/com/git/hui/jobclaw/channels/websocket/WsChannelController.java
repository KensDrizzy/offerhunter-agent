package com.git.hui.jobclaw.channels.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/**
 * WebSocket 文件上传 REST 端点
 * <p>
 * 文件通过 HTTP 上传，WebSocket 消息中携带文件引用 ID。
 */
@Slf4j
@RestController
@RequestMapping("/api/ws")
public class WsChannelController {

    private final Resource agentWorkspace;

    public WsChannelController(@Value("${agent.workspace}") Resource agentWorkspace) {
        this.agentWorkspace = agentWorkspace;
    }

    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "userId", required = false) String userId) {

        // 简化认证：使用请求参数中的 userId
        // 在生产环境中，应该通过 JWT 验证身份
        if (userId == null || userId.isBlank()) {
            return ResponseEntity.status(401).body(Map.of("code", 401, "msg", "未提供用户ID"));
        }

        String fileId = UUID.randomUUID().toString();
        String originalFilename = file.getOriginalFilename();
        String extension = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            extension = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String savedFilename = fileId + extension;

        try {
            Path uploadDir = agentWorkspace.getFile().toPath()
                    .resolve("ws").resolve(userId);
            Files.createDirectories(uploadDir);

            Path filePath = uploadDir.resolve(savedFilename);
            file.transferTo(filePath.toFile());

            log.info("[WS-Upload] File uploaded: userId={}, fileId={}, size={}",
                    userId, fileId, file.getSize());

            return ResponseEntity.ok(Map.of(
                    "code", 0,
                    "msg", "上传成功",
                    "data", Map.of(
                            "fileId", fileId,
                            "fileName", originalFilename != null ? originalFilename : savedFilename,
                            "mimeType", file.getContentType() != null ? file.getContentType() : "application/octet-stream",
                            "size", file.getSize()
                    )
            ));
        } catch (IOException e) {
            log.error("[WS-Upload] Failed to upload file for user: {}", userId, e);
            return ResponseEntity.internalServerError().body(Map.of("code", 500, "msg", "文件上传失败"));
        }
    }
}
