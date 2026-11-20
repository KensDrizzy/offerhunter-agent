package com.git.hui.jobclaw.core.providers;

import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.service.IUserService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class TieredModelRouterWiringTest {
    // AIDEV-NOTE: AI-GENERATED 用户服务反向依赖路由，验证禁止循环引用时仍可启动。
    @Test
    void resolvesUserServiceLazilyAndStillUsesItsRole() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getDefaultListableBeanFactory().setAllowCircularReferences(false);
            context.register(TieredModelRouter.class, UserConfiguration.class);
            context.refresh();
            var properties = context.getBean(TieredModelProperties.class);
            properties.setVipTextModel("test#vip");
            var router = context.getBean(TieredModelRouter.class);
            assertEquals("test#vip", router.selectDefaultModelForUser(
                    "123", ModelConfig.ModelType.TEXT, "test#free", List.of()));
            verify(context.getBean(IUserService.class)).getRole("123");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserConfiguration {
        @Bean
        IUserService userService(TieredModelRouter router) {
            var service = mock(IUserService.class);
            when(service.getRole("123")).thenReturn(UserRoleEnum.VIP);
            return service;
        }
    }
}
