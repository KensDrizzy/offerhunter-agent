package com.git.hui.jobclaw.web.config;

import com.git.hui.jobclaw.channels.DingDingBotBinder;
import com.git.hui.jobclaw.channels.FeiShuBotBinder;
import com.git.hui.jobclaw.channels.WeChatClawBotBinder;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class DisabledChannelsTest {
    @Test
    void disabledImChannelsDoNotRequireChannelBeansOrSdkCredentials() {
        new ApplicationContextRunner()
                .withPropertyValues("agent.channels.dingding.enabled=false",
                        "agent.channels.feishu.enabled=false", "agent.channels.wechat.clawbot.enabled=false")
                .withUserConfiguration(DingDingBotBinder.class, FeiShuBotBinder.class, WeChatClawBotBinder.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DingDingBotBinder.class)
                            .doesNotHaveBean(FeiShuBotBinder.class).doesNotHaveBean(WeChatClawBotBinder.class);
                });
    }
}
