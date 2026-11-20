package com.git.hui.jobclaw.provider.gemini;

import com.git.hui.jobclaw.core.providers.ModelConfig;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.model.Model;
import org.springframework.ai.model.tool.DefaultToolExecutionEligibilityPredicate;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.beans.factory.ObjectProvider;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GeminiModelProviderTest {

    private static <T> ObjectProvider<T> providerOf(T instance) {
        return new ObjectProvider<>() {
            @Override
            public T getObject() {
                return instance;
            }

            @Override
            public T getObject(Object... args) {
                return instance;
            }

            @Override
            public T getIfAvailable() {
                return instance;
            }

            @Override
            public T getIfUnique() {
                return instance;
            }

            @Override
            public Stream<T> stream() {
                return instance == null ? Stream.empty() : Stream.of(instance);
            }
        };
    }

    @Test
    void buildsChatModelForTextAndVisionWithCustomBaseUrl() {
        GeminiModelProvider provider = new GeminiModelProvider(
                providerOf(ToolCallingManager.builder().build()),
                providerOf(ObservationRegistry.NOOP),
                providerOf(new DefaultToolExecutionEligibilityPredicate())
        );
        assertEquals("gemini", provider.apiStyle());

        ModelConfig.ModelInfo textInfo = ModelConfig.ModelInfo.builder()
                .type(ModelConfig.ModelType.TEXT)
                .apiKey("test-gemini-key")
                .baseUrl("https://generativelanguage.googleapis.com")
                .modelName("gemini-2.5-flash")
                .maxTokens(4096)
                .build();

        Model<?, ?> textModel = provider.model(textInfo);
        assertInstanceOf(GoogleGenAiChatModel.class, textModel);

        ModelConfig.ModelInfo visionInfo = ModelConfig.ModelInfo.builder()
                .type(ModelConfig.ModelType.VISION)
                .apiKey("test-gemini-key")
                .modelName("gemini-2.5-pro")
                .build();

        Model<?, ?> visionModel = provider.model(visionInfo);
        assertInstanceOf(GoogleGenAiChatModel.class, visionModel);
    }

    @Test
    void rejectsUnsupportedModelType() {
        GeminiModelProvider provider = new GeminiModelProvider(
                providerOf(ToolCallingManager.builder().build()),
                providerOf(ObservationRegistry.NOOP),
                providerOf(new DefaultToolExecutionEligibilityPredicate())
        );

        ModelConfig.ModelInfo imageInfo = ModelConfig.ModelInfo.builder()
                .type(ModelConfig.ModelType.IMAGE)
                .apiKey("test-gemini-key")
                .modelName("gemini-2.5-flash")
                .build();

        assertThrows(IllegalArgumentException.class, () -> provider.model(imageInfo));
    }
}
