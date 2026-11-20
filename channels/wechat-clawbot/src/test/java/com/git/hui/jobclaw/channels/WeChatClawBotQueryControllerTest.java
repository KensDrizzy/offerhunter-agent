package com.git.hui.jobclaw.channels;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.channel.ChannelConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class WeChatClawBotQueryControllerTest {
    @AfterEach
    void clearRequest() {
        ReqInfoContext.clear();
    }

    @Test
    void disabledChannelStillExposesQueriesWithoutChannelOrSdkDependencies() {
        new ApplicationContextRunner()
                .withPropertyValues("agent.channels.wechat.clawbot.enabled=false")
                .withUserConfiguration(WeChatClawBotBinder.class, WeChatClawBotQueryController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(WeChatClawBotBinder.class);
                    var controller = context.getBean(WeChatClawBotQueryController.class);
                    assertThat(controller.bindings().enabled()).isFalse();
                    assertThat(controller.bindings().accounts()).isEmpty();
                    assertThat(controller.list()).isEmpty();
                });
    }

    @Test
    void enabledChannelOnlyReturnsCurrentUsersAccountWithoutSecret() throws Exception {
        var mine = WxClawBotAccount.builder().userId("wx-mine").appId("app-mine")
                .appSecret("test-secret").mode(ChannelConfig.ConnectionMode.LOOP)
                .state(ChannelConfig.ChannelState.NORMAL).build();
        var other = WxClawBotAccount.builder().userId("wx-other").appSecret("other-secret")
                .state(ChannelConfig.ChannelState.NORMAL).build();
        var properties = new WxChatClawBotProperties();
        properties.setAccounts(Map.of("1", mine, "2", other));
        // AIDEV-NOTE: AI-GENERATED 调用真实账号筛选逻辑，避免启动外部 SDK。
        var binder = mock(WeChatClawBotBinder.class, CALLS_REAL_METHODS);
        setField(binder, "wxChatClawBotProperties", properties);
        var request = new ReqInfoContext.ReqInfo();
        request.setUserId(1L);
        ReqInfoContext.addReqInfo(request);
        new ApplicationContextRunner()
                .withBean(WeChatClawBotBinder.class, () -> binder)
                .withUserConfiguration(WeChatClawBotQueryController.class)
                .run(context -> {
                    var controller = context.getBean(WeChatClawBotQueryController.class);
                    assertThat(controller.bindings().enabled()).isTrue();
                    assertThat(controller.list()).extracting(WeChatClawBotQueryController.AccountInfo::userId)
                            .containsExactly("wx-mine");
                    assertThat(new ObjectMapper().writeValueAsString(controller.bindings()))
                            .doesNotContain("appSecret", "test-secret", "wx-other");
                    assertThat(mine.getAppSecret()).isEqualTo("test-secret");
                    request.setUserId(3L);
                    assertThat(controller.bindings().enabled()).isTrue();
                    assertThat(controller.list()).isEmpty();
                });
    }
}
