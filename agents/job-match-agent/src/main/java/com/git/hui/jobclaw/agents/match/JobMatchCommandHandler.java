package com.git.hui.jobclaw.agents.match;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.cli.SystemCommandHandler;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import org.springframework.stereotype.Component;

import java.util.function.Function;

/**
 * `/match` 命令处理器：支持绑定会话并按参数转发给 JobMatchAgent。
 *
 * // AI-GENERATED AIDEV-NOTE: 绑定岗位匹配度诊断会话并将带参命令转发 Agent。
 */
@Component
public class JobMatchCommandHandler implements SystemCommandHandler {

    private final SessionAgentBinder sessionBinder;

    public JobMatchCommandHandler(SessionAgentBinder sessionBinder) {
        this.sessionBinder = sessionBinder;
    }

    @Override
    public boolean supports(String command) {
        if (command == null) {
            return false;
        }
        String trimmed = command.trim().toLowerCase();
        return "/match".equals(trimmed) || trimmed.startsWith("/match ");
    }

    @Override
    public boolean handle(ChannelReceiveMessage msg,
                          UserConversationInfo conversationInfo,
                          String command,
                          Function<String, Boolean> process) {
        sessionBinder.bind(
                conversationInfo.jobClawUserId(),
                conversationInfo.conversationId(),
                PresetAgentIntro.JOB_MATCH.getAgentId()
        );
        String args = command.trim().substring("/match".length()).trim();
        if (args.isEmpty()) {
            return process.apply("""
                    已切换到【岗位匹配度诊断助手】。
                    你可以直接发送：
                    1. `/match <岗位ID>`（例如 `/match 1024`）结合你的个人画像评估目标岗位；
                    2. 发送岗位编号并粘贴你的简历 Markdown 摘要，获取硬门槛核验、技能缺口与简历改写建议。
                    """.trim());
        }
        // 返回 false 交由 MsgRouter 继续路由到已绑定的 JobMatchAgent（兼容流式与同步回复）
        return false;
    }

    @Override
    public PresetAgentIntro getIntentType() {
        return PresetAgentIntro.JOB_MATCH;
    }
}
