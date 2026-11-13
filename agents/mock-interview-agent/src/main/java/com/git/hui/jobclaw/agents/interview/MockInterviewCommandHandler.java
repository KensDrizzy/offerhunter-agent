package com.git.hui.jobclaw.agents.interview;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.cli.SystemCommandHandler;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.function.Function;

/**
 * `/interview` 命令处理器：校验 VIP/ADMIN 角色权限并绑定会话至 MockInterviewAgent。
 *
 * // AI-GENERATED AIDEV-NOTE: 拦截非 VIP 调用并将会话绑定至模拟面试官。
 */
@Component
public class MockInterviewCommandHandler implements SystemCommandHandler {

    private final SessionAgentBinder sessionBinder;
    private final ObjectProvider<IUserService> userServiceProvider;

    public MockInterviewCommandHandler(SessionAgentBinder sessionBinder,
                                       ObjectProvider<IUserService> userServiceProvider) {
        this.sessionBinder = sessionBinder;
        this.userServiceProvider = userServiceProvider;
    }

    @Override
    public boolean supports(String command) {
        if (command == null) {
            return false;
        }
        String trimmed = command.trim().toLowerCase();
        return "/interview".equals(trimmed) || trimmed.startsWith("/interview ");
    }

    @Override
    public boolean handle(ChannelReceiveMessage msg,
                          UserConversationInfo conversationInfo,
                          String command,
                          Function<String, Boolean> process) {
        String userId = conversationInfo.jobClawUserId();
        IUserService userService = userServiceProvider.getIfAvailable();
        UserRoleEnum role = userService != null ? userService.getRole(userId) : UserRoleEnum.NORMAL;

        boolean allowed = AgentPermission.VIP.enabled(role) || AgentPermission.ADMIN.enabled(role);
        if (!allowed) {
            return process.apply("【模拟面试追问官】为求职派 VIP 专享能力。开通 VIP 后可围绕目标岗位 JD 与个人简历开展「技术原理 -> 项目深挖 -> 场景设计 -> 综合面评」四阶段状态化模拟面试，并自动沉淀薄弱点复盘清单。");
        }

        sessionBinder.bind(
                userId,
                conversationInfo.conversationId(),
                PresetAgentIntro.MOCK_INTERVIEW.getAgentId()
        );

        String args = command.trim().substring("/interview".length()).trim();
        if (args.isEmpty()) {
            return process.apply("""
                    已进入【VIP 状态化模拟面试官】会话模式。
                    请发送 `/interview <岗位ID>`（例如 `/interview 1024`），或直接用自然语言说明你要模拟面试的目标公司与岗位方向，我将结合你的画像自动规划四阶段面试并开始第一问。
                    """.trim());
        }
        // 带参数启动时返回 false，由 MsgRouter 直接转发给已绑定的 MockInterviewAgent
        return false;
    }

    @Override
    public PresetAgentIntro getIntentType() {
        return PresetAgentIntro.MOCK_INTERVIEW;
    }
}
