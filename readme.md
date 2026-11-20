# JobClaw（求职派）

JobClaw 是一个面向求职场景的 OpenClaw 风格多 Agent 实战项目。它不再只是“校招信息采集、解析、展示”应用，而是把 IM Channel、消息路由、意图识别、Agent 注册、模型 Provider、工具 Plugin、用户画像和职位数据业务拆成可替换模块，形成一个可以本地运行、可以二次开发的 Java AI Agent 工程。

## 当前架构

![求职派当前多 Agent 架构](docs/imgs/jobclaw-current-agent-architecture.png)

```text
IM 渠道层
  -> 消息网关适配器
  -> 对话管理 Agent
  -> 业务 Agent
  -> 工具调用 Agent / 模型路由 Agent / 任务调度 Agent
  -> 消息推送
```

核心思路：

- `channels/`：把微信 ClawBot、钉钉、飞书、WebSocket 等入口统一成 `ChannelReceiveMessage`，并在基类做 `msgId` 幂等去重。
- `core/`：多 Agent Harness，提供事件总线、消息路由、两级意图识别、会话 Agent 绑定、Agent Loop、Context Engineering（六层预算对齐与 Prefix Cache）、双层安全围栏、两级模型路由与故障切换、Token 额度守卫、OpenTelemetry GenAI 可观测与任务调度能力。
- `agents/`：承载 5 个可插拔业务 Agent：身份采集、岗位抓取、岗位推荐、岗位匹配度诊断、VIP 状态化模拟面试（八股问答 / 项目深挖 / 场景设计 / 综合复盘）。
- `providers/`：按 OpenAI 兼容、Gemini、Anthropic 三类兼容协议隔离模型接入，各为独立子模块。
- `plugins/`：提供 Playwright 浏览器（SSRF 拦截 + 并发池）、Apache Lucene 混合职位库检索（CJK 二元分词保留 `C++` / `C#` / `.NET` + HNSW + RRF + 重排）、PlanNotebook 等工具能力。
- `app/`：Spring Boot 主应用，组装所有模块，并保留 Web 管理后台、职位库、草稿、LangGraph4J 状态图与 Checkpoint 持久化、微信支付与 TCC 三阶段（预占 / 结算 / 释放）Token 额度账务、MCP Server 与 Client 主体配置等应用域。

更完整的架构说明见 [求职派是什么](docs/01、开篇词/01-求职派是什么.md) 与 [求职派整体设计方案](docs/03、大厂篇/09-求职派整体设计方案.md)。

## 技术栈

- Java 21
- Spring Boot 4.0.5
- Spring AI 2.0.0-M4
- Spring Modulith
- LangGraph4J
- JPA / Hibernate
- MySQL 8 + Liquibase
- Apache Lucene 9.12.3 + Guava（本地免外部搜索与缓存中间件）
- React 19 / Next.js 15 / TailwindCSS / shadcn/ui

## 模块结构

```text
JobClaw/
├── app/                     # Spring Boot 主应用，组装所有模块，承载管理后台、数据流水线、支付与 MCP 主体
├── core/                    # 多 Agent Harness（抽象、路由、事件、Agent Loop、Context Engineering、安全围栏、配额守卫）
├── channels/                # 微信 ClawBot、钉钉、飞书、WebSocket 消息入口
├── providers/               # OpenAI 兼容 / Gemini / Anthropic 三类兼容协议接入
├── plugins/                 # Playwright、Apache Lucene 混合职位检索、PlanNotebook 工具插件
├── agents/                  # 身份采集、岗位抓取、岗位推荐、岗位匹配度诊断、VIP 模拟面试业务 Agent
├── ui-react/                # Next.js 前端
└── docs/                    # 项目文档与专栏资料
```

## 后端启动

首次启动建议参考 [JobClaw 快速启动指南](docs/getting-started.md)。

JobClaw 在本地开发（默认 `dev`）、测试联调（`test`）与生产环境（`prod`）全环境同构使用 **MySQL 8 + Liquibase**，统一关闭 Hibernate 自动改表（`ddl-auto=none`）。

```bash
cp .env.example .env
# 按本机 MySQL 8 配置修改 .env：
# JOBCLAW_DATABASE_NAME=jobclaw
# DATABASE_HOST=localhost
# DATABASE_PORT=3306
# DATABASE_USERNAME=root
# DATABASE_PASSWORD=your_mysql_password
# 大模型 API Key 在后台「LLM供应商」页面配置

./mvnw spring-boot:run -pl app
```

如果启动时报本地模块找不到，例如：

```text
Could not resolve dependencies for project com.git.hui.jobclaw:app
com.git.hui.jobclaw.channels:jobclaw-websocket:jar:0.0.1-SNAPSHOT was not found
```

这通常不是 MySQL 或 `.env` 配置问题，而是 `-pl app` 只启动 `app` 模块，不会自动把 `channels/`、`core/`、`agents/` 等兄弟模块安装到本地 Maven 仓库。先在项目根目录执行一次：

```bash
./mvnw -U -DskipTests install
```

然后再执行：

```bash
./mvnw spring-boot:run -pl app
```

数据库与环境配置要点：

- 默认 Maven profile：`dev`（加载 `app/src/main/resources-env/dev`；测试与生产可按需指定 `-Ptest` 或 `-Pprod`）
- 数据库地址：`jdbc:mysql://${DATABASE_HOST:localhost}:${DATABASE_PORT:3306}/${jobclaw.database.name}?createDatabaseIfNotExist=true...`（数据库不存在时会自动创建）
- 表结构策略：Hibernate `ddl-auto=none`
- 建表与种子初始化：Liquibase，入口为 `db/changelog/db.changelog-master.xml`

默认访问地址：`http://localhost:8087`

常用命令：

```bash
./mvnw clean package -DskipTests
./mvnw test
./mvnw test -Dtest=ExcelLoadTest
```

## 前端启动

```bash
cd ui-react
pnpm install
pnpm dev
pnpm build
pnpm run deploy
```

`pnpm run deploy` 会把静态产物复制到 `app/src/main/resources/static/`。

## IM 系统命令

- `/help`：查看帮助
- `/plan`：进入计划模式
- `/agents`：查看可用 Agent
- `/current`：查看当前会话绑定的 Agent
- `/agent <agentId>`：切换 Agent
- `/match <ocId>`：针对指定岗位执行岗位匹配度诊断
- `/interview <ocId>`：开启 VIP 四阶段状态化模拟面试（八股问答 / 项目深挖 / 场景设计 / 综合复盘）
- `/model`：查看或切换当前用户的默认模型
- `/reset`：重置会话

## 文档

- [求职派是什么](docs/01、开篇词/01-求职派是什么.md)
- [快速启动指南](docs/getting-started.md)
- [本地部署求职派](docs/02、工程篇/06-本地部署求职派.md)
- [求职派整体设计方案](docs/03、大厂篇/09-求职派整体设计方案.md)
