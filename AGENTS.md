# AGENTS.md

本文件是 JobClaw（求职派）仓库的唯一工程主规范，面向 Claude Code、Codex、Gemini 等编码 Agent 生效。中文优先代码库：注释、提交信息、文档与界面文案以中文为主。

## 项目定位

JobClaw 是一个面向求职场景的 OpenClaw 风格多 Agent 实战项目，核心是可替换、可扩展的多 Agent 运行时。

- 技术栈：Java 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3、LangGraph4J 1.6.0-rc4、JPA/Hibernate、MySQL 8、Liquibase、JobRunr 8.5.1、React 19、Next.js 15、TailwindCSS、shadcn/ui。
- 模块拓扑：`app` -> `{channels, providers, plugins, agents}` -> `core`。
  - `core/`：多 Agent Harness（消息路由、意图识别、Agent Loop、Context Engineering、双层安全围栏、两级模型路由与故障切换、TCC Token 额度守卫、OTel 追踪、共享契约）。
  - `channels/`：`wechat-clawbot`、`dingding`、`feishu`、`jobclaw-websocket`，统一适配入口并按 `msgId` 去重。
  - `providers/`：`openai`（兼容 DeepSeek / 硅基流动 / 通义千问等）、`gemini`、`anthropic` 三类协议子模块。
  - `plugins/`：`playwright`（SSRF 拦截 + 并发池）、`job-library`（Apache Lucene 混合检索）、`plan-notebook`。
  - `agents/`：`identity-collector-agent`、`job-fetch-agent`、`job-recommend-agent`、`job-match-agent`、`mock-interview-agent`。
  - `app/`：Spring Boot 主应用，负责装配并承载 Web 管理后台、职位数据域、LangGraph4J 状态图、微信支付与 TCC 额度账务、MCP Server/Client。
  - `ui-react/`：静态导出的 Next.js 前端；`docs/`：项目文档、教程与设计规范。

## 分层规范（进入对应目录改动前先读取）

- 修改多 Agent 运行时、路由、记忆、配额、围栏 -> 读 [core/AGENTS.md](core/AGENTS.md)
- 修改主应用业务域、Liquibase、Modulith、Web 接口 -> 读 [app/AGENTS.md](app/AGENTS.md)
- 修改前端页面、组件、交互与用户文案 -> 读 [ui-react/AGENTS.md](ui-react/AGENTS.md)
- 编写或审查文章、教程、简历包装、术语校对 -> 读 [docs/AGENTS.md](docs/AGENTS.md)

## 红线（Never Do）

1. **禁止绕过 `LlmCaller` 发起业务模型调用**：不要在业务代码中散落原生 `ChatClient` / `ChatModel` 调用，否则会跳过 TCC 额度预占、双层安全围栏、六层上下文预算与 OTel 追踪。
2. **禁止破坏模块依赖方向**：`core/` 不得依赖 `app/` 或业务模块；通用业务 Agent 放 `agents/`，工具放 `plugins/`，协议放 `providers/`，不要塞进 `app/`。
3. **禁止修改已执行的历史 Liquibase SQL**：全环境关闭 `ddl-auto`，改表只能新增变更集并挂入 `db.changelog-master.xml`。
4. **禁止主动执行 `pnpm run deploy` 或复制静态产物到 `app/src/main/resources/static/`**：等用户确认本地页面效果后再部署。
5. **禁止随意重启用户已在运行的 `pnpm dev`**：除非用户要求或确认服务不可用。
6. **禁止在未确认时回滚或覆盖已有未提交改动**：先判断是否与当前任务相关；用户未要求提交时不执行 `git commit`。
7. **禁止将密钥写入代码或提交 `.env` / `application-private.yml`**：LLM 供应商 API Key 与 Base URL 在后台「LLM 供应商」页面配置，不默认要求写入 `.env`。
8. **禁止凭印象下结论**：启动排障、架构判断、配置核对与文章审查均以真实文件、日志和运行结果为准。

## 架构不变量

- **异步与流式上下文隔离**：异步消息路由与 Reactor 流式执行必须在 `finally` / `doFinally` 中成对清理 `ReqInfoContext` 与 `GuardrailContext`，防止线程复用导致串租户。
- **模型解析与偏好格式**：通过 `ModelProviders.getModel(userId, modelType)` 按用户解析，偏好格式为 `provider#modelName`（默认 `deepseek#deepseek-flash`）。普通工作台用户不应被迫手选模型。
- **可选能力的结构化退化**：外部 IM、支付、AI Key 属于能力开关，不是最小本地启动前置条件；能力关闭时查询接口仍返回明确的结构化状态，不依赖缺失路由或首页 HTML 表达禁用。
- **最小改动与克制抽象**：只改任务范围内的代码，不顺手重构无关模块；Service 默认不抽单实现接口。

## 关键变更落点

| 改动类型 | 必须同步检查或更新的位置 |
|---|---|
| 新增业务 Agent | 放 `agents/` -> 实现 `BizAgent` 并标 `@Component` -> 声明 `AgentPermission` -> 补意图分类与权限单测 |
| 修改 `app/` 跨包依赖 | 检查各模块 `package-info.java` 的 `@ApplicationModule` -> 运行 `ModulithStructureTest` |
| 修改数据库结构或种子数据 | 在 `app/src/main/resources/db/changelog/` 新增 SQL -> 追加到 `db.changelog-master.xml` -> 启动验证建表 |
| 新增或调整 Prompt 模板 | 放在所属模块 `src/main/resources/prompts/`（仓库根目录无统一 prompts 目录） |
| 修改后端返回给用户的文案 | 对照 `ui-react/AGENTS.md` 文案精简规则，前后端一起检查，不在后端拼回已删介绍 |

## 常用命令与运行环境

后端命令均在仓库根目录执行，不要进入 `app/` 目录启动。

```bash
./mvnw -U -DskipTests install            # 首次构建，或报本地 0.0.1-SNAPSHOT 模块找不到时先执行
./mvnw spring-boot:run -pl app           # 本地开发启动（默认 dev profile，MySQL 8 + Liquibase，端口 8087）
./mvnw -Ptest -pl app spring-boot:run    # test profile 联调启动（同样使用 MySQL 8 + Liquibase）
./mvnw clean package -DskipTests         # 全量打包
```

前端命令在 `ui-react/` 目录下执行：`pnpm install`、`pnpm dev`（端口 3000）、`pnpm build`（静态导出到 `.next-build/`）。

- **首次启动**：`cp .env.example .env`，填写本地 MySQL 凭据（`JOBCLAW_DATABASE_NAME`、`DATABASE_USERNAME`、`DATABASE_PASSWORD`）；macOS 如需 MCP 客户端，设置 `MCP_SERVERS_CONFIG=classpath:mcp-servers-mac.json`。本地覆盖配置可用 `application-private.yml`（已加入 `.gitignore`，自动导入）。
- **端口与日志**：主应用 `http://localhost:8087`（健康检查 `/actuator/health`），JobRunr 面板 `8099`，主日志 `logs/oc.log`。
- **排障线索**：连上 MySQL 后若只出现 JobRunr 表而缺业务表，优先查 `DATABASE_LIQUIBASE_ENABLED`、`db.changelog-master.xml` 与 `resources-env/{dev,test,prod}` 资源复制。
- **运行时数据目录**：`workspace/lucene/jobs/`（Lucene 职位索引）、`workspace/users/{userId}/`（用户画像 `soul.md`、`user.md`、`info.md`）、`workspace/conversations/{userId}/`（会话历史 YAML）。

## 代码品味与注释

- Java 21 特性以可读性为先；现有项目通用 Lombok（`@Data`、`@Slf4j`、`@Builder`）与 Hutool（`cn.hutool`），沿用既有风格。
- 业务异常统一抛 `BizException(StatusEnum)`，不写空 `catch` 吞异常，不靠返回 `null` 或空列表掩盖真实失败。
- 注释只说明“为什么这样设计”、关键业务规则或非显而易见的边界条件，不必对常规代码机械贴标。保留已有 `AIDEV-NOTE:` 并在修改相关逻辑时同步更新；确需标记复杂或待决逻辑时，简短使用 `AIDEV-NOTE:`、`AIDEV-TODO:`、`AIDEV-QUESTION:`（50 字以内）。
- 统一代码与注释术语：Java constructor 称“构造方法”（不用“构造器”），模型 provider 称“供应商”（不用“提供商”）；统一使用 `Agent`、`Harness`、`Agent Loop`、`Context Engineering`、`Prefix Cache`、`Checkpoint`、`安全围栏`、`TCC 三阶段（预占 / 结算 / 释放）`、`岗位匹配度诊断`。

## 验证门禁

| 改动范围 | 最小必跑验证 |
|---|---|
| `core/` 或单模块后端逻辑 | `./mvnw test -pl <模块名>` 或定向 `-Dtest=<测试类>` |
| `app/` 跨包依赖或模块调整 | `./mvnw test -pl app -Dtest=ModulithStructureTest` |
| Prompt、意图路由、检索或抽取逻辑 | `./mvnw test -pl app -Dtest=JobClawOfflineEvalSuiteTest` 及对应单测 |
| 启动类、配置或 Liquibase 变更 | 启动应用并校验 `http://localhost:8087/actuator/health` 与目标业务表 |
| `ui-react/` 任意代码或样式改动 | 在 `ui-react/` 执行 `npx tsc --noEmit`，再在 `http://localhost:3000` 检查页面与交互 |
| `docs/` 文档与教程改动 | 检查 `git diff` 与渲染效果，确认命令仍可复制 |
