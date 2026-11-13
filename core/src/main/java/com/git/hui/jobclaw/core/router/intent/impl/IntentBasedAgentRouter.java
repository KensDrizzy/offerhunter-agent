package com.git.hui.jobclaw.core.router.intent.impl;

import com.git.hui.jobclaw.core.agent.BizAgent;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.router.intent.AgentRegistry;
import com.git.hui.jobclaw.core.router.intent.AgentRouter;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import com.git.hui.jobclaw.core.router.intent.classifier.IntentClassificationRes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 基于意图的Agent路由实现
 *
 * 路由逻辑：
 * 1. 如果存在绑定Agent且支持新意图，保持
 * 2. 否则根据意图类型路由到合适的Agent
 * 3. 兜底使用默认Agent
 *
 * @author YiHui
 * @date 2026/4/17
 */
@Slf4j
@Component
public class IntentBasedAgentRouter implements AgentRouter {

    private final AgentRegistry agentRegistry;
    private final SessionAgentBinder sessionBinder;

    public IntentBasedAgentRouter(AgentRegistry agentRegistry, SessionAgentBinder sessionBinder) {
        this.agentRegistry = agentRegistry;
        this.sessionBinder = sessionBinder;
    }

    @Override
    public RouterResult route(IntentClassificationRes classification, Optional<String> currentBoundAgent) {
        PresetAgentIntro intentType = classification.intentType();
        UserRoleEnum currentRole = resolveContextRole();

        // 1. 系统意图特殊处理
        if (intentType == PresetAgentIntro.HELP) {
            return new RouterResult(intentType.getAgentId(), true, "系统意图: HELP");
        }
        if (intentType == PresetAgentIntro.LIST_AGENTS) {
            return new RouterResult(intentType.getAgentId(), true, "系统意图: LIST_AGENTS");
        }
        if (intentType == PresetAgentIntro.RESET) {
            return new RouterResult(intentType.getAgentId(), false, "系统意图: RESET");
        }
        if (intentType == PresetAgentIntro.SWITCH_AGENT) {
            return new RouterResult(intentType.getAgentId(), false, "系统意图: SWITCH_AGENT");
        }

        // 2. 检查是否应该保持当前Agent（需同时具备访问权限）
        if (currentBoundAgent.isPresent()) {
            String boundAgentId = currentBoundAgent.get();
            boolean authorized = agentRegistry.getAgent(boundAgentId)
                    .map(a -> a.permission().enabled(currentRole))
                    .orElse(false);

            if (authorized && shouldKeepAgent(boundAgentId, intentType)) {
                log.debug("保持当前Agent: {} -> {}", boundAgentId, intentType);
                return RouterResult.continuing(boundAgentId, "保持绑定Agent: " + boundAgentId);
            }

            if (authorized && agentRegistry.isAgentSuitable(boundAgentId, intentType)) {
                log.debug("Agent {} 支持意图 {}，继续使用", boundAgentId, intentType);
                return RouterResult.continuing(boundAgentId, "Agent支持新意图: " + intentType);
            }
        }

        // 3. 若该意图存在专属受限Agent且当前角色未授权，直接返回该受限Agent由MsgRouter统一返回友好权限提示（不写入会话绑定）
        Optional<BizAgent> deniedPrimary = agentRegistry.findDeniedAgentForIntent(intentType, currentRole);
        if (deniedPrimary.isPresent()) {
            String deniedId = deniedPrimary.get().getAgentIntro().getAgentId();
            return new RouterResult(deniedId, false, "受限意图待权限引导: " + intentType);
        }

        // 4. 根据意图路由到当前角色有权访问的Agent
        List<BizAgent> suitableAgents = agentRegistry.getAgentsForIntent(intentType, currentRole);

        if (!suitableAgents.isEmpty()) {
            BizAgent selectedAgent = suitableAgents.get(0);
            boolean isNew = currentBoundAgent.isEmpty() ||
                    !currentBoundAgent.get().equals(selectedAgent.getAgentIntro().getAgentId());

            return new RouterResult(
                    selectedAgent.getAgentIntro().getAgentId(),
                    isNew,
                    "根据意图 " + intentType + " 路由到 " + selectedAgent.getAgentIntro());
        }

        // 5. 兜底到默认Agent
        Optional<BizAgent> defaultAgent = agentRegistry.getDefaultAgent();
        if (defaultAgent.isPresent()) {
            return new RouterResult(
                    defaultAgent.get().getAgentIntro().getAgentId(),
                    false,
                    "未找到合适Agent，使用默认");
        }

        // 6. 最兜底：创建__unknown__标记，让MsgRouter处理
        return new RouterResult("__unknown__", false, "无可用Agent");
    }

    private UserRoleEnum resolveContextRole() {
        ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
        if (reqInfo != null && reqInfo.getUser() != null && reqInfo.getUser().role() != null) {
            return reqInfo.getUser().role();
        }
        return UserRoleEnum.NORMAL;
    }

    @Override
    public RouterResult routeTo(String agentId) {
        boolean exists = agentRegistry.hasAgent(agentId);

        if (exists) {
            return new RouterResult(agentId, true, "强制路由到: " + agentId);
        }

        // Agent不存在，尝试获取默认
        return agentRegistry.getDefaultAgent()
                .map(agent -> new RouterResult(agent.getAgentIntro().getAgentId(), true,
                        "Agent " + agentId + " 不存在，使用默认"))
                .orElse(new RouterResult("__unknown__", true,
                        "Agent不存在且无默认"));
    }

    @Override
    public boolean shouldKeepAgent(String currentAgentId, PresetAgentIntro newIntentType) {
        // AIDEV-NOTE: 这里可以实现更复杂的保持逻辑
        // 例如：某些意图类型之间可以保持，某些不行

        // 不保持系统意图
        if (newIntentType == PresetAgentIntro.HELP ||
                newIntentType == PresetAgentIntro.LIST_AGENTS ||
                newIntentType == PresetAgentIntro.RESET ||
                newIntentType == PresetAgentIntro.SWITCH_AGENT) {
            return false;
        }

        // 检查Agent支持新意图
        return agentRegistry.isAgentSuitable(currentAgentId, newIntentType);
    }
}