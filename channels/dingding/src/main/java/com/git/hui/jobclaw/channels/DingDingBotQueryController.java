package com.git.hui.jobclaw.channels;

import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// AIDEV-NOTE: AI-GENERATED 禁用渠道仍可查询状态，不初始化外部 SDK。
@RestController
@Permission(role = UserRoleEnum.NORMAL)
@RequestMapping("/api/dingding")
public class DingDingBotQueryController {
    private final ObjectProvider<DingDingBotBinder> binderProvider;

    public DingDingBotQueryController(ObjectProvider<DingDingBotBinder> binderProvider) {
        this.binderProvider = binderProvider;
    }

    @GetMapping("/bindings")
    public BindingInfo bindings() {
        var binder = binderProvider.getIfAvailable();
        return binder == null ? new BindingInfo(false, List.of()) : new BindingInfo(true, binder.list());
    }

    @GetMapping("/list")
    public List<DingDingBotProperties.DingDingBotAccount> list() {
        return bindings().accounts();
    }

    public record BindingInfo(boolean enabled, List<DingDingBotProperties.DingDingBotAccount> accounts) { }
}
