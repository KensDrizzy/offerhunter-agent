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

- `channels/`：把微信、钉钉、飞书等入口统一成 `ChannelReceiveMessage`。
- `core/`：提供 Agent/Channel 抽象、事件总线、对话管理、路由、会话绑定、意图识别、模型选择、记忆和任务能力。
- `agents/`：承载可插拔业务 Agent，例如身份采集、岗位抓取、岗位推荐。
- `providers/`：隔离 DeepSeek、OpenAI 兼容、阿里、Anthropic 等模型接入。
- `plugins/`：提供 Playwright、职位库检索等工具能力。
- `app/`：组装所有模块，并保留 Web 管理、职位库、草稿、用户、支付、MCP Server 等应用域。

更完整的当前架构说明见 [求职派 OpenClaw 式多租户运行时架构总览](docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md)。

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
├── app/                     # Spring Boot 主应用，组装所有模块
├── core/                    # Agent Runtime 核心抽象、路由、事件、模型、记忆
├── channels/                # 微信、钉钉、飞书等消息入口
├── providers/               # 大模型 Provider 接入
├── plugins/                 # 工具插件
├── agents/                  # 业务 Agent
├── ui-react/                # Next.js 前端
└── docs/                    # 项目文档与语雀导出资料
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
- `/reset`：重置会话

## 文档

- [快速启动指南](docs/getting-started.md)
- [OpenClaw 式多租户运行时架构总览](docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md)
- [基于 MySQL 8 与 Liquibase 的本地一键启动及多环境联调手册](docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md)
- [V3 商业化升级与教程重构蓝图](docs/JobClaw-V3商业化升级与教程重构蓝图.md)
