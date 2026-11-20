package com.git.hui.jobclaw.web.controller.front;

import com.git.hui.jobclaw.configs.service.CommonDictService;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class DevLoginEnvironmentTest {
    @Test
    void productionTestAndUnknownEnvironmentsCannotIssueAdminSessionsEvenWithDevSeedData() {
        var users = mock(UserService.class);
        var dict = mock(CommonDictService.class);
        var controller = new WxController(null, users, null, dict, null);
        for (String environment : new String[]{"prod", "test", "", "unknown"}) {
            ReflectionTestUtils.setField(controller, "runtimeEnvironment", environment);
            assertThrows(BizException.class,
                    () -> controller.devLogin("admin", new MockHttpServletResponse()));
        }
        verifyNoInteractions(users);
    }

    @Test
    void productionDictionaryAlsoBlocksDevelopmentBuild() {
        var users = mock(UserService.class);
        var dict = mock(CommonDictService.class);
        when(dict.prodEnv()).thenReturn(true);
        var controller = new WxController(null, users, null, dict, null);
        ReflectionTestUtils.setField(controller, "runtimeEnvironment", "dev");
        assertThrows(BizException.class,
                () -> controller.devLogin("admin", new MockHttpServletResponse()));
        verifyNoInteractions(users);
    }
}
