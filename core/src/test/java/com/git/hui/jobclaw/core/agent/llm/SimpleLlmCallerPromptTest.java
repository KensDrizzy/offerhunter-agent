package com.git.hui.jobclaw.core.agent.llm;

import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import com.git.hui.jobclaw.core.providers.ModelConfig;
import com.git.hui.jobclaw.core.providers.ModelProviders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.FileSystemResource;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SimpleLlmCallerPromptTest {
    @Test
    void extractionOnlyReceivesTaskPromptWithoutUnavailableWorkspaceTools(@TempDir Path workspace) {
        // AIDEV-NOTE: AI-GENERATED 无工具单轮提取不能要求模型读取文件或使用 TaskTool。
        AtomicReference<Prompt> received = new AtomicReference<>();
        ChatModel model = prompt -> {
            received.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("提取完成"))));
        };
        ModelProviders providers = mock(ModelProviders.class);
        when(providers.getModel("2", ModelConfig.ModelType.TEXT)).thenReturn(model);
        SimpleLlmCaller caller = new SimpleLlmCaller(providers);
        caller.setWorkspace(new FileSystemResource(workspace.toFile()));
        Prompt task = new Prompt(List.of(new SystemMessage("只从给定文本提取画像"), new UserMessage("我会 Java")));

        assertThat(caller.call(new UserConversationInfo("2", "websocket", "2", false), task)).isEqualTo("提取完成");
        assertThat(received.get().getContents()).contains("只从给定文本提取画像", "我会 Java")
                .doesNotContain("TaskTool", "Always search", "<workspace>");
    }
}
