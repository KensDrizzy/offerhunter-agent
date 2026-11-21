# core/AGENTS.md

本文件补充 `core/` 多 Agent Harness 的编码边界与运行时不变量，与根目录 [AGENTS.md](../AGENTS.md) 配合使用。

## 依赖边界

- `core/` 是全仓库共享基础层，`channels/`、`providers/`、`plugins/`、`agents/`、`app/` 均依赖 `core/`。
- `core/` 不得反向依赖任何业务域或 Spring Boot Web 控制器；需要由 `app/` 实现的能力通过 `core/src/main/java/com/git/hui/jobclaw/core/apis/` 暴露接口契约（如 `IUserService`、`IJobApplicationService`）。

## 消息路由主流程（以 MsgRouter.java 为准）

分析 IM 到 Agent 的路由与权限问题时，沿实际执行顺序读代码：

```text
IM Message
  -> AbsChannel.processMessage() -> adaptToReceive() -> ChannelReceiveMessage
  -> ChannelEventPublisher.publishMessageReceived() -> MessageReceivedEvent
  -> MsgRouter.onMessageReceived() -> handleMessageReceived():
      1. 挂载 ReqInfoContext（用户角色）、GuardrailContext、GenAiTracingSupport 路由 Span
      2. SystemCommandDispatcher.isSystemCommand() / executeCommand()（系统命令优先，无需画像）
      3. !msg.isGroupTalk() && IIdentityAgent.triggerToCollectIdentity()（普通私聊自动采集画像）
      4. /<AgentId> 显式斜杠切换（统一进入 routeToAgent 校验权限）
      5. SessionAgentBinder.needsIntentRecognition()
      6. IntentClassifier.classify() -> AgentRouter.route() -> 权限通过后 SessionAgentBinder.bind()
      7. routeToAgent(): 强校验 agent.permission().enabled(userRole) -> BizAgent.process() / stream()
  -> ChannelEventPublisher.publishMessageResponse() -> MessageResponseEvent
  -> Channel.responseToUser()
```

IM 系统命令（见 `core/cli/` 及各业务 Agent 命令处理器）：`/help`、`/agents`、`/current`、`/agent <id>`、`/match <ocId>`、`/interview <ocId>`、`/plan`、`/model`、`/reset`。

## 核心抽象位置

基础包前缀均为 `core/src/main/java/com/git/hui/jobclaw/core/`：

| 抽象 | 相对路径 | 职责 |
|---|---|---|
| `Channel` / `AbsChannel` | `channel/Channel.java`、`channel/AbsChannel.java` | IM 渠道契约与生命周期、去重、事件发布 |
| `ChannelEventPublisher` | `bus/ChannelEventPublisher.java` | Channel 与 Agent 解耦事件总线 |
| `MsgRouter` | `router/MsgRouter.java` | 消息总路由、上下文挂载清理与 RBAC 拦截 |
| `BizAgent` / `AbsBizAgent` | `agent/BizAgent.java`、`agent/impl/AbsBizAgent.java` | 业务 Agent 接口与基类封装 |
| `AgentRegistry` / `AgentRouter` / `IntentClassifier` | `router/intent/*.java` | Agent 自动发现、两级意图识别与路由 |
| `LlmCaller` / `BizAgentLlmCaller` | `agent/llm/LlmCaller.java`、`agent/llm/BizAgentLlmCaller.java` | 同步/流式模型调用统一入口 |
| `ModelProviders` / `TieredModelRouter` | `providers/ModelProviders.java`、`providers/TieredModelRouter.java` | 用户模型解析与免费/VIP 两级故障切换 |
| `SmartWindowChatMemory` / `ContextBudgetAdvisor` | `agent/memory/SmartWindowChatMemory.java`、`agent/memory/ContextBudgetAdvisor.java` | 窗口记忆、摘要压缩与六层上下文预算对齐 |

## Advisor 与 Middleware 固定顺序

不得随意打乱以下优先级，改动 Order 前必须检查对应接线测试（`RuntimeAdvisorWiringTest`、`GuardrailsAdvisorTest`、`QuotaManagerAndGuardTest`）：

- **Spring AI Advisor 链**（Order 从小到大进入，从大到小退出）：
  1. `InputGuardrailAdvisor`（`HIGHEST_PRECEDENCE + 100`）：输入安全校验与限流
  2. `ContextBudgetAdvisor`（`10`）：按稳定度从高到低组装六层上下文，保障 Prefix Cache 命中
  3. `LuceneDynamicToolAdvisor`（`50`）：动态工具检索注入
  4. `OutputGuardrailAdvisor`（`80`）：输出脱敏与安全围栏校验
  5. `ReActAdvisor`（`100`）：Agent Loop 执行
- **ReActMiddleware 链**（挂载在 `ReActAdvisor` 内部）：
  1. `QuotaGuardMiddleware`（`@Order(10)`）：TCC 三阶段额度预占 / 结算 / 释放
  2. `GenAiTracingMiddleware`（`@Order(20)`）：OpenTelemetry GenAI 追踪
  3. `LlmMonitorMiddleware`（`@Order(30)`）：LLM 调用审计与计量记录

## 运行时不变量

- **线程与流式上下文成对清理**：异步入口（`@Async`）中创建的 `ReqInfoContext` 必须在 `finally` 清理；非流式在 `finally` 清理 `GuardrailContext`，流式必须在 `Flux.doFinally(...)` 清理，严禁泄露到线程池复用的下一条请求。
- **异步异常也要有明确用户回复**：路由层捕获 `BizException`（如 `QUOTA_EXHAUSTED`、`RATE_LIMITED`）时输出可读引导文案，非预期异常记录日志并返回降级提示，不静默丢消息。
- **新增业务 Agent 规范**：实现 `BizAgent` 并标注 `@Component`，显式返回 `AgentPermission`（默认不能绕过 VIP/ADMIN 权限校验），记忆沿用 `SmartWindowChatMemory` 与 `agent.context.window.*` 配置。

## 验证命令

```bash
./mvnw test -pl core
./mvnw test -pl core -Dtest=PermissionAndRouterSecurityTest,GuardrailsAdvisorTest,QuotaManagerAndGuardTest,RuntimeAdvisorWiringTest
```
