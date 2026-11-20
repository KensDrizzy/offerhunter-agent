package com.git.hui.jobclaw.agents.identity.user;

import com.git.hui.jobclaw.core.agent.llm.LlmCaller;
import com.git.hui.jobclaw.core.agent.models.UserConversationInfo;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserIdentityExtractorTest {
    private final LlmCaller caller = mock(LlmCaller.class);
    private final UserConversationInfo user = new UserConversationInfo("2", "websocket", "2", false);
    private final UserIdentityExtractor extractor = new UserIdentityExtractor(
            new ClassPathResource("prompts/user-identity-extraction-prompt.md"), caller);

    @Test
    void toolMarkupCannotOverwriteExistingProfile() {
        // AIDEV-NOTE: AI-GENERATED 真实模型曾返回 DSML 工具文本，必须拒绝写入画像。
        String existing = "# User identity Profile\n## Skills\nJava";
        when(caller.call(any(), any(Prompt.class))).thenReturn("<｜｜DSML｜｜ calls>invoke Bash</｜｜DSML｜｜ calls>");
        assertThat(extractor.extract(user, existing, List.of(new UserMessage("我会 Java")))).isEqualTo(existing);
    }

    @Test
    void keepsResumeFactsAfterFirstThreeHundredCharacters() {
        String resume = "项目背景说明。".repeat(60) + "技能：Java、Spring Boot、MySQL；2027届本科。";
        when(caller.call(any(), any(Prompt.class))).thenReturn("```markdown\n# User identity Profile\n## Skills\nJava、Spring Boot、MySQL\n```");
        String result = extractor.extract(user, "", List.of(new UserMessage(resume)));
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(caller).call(any(), prompt.capture());
        assertThat(prompt.getValue().getContents()).contains("技能：Java、Spring Boot、MySQL；2027届本科。");
        assertThat(result).contains("## Skills", "Java").doesNotContain("```");
    }

    @Test
    void emptyExtractionPreservesExistingProfile() {
        when(caller.call(any(), any(Prompt.class))).thenReturn("");
        assertThat(extractor.extract(user, "已有画像", List.of(new UserMessage("补充经历")))).isEqualTo("已有画像");
    }
}
