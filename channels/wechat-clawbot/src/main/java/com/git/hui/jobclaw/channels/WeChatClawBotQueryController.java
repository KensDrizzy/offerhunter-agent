package com.git.hui.jobclaw.channels;

import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// AIDEV-NOTE: AI-GENERATED 查询入口不随渠道关闭；禁用时不创建 SDK，也不返回账号密钥。
@RestController
@Permission(role = UserRoleEnum.NORMAL)
@RequestMapping("/api/wechat/clawbot")
public class WeChatClawBotQueryController {
    private final ObjectProvider<WeChatClawBotBinder> binderProvider;

    public WeChatClawBotQueryController(ObjectProvider<WeChatClawBotBinder> binderProvider) {
        this.binderProvider = binderProvider;
    }

    @GetMapping("/bindings")
    public BindingInfo bindings() {
        WeChatClawBotBinder binder = binderProvider.getIfAvailable();
        if (binder == null) {
            return new BindingInfo(false, List.of());
        }
        var accounts = binder.getMyBindInfo().stream()
                .map(account -> new AccountInfo(account.getUserId(), account.getAppId(),
                        account.getMode() == null ? null : account.getMode().name(),
                        account.getState() == null ? null : account.getState().name()))
                .toList();
        return new BindingInfo(true, accounts);
    }

    @GetMapping("/list")
    public List<AccountInfo> list() {
        return bindings().accounts();
    }

    public record BindingInfo(boolean enabled, List<AccountInfo> accounts) { }

    public record AccountInfo(String userId, String appId, String mode, String state) { }
}
