package com.git.hui.jobclaw.core.router.intent.impl;

import cn.hutool.core.util.NumberUtil;
import com.git.hui.jobclaw.core.agent.BizAgent;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.router.intent.AgentRegistry;
import com.git.hui.jobclaw.core.router.intent.PresetAgentIntro;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 默认Agent注册中心实现
 *
 * AIDEV-NOTE: 意图类型到Agent的默认映射
 * 支持配置化扩展
 *
 * @author YiHui
 * @date 2026/4/17
 */
@Slf4j
public class DefaultAgentRegistry implements AgentRegistry {

    private final Map<String, BizAgent> agents = new ConcurrentHashMap<>();
    private BizAgent defaultAgent;
    @Setter
    private IUserService userService;

    // 意图类型 -> Agent ID列表（按优先级）
    // AIDEV-NOTE: 可配置化
    private static final Map<PresetAgentIntro, List<String>> INTENT_AGENT_MAPPING = Map.ofEntries(
            Map.entry(PresetAgentIntro.COLLECT, List.of(PresetAgentIntro.COLLECT.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.RECOMMEND, List.of(PresetAgentIntro.RECOMMEND.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.JOB_MATCH, List.of(PresetAgentIntro.JOB_MATCH.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.MOCK_INTERVIEW, List.of(PresetAgentIntro.MOCK_INTERVIEW.getAgentId())),
            Map.entry(PresetAgentIntro.SUBSCRIBE, List.of(PresetAgentIntro.SUBSCRIBE.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.QUERY, List.of(PresetAgentIntro.QUERY.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.PROFILE, List.of(PresetAgentIntro.PROFILE.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.HELP, List.of(PresetAgentIntro.HELP.getAgentId(), PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.DEFAULT, List.of(PresetAgentIntro.DEFAULT.getAgentId())),
            Map.entry(PresetAgentIntro.SWITCH_AGENT, List.of()),
            Map.entry(PresetAgentIntro.LIST_AGENTS, List.of()),
            Map.entry(PresetAgentIntro.RESET, List.of())
    );

    @Override
    public void register(BizAgent agent) {
        if (agent == null || agent.getAgentIntro() == null) {
            log.warn("尝试注册无效Agent: {}", agent);
            return;
        }

        agents.put(agent.getAgentIntro().getAgentId(), agent);

        // 如果是默认Agent
        if (PresetAgentIntro.DEFAULT.equals(agent.getAgentIntro())) {
            defaultAgent = agent;
        }

        log.info("注册Agent: {}", agent.getAgentIntro());
    }

    @Override
    public Optional<BizAgent> getAgent(String agentId) {
        if (agentId == null) {
            return Optional.empty();
        }
        agentId = agentId.trim();
        var agent = agents.get(agentId);
        if (agent != null) {
            return Optional.of(agent);
        }
        // 忽略大小写，看是否能找到对应的Agent
        for (Map.Entry<String, BizAgent> entry : agents.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(agentId)) {
                return Optional.of(entry.getValue());
            }
        }
        return Optional.empty();
    }

    // AI-GENERATED AIDEV-NOTE: 意图路由阶段强制校验 AgentPermission，防止普通用户越权获取受限 Agent
    @Override
    public List<BizAgent> getAgentsForIntent(PresetAgentIntro intentType) {
        return getAgentsForIntent(intentType, resolveCurrentRole());
    }

    @Override
    public List<BizAgent> getAgentsForIntent(PresetAgentIntro intentType, UserRoleEnum role) {
        UserRoleEnum effectiveRole = role == null ? UserRoleEnum.NORMAL : role;
        return resolveCandidatesForIntent(intentType).stream()
                .filter(agent -> agent.permission().enabled(effectiveRole))
                .collect(Collectors.toList());
    }

    @Override
    public Optional<BizAgent> findDeniedAgentForIntent(PresetAgentIntro intentType, UserRoleEnum role) {
        if (intentType == null) {
            return Optional.empty();
        }
        UserRoleEnum effectiveRole = role == null ? UserRoleEnum.NORMAL : role;
        List<BizAgent> candidates = resolveCandidatesForIntent(intentType);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        BizAgent primary = candidates.get(0);
        if (!primary.permission().enabled(effectiveRole)) {
            return Optional.of(primary);
        }
        return Optional.empty();
    }

    private List<BizAgent> resolveCandidatesForIntent(PresetAgentIntro intentType) {
        if (intentType == null) {
            return List.of();
        }
        List<String> agentIds = INTENT_AGENT_MAPPING.get(intentType);
        if (agentIds == null || agentIds.isEmpty()) {
            return agents.values().stream()
                    .filter(agent -> agent.supportsIntent(intentType))
                    .sorted(Comparator.comparingInt(BizAgent::getPriority).reversed())
                    .collect(Collectors.toList());
        }
        // 按映射顺序排前，同组内保持声明优先级（首要业务 Agent 优先于兜底 default）
        return agentIds.stream()
                .map(agents::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    @Override
    public Optional<BizAgent> getDefaultAgent() {
        if (defaultAgent != null) {
            return Optional.of(defaultAgent);
        }

        // 查找任意一个全员可用Agent作为默认，禁止将受限Agent当作默认兜底
        return agents.values().stream()
                .filter(BizAgent::isAvailable)
                .filter(agent -> agent.permission().enabled(UserRoleEnum.NORMAL))
                .findFirst();
    }

    @Override
    public List<BizAgent> getAllAgents(String jobClawUserId) {
        UserRoleEnum role = resolveRoleByUserId(jobClawUserId);
        return agents.values().stream()
                .filter(agent -> agent.permission().enabled(role))
                .collect(Collectors.toList());
    }

    private UserRoleEnum resolveCurrentRole() {
        ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
        if (reqInfo != null) {
            if (reqInfo.getUser() != null && reqInfo.getUser().role() != null) {
                return reqInfo.getUser().role();
            }
            if (reqInfo.getUserId() != null) {
                return resolveRoleByUserId(String.valueOf(reqInfo.getUserId()));
            }
        }
        return UserRoleEnum.NORMAL;
    }

    private UserRoleEnum resolveRoleByUserId(String jobClawUserId) {
        if (jobClawUserId == null || !NumberUtil.isNumber(jobClawUserId)) {
            return UserRoleEnum.NORMAL;
        }
        IUserService svc = this.userService != null ? this.userService : SpringUtil.getBeanOrNull(IUserService.class);
        if (svc == null) {
            return UserRoleEnum.NORMAL;
        }
        UserRoleEnum role = svc.getRole(jobClawUserId);
        return role != null ? role : UserRoleEnum.NORMAL;
    }

    @Override
    public boolean unregister(String agentId) {
        if (agentId == null) {
            return false;
        }

        BizAgent removed = agents.remove(agentId);
        if (removed != null) {
            log.info("注销Agent: {}", agentId);
            try {
                removed.destroy();
            } catch (Exception e) {
                log.error("销毁Agent失败: {}", agentId, e);
            }
            return true;
        }
        return false;
    }
}
