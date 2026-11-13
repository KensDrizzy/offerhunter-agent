package com.git.hui.jobclaw.web.hook.interceptor;

import com.git.hui.jobclaw.core.apis.ResVo;
import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserBo;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.apis.permission.Permission;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import com.git.hui.jobclaw.core.utils.json.JsonUtil;
import com.git.hui.jobclaw.oc.mcp.token.McpApiTokenService;
import com.git.hui.jobclaw.user.service.UserService;
import com.git.hui.jobclaw.web.hook.filter.BodyReaderHttpServletRequestWrapper;
import io.micrometer.common.util.StringUtils;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.Optional;

/**
 * 权限与 MCP 安全令牌管控拦截器
 *
 * @author yihui
 * @date 2025/7/15
 */
@Slf4j
@Component
public class PermissionCheckInterceptor implements HandlerInterceptor {
    @Value("${spring.ai.mcp.server.sse-endpoint:/sse}")
    private String sseUrl = "/sse";
    @Value("${spring.ai.mcp.server.sse-message-endpoint:/mcp/messages}")
    private String msgUrl = "/mcp/messages";
    @Value("${spring.ai.mcp.server.streamable-http.mcp-endpoint:/api/mcp}")
    private String mcpUrl = "/api/mcp";
    @Value("${jobclaw.mcp.allow-legacy-wxid:false}")
    private boolean allowLegacyWxId = false;

    private final McpApiTokenService mcpApiTokenService;
    private final UserService userService;

    @Autowired
    public PermissionCheckInterceptor(@Autowired(required = false) McpApiTokenService mcpApiTokenService,
                                      @Autowired(required = false) UserService userService) {
        this.mcpApiTokenService = mcpApiTokenService;
        this.userService = userService;
    }

    public PermissionCheckInterceptor() {
        this(null, null);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return true;
        }

        if (handler instanceof HandlerMethod handlerMethod) {
            Permission permission = handlerMethod.getMethod().getAnnotation(Permission.class);
            if (permission == null) {
                permission = handlerMethod.getBeanType().getAnnotation(Permission.class);
            }

            if (permission == null || permission.role() == UserRoleEnum.ALL) {
                return true;
            }

            if (ReqInfoContext.getReqInfo() == null || ReqInfoContext.getReqInfo().getUserId() == null) {
                writeJson(response, ResVo.fail(StatusEnum.FORBID_NOTLOGIN));
                return false;
            }

            UserRoleEnum currentRole = ReqInfoContext.getReqInfo().getUser() == null
                    ? null
                    : ReqInfoContext.getReqInfo().getUser().role();

            if (permission.role() == UserRoleEnum.ADMIN && UserRoleEnum.ADMIN != currentRole) {
                response.setStatus(HttpStatus.FORBIDDEN.value());
                writeJson(response, ResVo.fail(StatusEnum.FORBID_ERROR_MIXED.getCode(), "无权限:请使用管理员账号登录"));
                return false;
            }

            if (permission.role() == UserRoleEnum.VIP
                    && UserRoleEnum.VIP != currentRole
                    && UserRoleEnum.ADMIN != currentRole) {
                writeJson(response, ResVo.fail(StatusEnum.FORBID_VIP_INFO));
                return false;
            }
        } else {
            try {
                if (!checkMcpPermission(request)) {
                    log.info("MCPServer 接口权限校验失败!");
                    response.setStatus(HttpStatus.UNAUTHORIZED.value());
                    writeJson(response, ResVo.fail(StatusEnum.FORBID_NOTLOGIN));
                    return false;
                }
            } catch (BizException bizEx) {
                if (bizEx.getCode() == StatusEnum.RATE_LIMITED.getCode()) {
                    response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                    writeJson(response, ResVo.fail(bizEx.getCode(), bizEx.getMsg()));
                    return false;
                }
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                writeJson(response, ResVo.fail(bizEx.getCode(), bizEx.getMsg()));
                return false;
            }
        }
        return true;
    }

    private void writeJson(HttpServletResponse response, ResVo<?> body) throws IOException {
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().println(JsonUtil.toStr(body));
        response.getWriter().flush();
    }

    public boolean checkMcpPermission(HttpServletRequest request) {
        if (!mcpUrl(request)) {
            return true;
        }

        if (request instanceof BodyReaderHttpServletRequestWrapper wrapper) {
            log.info("进入MCP权限校验: {} - {} - {}", request.getRequestURI(), request.getParameter("sessionId"), wrapper.getBodyString());
        } else {
            log.info("进入MCP权限校验: {} - {} - {}", request.getRequestURI(), request.getParameter("sessionId"), request.getQueryString());
        }

        String auth = request.getHeader("Authorization");
        if (StringUtils.isBlank(auth) || !auth.startsWith("Bearer ")) {
            return false;
        }
        String token = auth.substring(7).trim();
        if (StringUtils.isBlank(token)) {
            return false;
        }

        if (token.startsWith(McpApiTokenService.TOKEN_PREFIX) && mcpApiTokenService != null) {
            Optional<McpApiTokenService.VerifiedMcpPrincipal> verified = mcpApiTokenService.verifyAndConsume(token);
            if (verified.isEmpty() || verified.get().user() == null) {
                return false;
            }
            UserBo user = verified.get().user();
            ReqInfoContext.ReqInfo reqInfo = ReqInfoContext.getReqInfo();
            if (reqInfo == null) {
                reqInfo = new ReqInfoContext.ReqInfo();
                ReqInfoContext.addReqInfo(reqInfo);
            }
            reqInfo.setUserId(user.userId());
            reqInfo.setUser(user);
            reqInfo.addContextVar("mcpScopes", verified.get().tokenEntity().getScopes());
            return true;
        }

        if (allowLegacyWxId && userService != null) {
            UserBo user = userService.getUserByWxId(token);
            if (user != null) {
                if (ReqInfoContext.getReqInfo() != null) {
                    ReqInfoContext.getReqInfo().setUserId(user.userId());
                    ReqInfoContext.getReqInfo().setUser(user);
                }
                return true;
            }
        }
        return false;
    }

    private boolean mcpUrl(HttpServletRequest request) {
        String reqUrl = request.getRequestURI();
        return reqUrl.equals(sseUrl) || reqUrl.equals(msgUrl) || reqUrl.equals(mcpUrl);
    }
}
