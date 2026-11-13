package com.git.hui.jobclaw.core.agent.models;

import com.git.hui.jobclaw.core.utils.MD5Utils;

//public record UserConversationInfo(String jobClawUserId, String channel, String conversationId, boolean group) {
//
//}

public class UserConversationInfo {
    private String jobClawUserId;
    private String channel;
    /**
     * 会话id
     */
    private String conversationId;
    /**
     * 是否群聊
     */
    private boolean group;

    private String agent;

    public UserConversationInfo(String jobClawUserId, String channel, String conversationId, boolean group) {
        this.jobClawUserId = jobClawUserId;
        this.channel = channel;
        this.conversationId = conversationId;
        this.group = group;
    }

    public String jobClawUserId() {
        return jobClawUserId;
    }

    public String channel() {
        return channel;
    }

    public String conversationId() {
        return conversationId;
    }

    public boolean group() {
        return group;
    }

    public UserConversationInfo setAgent(String agent) {
        this.agent = agent;
        return this;
    }

    public String agent() {
        return agent;
    }

    public static UserConversationInfo parse(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return new UserConversationInfo("guest", "default", "default", false);
        }
        // 标准格式：jobClawUserId:channel:conversationId:group:agent
        if (conversationId.contains(":")) {
            String[] parts = conversationId.split(":", 5);
            String userId = parts[0].isBlank() ? "guest" : parts[0];
            String channel = parts.length > 1 && !parts[1].isBlank() ? parts[1] : "default";
            String convId = parts.length > 2 && !parts[2].isBlank() ? parts[2] : conversationId;
            boolean isGroup = parts.length > 3 && "1".equals(parts[3]);
            var userConversation = new UserConversationInfo(userId, channel, convId, isGroup);
            if (parts.length > 4 && !"null".equals(parts[4]) && !parts[4].isBlank()) {
                userConversation.setAgent(parts[4]);
            }
            return userConversation;
        }
        // 兼容短横线格式（如测试或旧会话 user1-conv1）
        int dashIdx = conversationId.indexOf('-');
        if (dashIdx > 0 && dashIdx < conversationId.length() - 1) {
            return new UserConversationInfo(
                    conversationId.substring(0, dashIdx),
                    "default",
                    conversationId.substring(dashIdx + 1),
                    false
            );
        }
        return new UserConversationInfo("guest", "default", conversationId, false);
    }

    public static String generateConversationId(String jobClawUserId, String channel, String conversationId, boolean group, String agent) {
        // 由于用户传入的 conversationId 可能存在各种格式，为了统一，我们使用md5进行修剪
        return jobClawUserId + ":" + channel + ":" + MD5Utils.md5(conversationId) + ":" + (group ? "1" : "0") + ":" + agent;
    }

    public String genId() {
        return generateConversationId(jobClawUserId, channel, conversationId, group, agent);
    }
}