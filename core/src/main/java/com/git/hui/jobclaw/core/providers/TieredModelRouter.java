package com.git.hui.jobclaw.core.providers;

import cn.hutool.core.util.NumberUtil;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 分级模型路由器与熔断自动故障转移（Failover）组件：
 * 1. 按用户等级（FREE vs VIP/ADMIN）自动分配高性价比轻量模型或高阶旗舰模型；
 * 2. 对供应商连续异常进行计数熔断，在主供应商不可用时自动无缝切换到健康备用供应商。
 */
@Slf4j
@Component
@EnableConfigurationProperties(TieredModelProperties.class)
public class TieredModelRouter {

    private final TieredModelProperties properties;
    private final Map<String, CircuitState> circuitStates = new ConcurrentHashMap<>();

    @Setter
    private Clock clock = Clock.systemUTC();

    @Setter
    @Autowired(required = false)
    // AIDEV-NOTE: AI-GENERATED 用户服务依赖模型，延迟到路由请求时解析。
    @Lazy
    private IUserService userService;

    public TieredModelRouter() {
        this(new TieredModelProperties());
    }

    @Autowired
    public TieredModelRouter(TieredModelProperties properties) {
        this.properties = properties != null ? properties : new TieredModelProperties();
    }

    /**
     * 按用户角色决策默认模型标识（provider#modelName）
     */
    public String selectDefaultModelForUser(String userId,
                                            ModelConfig.ModelType modelType,
                                            String configuredGlobalDefault,
                                            List<ModelConfig.ModelInfo> globalModels) {
        if (!properties.isEnabled() || modelType != ModelConfig.ModelType.TEXT) {
            return configuredGlobalDefault;
        }
        UserRoleEnum role = resolveUserRole(userId);
        boolean isPrivileged = (role == UserRoleEnum.VIP || role == UserRoleEnum.ADMIN);

        if (isPrivileged) {
            if (hasText(properties.getVipTextModel())) {
                return properties.getVipTextModel().trim();
            }
            return findPreferredVipModel(globalModels, configuredGlobalDefault);
        }

        if (hasText(properties.getFreeTextModel())) {
            return properties.getFreeTextModel().trim();
        }
        return findPreferredFreeModel(globalModels, configuredGlobalDefault);
    }

    /**
     * 包装主模型与候选备用模型链，实现连续失败熔断与自动故障转移
     */
    public ChatModel wrapWithFailover(String userId,
                                      String primarySelection,
                                      ModelConfig.ModelType modelType,
                                      ModelProviders modelProviders) {
        List<String> chain = buildCandidateChain(primarySelection, modelType, modelProviders);
        if (!properties.isEnabled() || chain.size() <= 1) {
            ChatModel single = (ChatModel) modelProviders.instantiateResolvedModel(userId, primarySelection);
            return new MonitoredFailoverChatModel(userId, List.of(primarySelection), modelProviders, single);
        }
        return new MonitoredFailoverChatModel(userId, chain, modelProviders, null);
    }

    public boolean isCircuitOpen(String modelSelection) {
        if (modelSelection == null) {
            return false;
        }
        CircuitState state = circuitStates.get(providerKey(modelSelection));
        if (state == null) {
            return false;
        }
        long openUntil = state.openUntilMillis.get();
        if (openUntil <= 0L) {
            return false;
        }
        if (clock.millis() >= openUntil) {
            // 冷却期结束，进入半开探测
            return false;
        }
        return true;
    }

    public void recordSuccess(String modelSelection) {
        if (modelSelection == null) {
            return;
        }
        CircuitState state = circuitStates.get(providerKey(modelSelection));
        if (state != null) {
            state.consecutiveFailures.set(0);
            state.openUntilMillis.set(0L);
        }
    }

    public void recordFailure(String modelSelection, Throwable error) {
        if (modelSelection == null || isBusinessException(error)) {
            return;
        }
        String key = providerKey(modelSelection);
        CircuitState state = circuitStates.computeIfAbsent(key, k -> new CircuitState());
        int failures = state.consecutiveFailures.incrementAndGet();
        int threshold = Math.max(1, properties.getFailureThreshold());
        if (failures >= threshold) {
            long until = clock.millis() + Math.max(1000L, properties.getOpenDuration().toMillis());
            state.openUntilMillis.set(until);
            log.warn("[TieredModelRouter] Circuit OPEN for '{}' after {} consecutive failures (cooldown={}ms)",
                    key, failures, properties.getOpenDuration().toMillis());
        }
    }

    public int getConsecutiveFailures(String modelSelection) {
        CircuitState state = circuitStates.get(providerKey(modelSelection));
        return state != null ? state.consecutiveFailures.get() : 0;
    }

    private List<String> buildCandidateChain(String primarySelection,
                                            ModelConfig.ModelType modelType,
                                            ModelProviders modelProviders) {
        Set<String> candidates = new LinkedHashSet<>();
        if (hasText(primarySelection)) {
            candidates.add(primarySelection.trim());
        }
        if (properties.getFallbackModels() != null) {
            for (String fb : properties.getFallbackModels()) {
                if (hasText(fb)) {
                    candidates.add(fb.trim());
                }
            }
        }
        for (ModelConfig.ModelInfo info : modelProviders.listGlobalModelInfos()) {
            if (info == null || info.getProvider() == null || info.getModelName() == null) {
                continue;
            }
            boolean compatible = (modelType == ModelConfig.ModelType.TEXT &&
                    (info.getType() == ModelConfig.ModelType.TEXT || info.getType() == ModelConfig.ModelType.VISION))
                    || (modelType == ModelConfig.ModelType.VISION &&
                    (info.getType() == ModelConfig.ModelType.VISION || Boolean.TRUE.equals(info.getMultimodal())));
            if (compatible) {
                candidates.add(info.getProvider() + "#" + info.getModelName());
            }
        }
        return new ArrayList<>(candidates);
    }

    private String findPreferredFreeModel(List<ModelConfig.ModelInfo> models, String fallback) {
        if (models == null || models.isEmpty()) {
            return fallback;
        }
        return models.stream()
                .filter(m -> m.getType() == ModelConfig.ModelType.TEXT)
                .filter(m -> "FREE".equalsIgnoreCase(m.getBillingType()))
                .findFirst()
                .map(m -> m.getProvider() + "#" + m.getModelName())
                .or(() -> models.stream()
                        .filter(m -> m.getType() == ModelConfig.ModelType.TEXT && m.getInputPricePerMillionTokens() != null)
                        .min(Comparator.comparing(ModelConfig.ModelInfo::getInputPricePerMillionTokens))
                        .map(m -> m.getProvider() + "#" + m.getModelName()))
                .orElse(fallback);
    }

    private String findPreferredVipModel(List<ModelConfig.ModelInfo> models, String fallback) {
        if (models == null || models.isEmpty()) {
            return fallback;
        }
        return models.stream()
                .filter(m -> m.getType() == ModelConfig.ModelType.TEXT)
                .filter(m -> "PAID".equalsIgnoreCase(m.getBillingType()))
                .max(Comparator.comparing(m -> m.getInputPricePerMillionTokens() != null
                        ? m.getInputPricePerMillionTokens() : BigDecimal.ZERO))
                .map(m -> m.getProvider() + "#" + m.getModelName())
                .orElse(fallback);
    }

    private UserRoleEnum resolveUserRole(String userId) {
        ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
        if (reqInfo != null && reqInfo.getUser() != null && reqInfo.getUser().role() != null) {
            return reqInfo.getUser().role();
        }
        if (userId == null || !NumberUtil.isNumber(userId)) {
            return UserRoleEnum.NORMAL;
        }
        IUserService svc = this.userService != null ? this.userService : SpringUtil.getBeanOrNull(IUserService.class);
        if (svc == null) {
            return UserRoleEnum.NORMAL;
        }
        UserRoleEnum role = svc.getRole(userId);
        return role != null ? role : UserRoleEnum.NORMAL;
    }

    private static String providerKey(String modelSelection) {
        return modelSelection.trim();
    }

    private static boolean isBusinessException(Throwable t) {
        Throwable cursor = t;
        int depth = 0;
        while (cursor != null && depth++ < 8) {
            if (cursor instanceof BizException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static final class CircuitState {
        final AtomicInteger consecutiveFailures = new AtomicInteger(0);
        final AtomicLong openUntilMillis = new AtomicLong(0L);
    }

    // AI-GENERATED AIDEV-NOTE: 代理 ChatModel 同步与流式调用，主供应商熔断或抛错时自动切换备用模型
    private final class MonitoredFailoverChatModel implements ChatModel {
        private final String userId;
        private final List<String> candidates;
        private final ModelProviders modelProviders;
        private final ChatModel prebuiltSingle;

        MonitoredFailoverChatModel(String userId, List<String> candidates,
                                   ModelProviders modelProviders, ChatModel prebuiltSingle) {
            this.userId = userId;
            this.candidates = candidates;
            this.modelProviders = modelProviders;
            this.prebuiltSingle = prebuiltSingle;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            List<String> ordered = orderHealthyFirst(candidates);
            RuntimeException lastError = null;
            for (int i = 0; i < ordered.size(); i++) {
                String selection = ordered.get(i);
                try {
                    ChatModel target = resolveTarget(selection);
                    ChatResponse response = target.call(prompt);
                    recordSuccess(selection);
                    return response;
                } catch (RuntimeException ex) {
                    if (isBusinessException(ex)) {
                        throw ex;
                    }
                    recordFailure(selection, ex);
                    lastError = ex;
                    if (i + 1 < ordered.size()) {
                        log.warn("[TieredModelRouter] Primary model '{}' failed ({}), failing over to '{}'",
                                selection, ex.getMessage(), ordered.get(i + 1));
                    }
                }
            }
            throw lastError != null ? lastError : new IllegalStateException("No available ChatModel in failover chain");
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            List<String> ordered = orderHealthyFirst(candidates);
            return streamFromIndex(prompt, ordered, 0);
        }

        private Flux<ChatResponse> streamFromIndex(Prompt prompt, List<String> ordered, int index) {
            String selection = ordered.get(index);
            return Flux.defer(() -> {
                ChatModel target = resolveTarget(selection);
                return target.stream(prompt)
                        .doOnComplete(() -> recordSuccess(selection));
            }).onErrorResume(err -> {
                if (isBusinessException(err) || index + 1 >= ordered.size()) {
                    recordFailure(selection, err);
                    return Flux.error(err);
                }
                recordFailure(selection, err);
                log.warn("[TieredModelRouter] Stream model '{}' failed ({}), failing over to '{}'",
                        selection, err.getMessage(), ordered.get(index + 1));
                return streamFromIndex(prompt, ordered, index + 1);
            });
        }

        @Override
        public ChatOptions getDefaultOptions() {
            String first = orderHealthyFirst(candidates).get(0);
            return resolveTarget(first).getDefaultOptions();
        }

        private ChatModel resolveTarget(String selection) {
            if (prebuiltSingle != null && candidates.size() == 1 && candidates.get(0).equals(selection)) {
                modelProviders.refreshCurrentModelInfo(userId, selection);
                return prebuiltSingle;
            }
            return (ChatModel) modelProviders.instantiateResolvedModel(userId, selection);
        }

        private List<String> orderHealthyFirst(List<String> raw) {
            if (raw.size() <= 1) {
                return raw;
            }
            List<String> healthy = new ArrayList<>(raw.size());
            List<String> tripped = new ArrayList<>();
            for (String item : raw) {
                if (isCircuitOpen(item)) {
                    tripped.add(item);
                } else {
                    healthy.add(item);
                }
            }
            healthy.addAll(tripped);
            return healthy;
        }
    }
}
