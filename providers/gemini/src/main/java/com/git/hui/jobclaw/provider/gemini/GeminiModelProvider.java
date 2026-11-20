package com.git.hui.jobclaw.provider.gemini;

import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProvider;
import com.git.hui.jobclaw.core.utils.SpringUtil;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.observation.ChatModelObservationConvention;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.Model;
import org.springframework.ai.model.tool.DefaultToolExecutionEligibilityPredicate;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityPredicate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.StringUtils;

/**
 * Gemini 兼容协议模型提供者，基于 Spring AI Google GenAI 适配层构建。
 *
 * // AI-GENERATED AIDEV-NOTE: 接入 Gemini 原生协议，支持自定义 Base URL 与多模态对话
 */
public class GeminiModelProvider implements ModelProvider {

    private final ObjectProvider<ToolCallingManager> toolCallingManager;
    private final ObjectProvider<ObservationRegistry> observationRegistry;
    private final ObjectProvider<ToolExecutionEligibilityPredicate> geminiToolExecutionEligibilityPredicate;

    public GeminiModelProvider(ObjectProvider<ToolCallingManager> toolCallingManager,
                               ObjectProvider<ObservationRegistry> observationRegistry,
                               ObjectProvider<ToolExecutionEligibilityPredicate> geminiToolExecutionEligibilityPredicate) {
        this.toolCallingManager = toolCallingManager;
        this.observationRegistry = observationRegistry;
        this.geminiToolExecutionEligibilityPredicate = geminiToolExecutionEligibilityPredicate;
    }

    @Override
    public String apiStyle() {
        return "gemini";
    }

    @Override
    public Model<?, ?> model(ModelConfig.ModelInfo info) {
        return switch (info.getType()) {
            case TEXT, VISION -> buildChatModel(info);
            default -> throw new IllegalArgumentException("Unsupported model type: " + info.getType());
        };
    }

    private ChatModel buildChatModel(ModelConfig.ModelInfo info) {
        Client.Builder clientBuilder = Client.builder()
                .vertexAI(false);
        if (StringUtils.hasText(info.getApiKey())) {
            clientBuilder.apiKey(info.getApiKey().trim());
        }
        if (StringUtils.hasText(info.getBaseUrl())) {
            clientBuilder.httpOptions(HttpOptions.builder()
                    .baseUrl(info.getBaseUrl().trim())
                    .build());
        }

        GoogleGenAiChatOptions.Builder optionsBuilder = GoogleGenAiChatOptions.builder()
                .model(info.getModelName());
        if (info.getMaxTokens() != null && info.getMaxTokens() > 0) {
            optionsBuilder.maxOutputTokens(info.getMaxTokens());
        }

        GoogleGenAiChatModel chatModel = GoogleGenAiChatModel.builder()
                .genAiClient(clientBuilder.build())
                .defaultOptions(optionsBuilder.build())
                .toolCallingManager(toolCallingManager.getIfAvailable(() -> ToolCallingManager.builder().build()))
                .observationRegistry(observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP))
                .toolExecutionEligibilityPredicate(geminiToolExecutionEligibilityPredicate
                        .getIfUnique(DefaultToolExecutionEligibilityPredicate::new))
                .build();

        ChatModelObservationConvention convention = SpringUtil.getBeanOrNull(ChatModelObservationConvention.class);
        if (convention != null) {
            chatModel.setObservationConvention(convention);
        }
        return chatModel;
    }
}
