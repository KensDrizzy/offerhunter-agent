package com.git.hui.jobclaw.gather.service.ai;

import com.git.hui.jobclaw.constants.gather.GatherModelEnum;
import com.git.hui.jobclaw.constants.gather.GatherModelTypeEnum;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import com.git.hui.jobclaw.core.utils.json.StringBaseEnum;
import com.git.hui.jobclaw.gather.model.ModelSelectReq;
import com.git.hui.jobclaw.gather.service.ai.impl.AbsOcChatModelApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * 职位采集模型桥接上下文（优先委托 V2 ModelProviders，兼容旧枚举名称）
 *
 * @author YiHui
 * @date 2025/7/18
 */
@Slf4j
@Component
public class OcAiModelContext {

    private final List<OcChatModelApi> list;

    private final ModelProviders modelProviders;

    public OcAiModelContext(List<OcChatModelApi> list, ModelProviders modelProviders) {
        this.list = list == null ? List.of() : list;
        this.modelProviders = modelProviders;
    }

    public ChatClient chatClient(ModelSelectReq req) {
        req = withDefaultModel(req);
        Optional<String> bridgedSelection = resolveV2Selection(req);
        if (bridgedSelection.isPresent()) {
            String selection = bridgedSelection.get();
            ModelConfig.ModelInfo modelInfo = modelProviders.getGlobalModelInfo(selection);
            ChatModel chatModel = (ChatModel) modelProviders.getGlobalModel(selection, toModelType(req.type()));
            log.info("采集桥接命中 V2 ModelProviders：{}#{}", modelInfo.getProvider(), modelInfo.getModelName());
            return ChatClient.builder(chatModel)
                    .defaultSystem(OcChatModelApi.GATHER_SYSTEM_PROMPT)
                    .defaultOptions(ChatOptions.builder().model(modelInfo.getModelName()).build())
                    .build();
        }
        for (OcChatModelApi api : list) {
            ChatClient client = api.chatClient(req);
            if (client != null) {
                log.info("当前选中的兼容模型为：{}", api.modelEnum());
                return client;
            }
        }
        throw new BizException(StatusEnum.MODEL_MISMATCH_SUPPORT);
    }

    /** AI-GENERATED AIDEV-NOTE: 原始材料已准备好，批量提取不继承交互会话的 MCP 工具。 */
    public Function<Prompt, ChatResponse> extractionCaller(ModelSelectReq req) {
        Pair<ChatModel, String> resolved = model(req);
        ChatClient client = ChatClient.builder(resolved.getFirst()).build();
        return prompt -> {
            Integer maxTokens = prompt.getOptions() == null ? null : prompt.getOptions().getMaxTokens();
            ChatOptions options = ChatOptions.builder().model(resolved.getSecond()).maxTokens(maxTokens).build();
            // AI-GENERATED AIDEV-NOTE: 每批显式合并选项，避免 Prompt 覆盖关闭思考配置。
            if (resolved.getSecond().equals("deepseek-flash") || resolved.getSecond().equals("deepseek-v4-pro")) {
                options = OpenAiChatOptions.builder().model(resolved.getSecond()).maxTokens(maxTokens)
                        .reasoningEffort(deepseekExtractionReasoningEffort).build();
            }
            return client.prompt(new Prompt(prompt.getInstructions(), options)).call().chatResponse();
        };
    }

    @Value("${jobclaw.gather.deepseek-reasoning-effort:none}")
    private String deepseekExtractionReasoningEffort = "none";

    public Pair<ChatModel, String> model(ModelSelectReq req) {
        req = withDefaultModel(req);
        Optional<String> bridgedSelection = resolveV2Selection(req);
        if (bridgedSelection.isPresent()) {
            String selection = bridgedSelection.get();
            ModelConfig.ModelInfo modelInfo = modelProviders.getGlobalModelInfo(selection);
            ChatModel chatModel = (ChatModel) modelProviders.getGlobalModel(selection, toModelType(req.type()));
            log.info("采集桥接命中 V2 ModelProviders：{}#{}", modelInfo.getProvider(), modelInfo.getModelName());
            return Pair.of(chatModel, modelInfo.getModelName());
        }
        for (OcChatModelApi api : list) {
            Pair<ChatModel, String> model = api.model(req);
            if (model != null) {
                log.info("当前选中的兼容模型为：{}", api.modelEnum());
                return model;
            }
        }
        throw new BizException(StatusEnum.MODEL_MISMATCH_SUPPORT);
    }

    @Value("${jobclaw.mainModel:DeepSeek}")
    private String mainModel;

    public ChatClient getMainChatClient() {
        try {
            if (modelProviders != null) {
                String defaultSelection = modelProviders.getDefaultModelSelection(ModelConfig.ModelType.TEXT);
                if (StringUtils.hasText(defaultSelection)) {
                    return chatClient(ModelSelectReq.of(defaultSelection, GatherModelTypeEnum.CHAT_MODEL));
                }
            }
        } catch (Exception e) {
            log.debug("默认 V2 模型解析未命中，尝试旧配置兜底: {}", e.getMessage());
        }
        try {
            return chatClient(ModelSelectReq.of(StringBaseEnum.getEnumByCode(GatherModelEnum.class, mainModel), GatherModelTypeEnum.CHAT_MODEL));
        } catch (Exception e) {
            if (!list.isEmpty() && list.get(0) instanceof AbsOcChatModelApi absApi) {
                return absApi.chatClient();
            }
            throw new BizException(StatusEnum.MODEL_MISMATCH_SUPPORT);
        }
    }

    private Optional<String> resolveV2Selection(ModelSelectReq req) {
        if (modelProviders == null || req == null) {
            return Optional.empty();
        }
        if (req.providerModel()) {
            return Optional.of(req.model());
        }
        if (!StringUtils.hasText(req.model())) {
            return Optional.empty();
        }
        String normalized = req.model().trim().toLowerCase(Locale.ROOT);
        ModelConfig.ModelType targetType = toModelType(req.type());
        try {
            List<ModelConfig.ModelInfo> globalModels = modelProviders.listGlobalModelInfos();
            if (globalModels != null) {
                for (ModelConfig.ModelInfo info : globalModels) {
                    String provider = info.getProvider() == null ? "" : info.getProvider().toLowerCase(Locale.ROOT);
                    boolean providerMatch = provider.equals(normalized)
                            || (normalized.contains("ali") && (provider.contains("ali") || provider.contains("bailian")))
                            || (normalized.contains("deepseek") && provider.contains("deepseek"));
                    boolean typeMatch = targetType == ModelConfig.ModelType.VISION
                            ? (info.getType() == ModelConfig.ModelType.VISION || Boolean.TRUE.equals(info.getMultimodal()))
                            : (info.getType() == ModelConfig.ModelType.TEXT || info.getType() == ModelConfig.ModelType.VISION);
                    if (providerMatch && typeMatch) {
                        return Optional.of(info.getProvider() + "#" + info.getModelName());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("从 ModelProviders 匹配遗留模型名 {} 失败: {}", req.model(), e.getMessage());
        }
        return Optional.empty();
    }

    private ModelConfig.ModelType toModelType(GatherModelTypeEnum type) {
        return type == GatherModelTypeEnum.IMAGE_MODEL ? ModelConfig.ModelType.VISION : ModelConfig.ModelType.TEXT;
    }

    private ModelSelectReq withDefaultModel(ModelSelectReq req) {
        if (StringUtils.hasText(req.model())) {
            return req;
        }
        ModelConfig.ModelType modelType = toModelType(req.type());
        if (modelProviders != null) {
            try {
                return ModelSelectReq.of(modelProviders.getDefaultModelSelection(modelType), req.type());
            } catch (Exception e) {
                log.debug("ModelProviders 未配置默认 {} 模型，退回 mainModel", modelType);
            }
        }
        return ModelSelectReq.of(mainModel, req.type());
    }
}
