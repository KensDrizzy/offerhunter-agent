package com.git.hui.jobclaw.core.tools;

import com.git.hui.jobclaw.core.apis.context.ReqInfoContext;
import com.git.hui.jobclaw.core.apis.context.UserRoleEnum;
import com.git.hui.jobclaw.core.bizexception.BizException;
import com.git.hui.jobclaw.core.bizexception.StatusEnum;
import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.agent.tools.FileSystemTools;
import org.springaicommunity.agent.tools.ShellTools;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 多租户工具访问安全策略与租户工作空间路径沙箱校验器。
 * 默认剥离宿主机命令执行（ShellTools）、无边界文件读写（FileSystemTools）及动态外部进程注入（McpTool）。
 */
@Slf4j
@Component
public class ToolAccessPolicy {

    /**
     * 公网普通及会员会话严禁挂载的高危工具名称集合
     */
    private static final Set<String> RESTRICTED_TOOL_NAMES = Set.of(
            "bash",
            "killshell",
            "taskoutput",
            "executeshell",
            "shell",
            "read",
            "write",
            "edit",
            "glob",
            "grep",
            "addstdiomcpserver",
            "addstreamablehttpmcpserver"
    );

    /**
     * 判断某个工具对象是否允许挂载到会话中（高危宿主机工具对非显式授权会话一律拦截）
     */
    public boolean isToolObjectAllowed(Object toolObject, UserRoleEnum role) {
        if (toolObject == null) {
            return false;
        }
        if (toolObject instanceof ShellTools
                || toolObject instanceof FileSystemTools
                || toolObject instanceof McpTool) {
            log.warn("[ToolAccessPolicy] Blocked high-risk host tool class={} for role={}",
                    toolObject.getClass().getSimpleName(), role);
            return false;
        }
        String className = toolObject.getClass().getName();
        if (className.endsWith(".ShellTools")
                || className.endsWith(".FileSystemTools")
                || className.endsWith(".McpTool")) {
            return false;
        }
        return true;
    }

    /**
     * 按角色过滤候选 ToolCallback 列表，拦截高危命令执行、无路径沙箱文件操作与动态 MCP 注入工具
     */
    public List<ToolCallback> filterCallbacks(List<ToolCallback> callbacks, UserRoleEnum role) {
        if (callbacks == null || callbacks.isEmpty()) {
            return List.of();
        }
        UserRoleEnum effectiveRole = role != null ? role : resolveCurrentRole();
        List<ToolCallback> allowed = new ArrayList<>(callbacks.size());
        for (ToolCallback cb : callbacks) {
            if (cb == null || cb.getToolDefinition() == null) {
                continue;
            }
            String toolName = cb.getToolDefinition().name();
            if (isCallbackAllowed(toolName, effectiveRole)) {
                allowed.add(cb);
            } else {
                log.warn("[ToolAccessPolicy] Filtered restricted ToolCallback '{}' for role={}", toolName, effectiveRole);
            }
        }
        return allowed;
    }

    public boolean isCallbackAllowed(String toolName, UserRoleEnum role) {
        if (toolName == null || toolName.isBlank()) {
            return false;
        }
        String normalized = toolName.trim().toLowerCase(Locale.ROOT);
        if (RESTRICTED_TOOL_NAMES.contains(normalized)) {
            return false;
        }
        return true;
    }

    // AI-GENERATED AIDEV-NOTE: 强制约束租户文件访问落在 workspace/users/{userId} 内，阻断 .. 与软链逃逸
    public Path resolveTenantPath(Path workspaceRoot, String jobClawUserId, String candidatePath) {
        if (workspaceRoot == null) {
            throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "工作空间未初始化");
        }
        if (jobClawUserId == null || jobClawUserId.isBlank()
                || jobClawUserId.contains("..")
                || jobClawUserId.contains("/")
                || jobClawUserId.contains("\\")) {
            throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "非法的租户标识");
        }
        Path tenantRoot = workspaceRoot.toAbsolutePath().normalize()
                .resolve("users")
                .resolve(jobClawUserId.trim())
                .normalize();

        String rel = (candidatePath == null || candidatePath.isBlank()) ? "." : candidatePath.trim();
        Path resolved = tenantRoot.resolve(rel).normalize();
        if (!resolved.startsWith(tenantRoot)) {
            throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "禁止跨租户或越界访问宿主机路径");
        }

        // 若目录或目标文件真实存在，进一步校验真实物理路径防止软链接逃逸
        try {
            if (Files.exists(tenantRoot)) {
                Path realTenantRoot = tenantRoot.toRealPath();
                Path checkTarget = Files.exists(resolved) ? resolved : resolved.getParent();
                while (checkTarget != null && !Files.exists(checkTarget)) {
                    checkTarget = checkTarget.getParent();
                }
                if (checkTarget != null && checkTarget.startsWith(tenantRoot)) {
                    Path realTarget = checkTarget.toRealPath();
                    if (!realTarget.startsWith(realTenantRoot)) {
                        throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "检测到软链接越界访问，已拦截");
                    }
                }
            }
        } catch (BizException e) {
            throw e;
        } catch (IOException e) {
            throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "路径安全校验失败");
        }
        return resolved;
    }

    public UserRoleEnum resolveCurrentRole() {
        ReqInfoContext.ReqInfo info = ReqInfoContext.getReqInfo();
        if (info != null && info.getUser() != null && info.getUser().role() != null) {
            return info.getUser().role();
        }
        return UserRoleEnum.NORMAL;
    }
}
