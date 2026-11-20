package com.git.hui.jobclaw.web.config;

import com.git.hui.jobclaw.channels.*;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

// AIDEV-NOTE: AI-GENERATED 覆盖禁用、空账号、用户隔离及查询不修改密钥。
class ChannelQueryStateTest {
    @AfterEach
    void clear() { ReqInfoContext.clear(); }

    @Test
    void disabledChannelsHaveQueriesWithoutSdkBeans() {
        new ApplicationContextRunner()
                .withPropertyValues("agent.channels.dingding.enabled=false", "agent.channels.feishu.enabled=false")
                .withUserConfiguration(DingDingBotBinder.class, FeiShuBotBinder.class,
                        DingDingBotQueryController.class, FeiShuBotQueryController.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().doesNotHaveBean(DingDingBotBinder.class).doesNotHaveBean(FeiShuBotBinder.class);
                    var ding = context.getBean(DingDingBotQueryController.class);
                    var fei = context.getBean(FeiShuBotQueryController.class);
                    assertThat(ding.bindings().enabled()).isFalse();
                    assertThat(ding.list()).isEmpty();
                    assertThat(fei.bindings().enabled()).isFalse();
                    assertThat(fei.list()).isEmpty();
                });
    }

    @Test
    void queryMasksCopiesAndOnlyReturnsCurrentUsersAccounts() {
        var request = new ReqInfoContext.ReqInfo();
        request.setUserId(1L);
        ReqInfoContext.addReqInfo(request);
        var dingAccount = DingDingBotProperties.DingDingBotAccount.builder().appId("mine").appSecret("ding-secret-value").build();
        var feiAccount = FeiShuBotProperties.FeiShuBotAccount.builder().appId("mine").appSecret("fei-secret-value").build();
        var dingProps = new DingDingBotProperties();
        dingProps.setAccounts(Map.of("1", List.of(dingAccount), "2", List.of(DingDingBotProperties.DingDingBotAccount.builder().appId("other").build())));
        var feiProps = new FeiShuBotProperties();
        feiProps.setAccounts(Map.of("1", List.of(feiAccount), "2", List.of(FeiShuBotProperties.FeiShuBotAccount.builder().appId("other").build())));
        var ding = mock(DingDingBotBinder.class, CALLS_REAL_METHODS);
        var fei = mock(FeiShuBotBinder.class, CALLS_REAL_METHODS);
        ReflectionTestUtils.setField(ding, "dingDingBotProperties", dingProps);
        ReflectionTestUtils.setField(fei, "feiShuBotProperties", feiProps);
        assertThat(ding.list()).hasSize(1);
        assertThat(fei.list()).hasSize(1);
        assertThat(ding.list().getFirst().getAppSecret()).contains("***");
        assertThat(fei.list().getFirst().getAppSecret()).contains("***");
        assertThat(dingAccount.getAppSecret()).isEqualTo("ding-secret-value");
        assertThat(feiAccount.getAppSecret()).isEqualTo("fei-secret-value");
        request.setUserId(3L);
        assertThat(ding.list()).isEmpty();
        assertThat(fei.list()).isEmpty();
        dingProps.setAccounts(null); feiProps.setAccounts(null);
        assertThat(ding.list()).isEmpty();
        assertThat(fei.list()).isEmpty();
    }
}
