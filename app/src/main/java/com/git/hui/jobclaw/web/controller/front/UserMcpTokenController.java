package com.git.hui.jobclaw.web.controller.front;

import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import com.git.hui.jobclaw.oc.mcp.token.McpApiTokenService;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户个人 MCP 访问令牌签发与吊销接口
 */
@Permission(role = UserRoleEnum.NORMAL)
@RestController
@RequestMapping("/api/user/mcp-tokens")
@CrossOrigin
public class UserMcpTokenController {

    private final McpApiTokenService tokenService;

    public UserMcpTokenController(McpApiTokenService tokenService) {
        this.tokenService = tokenService;
    }

    public record IssueTokenReq(
            String tokenName,
            String scopes,
            Integer rateLimitPerMin,
            Integer expireDays
    ) {
    }

    @GetMapping
    public List<McpApiTokenService.McpTokenSummary> list() {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return tokenService.listUserTokens(userId);
    }

    @PostMapping
    public McpApiTokenService.IssuedMcpToken issue(@RequestBody(required = false) IssueTokenReq req) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return tokenService.issueToken(
                userId,
                req == null ? null : req.tokenName(),
                req == null ? null : req.scopes(),
                req == null ? null : req.rateLimitPerMin(),
                req == null ? null : req.expireDays()
        );
    }

    @DeleteMapping("/{id}")
    public Boolean revoke(@PathVariable Long id) {
        Long userId = ReqInfoContext.getReqInfo().getUserId();
        return tokenService.revokeToken(userId, id);
    }
}
