package com.git.hui.jobclaw.core.router;

import cn.hutool.core.util.NumberUtil;
import com.git.hui.jobclaw.core.agent.BizAgent;
import com.git.hui.jobclaw.core.agent.IIdentityAgent;
import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.models.LlmRspCell;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserBo;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.AgentPermission;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.bus.ChannelEventPublisher;
import com.git.hui.jobclaw.core.bus.event.MessageReceivedEvent;
import com.git.hui.jobclaw.core.bus.event.MessageResponseEvent;
import com.git.hui.jobclaw.core.bus.event.UserConnectedEvent;
import com.git.hui.jobclaw.core.channel.ChannelReceiveMessage;
import com.git.hui.jobclaw.core.channel.ChannelRegistry;
import com.git.hui.jobclaw.core.channel.ChannelResponseMessage;
import com.git.hui.jobclaw.core.cli.SystemCommandDispatcher;
import com.git.hui.jobclaw.core.guardrails.GuardrailContext;
import com.git.hui.jobclaw.core.monitor.GenAiTracingSupport;
import com.git.hui.jobclaw.core.router.intent.AgentRegistry;
import com.git.hui.jobclaw.core.router.intent.AgentRouter;
import com.git.hui.jobclaw.core.router.intent.IntentClassifier;
import com.git.hui.jobclaw.core.router.intent.SessionAgentBinder;
import com.git.hui.jobclaw.core.router.intent.classifier.IntentClassificationRes;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import io.micrometer.observation.Observation;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Optional;

/**
 * 消息网关路由，所有channel传入的消息都需要先经过MsgRouter来实现路由转发到具体的Agent，执行相关业务操作，然后再将消息分发出去
 *
 * @author YiHui
 * @date 2026/4/17
 */
@Slf4j
@Component
public class MsgRouter {

    private final ChannelRegistry channelRegistry;

    private final ChannelEventPublisher channelEventPublisher;

    private final LlmCaller llmCaller;

    private final IIdentityAgent identityAgent;

    // ==== Intent & Agent Routing ====
    private final IntentClassifier intentClassifier;
    private final AgentRouter agentRouter;
    private final SessionAgentBinder sessionBinder;
    private final AgentRegistry agentRegistry;
    private final SystemCommandDispatcher commandDispatcher;

    @Setter
    @Autowired(required = false)
    private IUserService userService;

    @Setter
    @Autowired(required = false)
    private GenAiTracingSupport tracingSupport;

    public MsgRouter(ChannelRegistry channelRegistry,
                     ChannelEventPublisher channelEventPublisher,
                     LlmCaller simpleLlmCaller,
                     IIdentityAgent identityAgent,
                     IntentClassifier compositeIntentClassifier,
                     AgentRouter agentRouter,
                     SessionAgentBinder sessionBinder,
                     AgentRegistry agentRegistry,
                     SystemCommandDispatcher commandDispatcher) {
        this.channelRegistry = channelRegistry;
        this.channelEventPublisher = channelEventPublisher;
        this.llmCaller = simpleLlmCaller;
        this.identityAgent = identityAgent;
        this.intentClassifier = compositeIntentClassifier;
        this.agentRouter = agentRouter;
        this.sessionBinder = sessionBinder;
        this.agentRegistry = agentRegistry;
        this.commandDispatcher = commandDispatcher;
    }

    /**
     * 处理消息接收事件
     * 流程：身份检查 → 意图识别 → Agent路由 → 执行响应
     */
    @Async
    @EventListener
    public void onMessageReceived(MessageReceivedEvent event) {
        // AI-GENERATED AIDEV-NOTE: 异步路由异常也要回复用户，配额或限流异常返回明确引导文案
        try {
            handleMessageReceived(event);
        } catch (Exception e) {
            Optional<BizException> bizOpt = findBizException(e);
            if (bizOpt.isPresent()) {
                sendTextResponse(event.getOriginalMessage(), formatBizExceptionGuidance(bizOpt.get()));
                return;
            }
            log.error("处理用户消息失败: {}", event.getOriginalMessage().getMsgId(), e);
            sendTextResponse(event.getOriginalMessage(), "抱歉，暂时无法处理这条消息，请稍后重试。");
        }
    }

    // AI-GENERATED AIDEV-NOTE: 挂载请求角色上下文与 GenAI 路由追踪 Span，并在结束时清理防串租户
    private void handleMessageReceived(MessageReceivedEvent event) {
        var msg = event.getOriginalMessage();
        String jobClawUserId = msg.getJobClawUserId();
        String fromUserId = msg.getFromUserId();
        String channel = msg.getChannel();
        String userMessage = msg.getMessage() == null ? "" : msg.getMessage();
        UserConversationInfo conversationInfo = new UserConversationInfo(jobClawUserId, channel, fromUserId, msg.isGroupTalk());
        String conversationId = conversationInfo.conversationId();

        UserRoleEnum userRole = resolveUserRole(jobClawUserId);
        boolean createdReqContext = bindReqContextIfAbsent(jobClawUserId, conversationId, userRole);
        GuardrailContext.clear();
        GuardrailContext.currentOrInit();

        GenAiTracingSupport tracing = resolveTracingSupport();
        Observation previousObs = GenAiTracingSupport.currentParent();
        Observation routeObs = tracing != null
                ? tracing.startRouteObservation(jobClawUserId, conversationId, channel, "MsgRouter")
                : null;
        Throwable routeErr = null;
        try {
            // Step 2: 系统命令处理 - 使用统一的命令调度器
            if (commandDispatcher.isSystemCommand(userMessage)) {
                if (commandDispatcher.executeCommand(msg, conversationInfo, userMessage, str -> sendTextResponse(msg, str))) {
                    log.info("System command executed for user: {} to Response: {}", jobClawUserId, userMessage);
                    return;
                }
            }

            // AI-GENERATED AIDEV-NOTE: 帮助及切换命令无需画像，普通对话仍执行身份采集。
            if (!msg.isGroupTalk() && identityAgent.triggerToCollectIdentity(conversationInfo, userMessage)) {
                log.info("Message handled by unified initializer for user: {}", jobClawUserId);
                return;
            }

            // step 2.5: 如果使用的是 /<AgentId> + 文案，则表示主动切换使用某个BizAgent（含受限Agent统一进入routeToAgent校验权限）
            if (userMessage.startsWith("/")) {
                String cmdToken = userMessage.substring(1).split("\\s+", 2)[0];
                Optional<BizAgent> explicitAgent = agentRegistry.getAgent(cmdToken);
                if (explicitAgent.isPresent()) {
                    String targetId = explicitAgent.get().getAgentIntro().getAgentId();
                    log.info("User {} requests agent {} via slash command", jobClawUserId, targetId);
                    routeToAgent(targetId, msg, conversationInfo);
                    return;
                }
            }

            // Step 3: 判断是否需要意图识别
            if (!sessionBinder.needsIntentRecognition(jobClawUserId, conversationId, userMessage)) {
                String agentId = sessionBinder.getBoundAgentId(jobClawUserId, conversationId).orElse(null);
                routeToAgent(agentId, msg, conversationInfo);
                return;
            }

            // Step 4: 意图识别
            IntentClassificationRes classification = intentClassifier.classify(conversationInfo, userMessage, java.util.Collections.emptyList());
            log.info("Intent classification: {}", classification);

            // Step 5: 路由到Agent
            Optional<String> currentBoundAgent = sessionBinder.getBoundAgentId(jobClawUserId, conversationId);
            AgentRouter.RouterResult routeResult = agentRouter.route(classification, currentBoundAgent);

            // Step 8: 绑定会话状态（仅在有权限且新会话时绑定）
            if (routeResult.isNewSession()) {
                boolean canBind = agentRegistry.getAgent(routeResult.agentId())
                        .map(a -> a.permission().enabled(userRole))
                        .orElse(false);
                if (canBind) {
                    sessionBinder.bind(jobClawUserId, conversationId, routeResult.agentId());
                    sessionBinder.addIntentHistory(jobClawUserId, conversationId, classification.intentType(), classification.confidence());
                }
            }

            // Step 9: 执行Agent
            routeToAgent(routeResult.agentId(), msg, conversationInfo);
        } catch (RuntimeException e) {
            routeErr = e;
            throw e;
        } finally {
            if (tracing != null) {
                tracing.finishRouteObservation(routeObs, previousObs, routeErr);
            }
            if (!msg.isStream()) {
                GuardrailContext.clear();
            }
            if (createdReqContext) {
                ReqInfoContext.clear();
            }
        }
    }

    /**
     * 路由到指定Agent执行（强制校验RBAC权限，拦截配额耗尽/限流/安全护栏异常）
     */
    public void routeToAgent(String agentId, ChannelReceiveMessage msg, UserConversationInfo conversationInfo) {
        BizAgent agent = agentRegistry.getAgent(agentId).orElseGet(() -> agentRegistry.getDefaultAgent().orElse(null));

        if (agent == null) {
            log.error("未找到Agent: {}", agentId);
            sendTextResponse(msg, "没有找到可用的Agent哦，请稍后再试。");
            return;
        }

        UserRoleEnum userRole = resolveUserRole(conversationInfo.jobClawUserId());
        if (!agent.permission().enabled(userRole)) {
            log.warn("拦截越权调用: user={}, role={}, targetAgent={}, requiredPermission={}",
                    conversationInfo.jobClawUserId(), userRole, agent.getAgentIntro().getAgentId(), agent.permission());
            sendTextResponse(msg, buildPermissionDeniedMessage(agent));
            return;
        }

        log.info("Agent 开始执行用户请求：{}", agent.getAgentIntro());
        conversationInfo.setAgent(agent.getAgentIntro().getAgentId());
        try {
            String response = null;
            Flux<LlmRspCell> streamRes = null;
            if (msg.isStream()) {
                Flux<LlmRspCell> rawStream = agent.stream(conversationInfo, msg);
                if (rawStream != null) {
                    streamRes = rawStream
                            .onErrorResume(err -> {
                                Optional<BizException> bizOpt = findBizException(err);
                                if (bizOpt.isPresent()) {
                                    return Flux.just(new LlmRspCell(null, formatBizExceptionGuidance(bizOpt.get()), null));
                                }
                                return Flux.error(err);
                            })
                            .doFinally(signal -> GuardrailContext.clear());
                }
            } else {
                response = agent.process(conversationInfo, msg);
            }

            if (response == null && streamRes == null) {
                fallbackToLlm(msg, conversationInfo);
                return;
            }

            sendTextResponse(msg, response, streamRes);
        } catch (Exception e) {
            Optional<BizException> bizOpt = findBizException(e);
            if (bizOpt.isPresent()) {
                log.info("业务规则拦截用户请求: user={}, code={}, msg={}",
                        conversationInfo.jobClawUserId(), bizOpt.get().getCode(), bizOpt.get().getMsg());
                sendTextResponse(msg, formatBizExceptionGuidance(bizOpt.get()));
                return;
            }
            log.error("Agent执行失败: {}", agentId, e);
            fallbackToLlm(msg, conversationInfo);
        }
    }

    /**
     * 回退到LLM响应
     */
    private void fallbackToLlm(ChannelReceiveMessage msg, UserConversationInfo conversationInfo) {
        try {
            if (msg.isStream()) {
                Flux<LlmRspCell> streamRes = llmCaller.stream(conversationInfo, new Prompt(msg.getMessage()), LlmRspCell::of)
                        .onErrorResume(err -> {
                            Optional<BizException> bizOpt = findBizException(err);
                            if (bizOpt.isPresent()) {
                                return Flux.just(new LlmRspCell(null, formatBizExceptionGuidance(bizOpt.get()), null));
                            }
                            return Flux.error(err);
                        })
                        .doFinally(signal -> GuardrailContext.clear());
                sendTextResponse(msg, null, streamRes);
            } else {
                var response = llmCaller.call(conversationInfo, new Prompt(msg.getMessage()));
                sendTextResponse(msg, response);
            }
        } catch (Exception e) {
            Optional<BizException> bizOpt = findBizException(e);
            if (bizOpt.isPresent()) {
                sendTextResponse(msg, formatBizExceptionGuidance(bizOpt.get()));
                return;
            }
            log.error("LLM响应失败", e);
            sendTextResponse(msg, "抱歉，服务出现故障，请稍后再试。");
        }
    }

    private UserRoleEnum resolveUserRole(String jobClawUserId) {
        ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
        if (reqInfo != null && reqInfo.getUser() != null && reqInfo.getUser().role() != null) {
            return reqInfo.getUser().role();
        }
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

    private boolean bindReqContextIfAbsent(String jobClawUserId, String conversationId, UserRoleEnum role) {
        if (ReqInfoContext.getReqInfo() != null && ReqInfoContext.getReqInfo().getUser() != null) {
            return false;
        }
        ReqInfoContext.ReqInfo info = new ReqInfoContext.ReqInfo();
        Long uid = NumberUtil.isNumber(jobClawUserId) ? Long.parseLong(jobClawUserId) : 0L;
        info.setUserId(uid);
        info.setChatId(conversationId);
        info.setUser(new UserBo(uid, jobClawUserId, null, role));
        ReqInfoContext.addReqInfo(info);
        return true;
    }

    private GenAiTracingSupport resolveTracingSupport() {
        return this.tracingSupport != null ? this.tracingSupport : SpringUtil.getBeanOrNull(GenAiTracingSupport.class);
    }

    private static String buildPermissionDeniedMessage(BizAgent agent) {
        String title = agent.getAgentIntro() != null ? agent.getAgentIntro().getIntro() : "当前高阶能力";
        if (agent.permission() == AgentPermission.VIP) {
            return "当前功能（" + title + "）为 VIP 会员专享权益，开通会员后即可解锁状态化模拟面试、高阶模型与充足算力额度~";
        }
        if (agent.permission() == AgentPermission.ADMIN) {
            return "抱歉，当前功能（" + title + "）仅限管理员账号操作，您当前账号暂无访问权限。";
        }
        return StatusEnum.FORBID_ERROR.getMsg();
    }

    private static Optional<BizException> findBizException(Throwable error) {
        Throwable cursor = error;
        int depth = 0;
        while (cursor != null && depth++ < 10) {
            if (cursor instanceof BizException biz) {
                return Optional.of(biz);
            }
            cursor = cursor.getCause();
        }
        return Optional.empty();
    }

    private static String formatBizExceptionGuidance(BizException biz) {
        int code = biz.getCode();
        if (code == StatusEnum.QUOTA_EXHAUSTED.getCode()) {
            return (biz.getMsg() != null && !biz.getMsg().isBlank()) ? biz.getMsg() : StatusEnum.QUOTA_EXHAUSTED.getMsg();
        }
        if (code == StatusEnum.RATE_LIMITED.getCode()) {
            return (biz.getMsg() != null && !biz.getMsg().isBlank()) ? biz.getMsg() : StatusEnum.RATE_LIMITED.getMsg();
        }
        String msg = biz.getMsg();
        return (msg != null && !msg.isBlank()) ? msg : StatusEnum.UNEXPECT_ERROR.getMsg();
    }

    private boolean sendTextResponse(ChannelReceiveMessage msg, String content) {
        return this.sendTextResponse(msg, content, null);
    }

    /**
     * 发送文本响应
     */
    private boolean sendTextResponse(ChannelReceiveMessage msg, String content, Flux<LlmRspCell> streamContents) {
        ChannelResponseMessage responseMessage = ChannelResponseMessage.builder()
                .jobClawUserId(msg.getJobClawUserId())
                .toUserId(msg.getFromUserId())
                .type(ChannelResponseMessage.ResponseMessageType.TEXT)
                .content(content)
                .streamContents(streamContents)
                .passThrough(msg.getPassThrough())
                .build();

        channelEventPublisher.publishMessageResponse(
                "RSP_" + System.currentTimeMillis(),
                msg.getMsgId(),
                msg.getChannel(),
                responseMessage
        );
        return true;
    }

    /**
     * 处理消息响应事件 - 发送响应到通道
     */
    @Async
    @EventListener
    public void onMessageResponse(MessageResponseEvent event) {
        // 这里接收到业务Agent的执行返回，此时我们需要将返回结果发送到对应的通道中
        // 这里需要通过 ChannelRegistry 找到对应的通道，然后执行消息响应
        var channel = channelRegistry.getChannel(event.getChannel());
        if (channel == null) {
            log.error("找不到对应的通道，请确认这个通道是否正常注册：{}", event.getChannel());
            return;
        }
        log.debug("Publishing MessageResponseEvent: responseId={}, channel={}, msg={}",
                event.getResponseId(),
                event.getChannel(),
                event.getResponseMessage());
        channel.responseToUser(event.getResponseMessage());
    }


    /**
     * 接收到用户连接事件
     *
     * @param event
     */
    @Async
    @EventListener
    public void onImBotConnected(UserConnectedEvent event) {
        // 给用户发送一个欢迎的消息
        String template = """
                您已经成功联通求职派啦，现在您可以直接通过对话和求职派进行沟通了~
                """;
        // 发送一条欢迎语句给连接用户
        channelEventPublisher.publishProactiveMessage("HI_" + System.currentTimeMillis(),
                event.getUserId(),
                event.getChannel(),
                template);
    }
}
