# CLAUDE.md

本文件为 Claude Code（claude.ai/code）在本仓库中工作时提供指导。

## 项目概述

求职派（JobClaw）是一个 OpenClaw 风格的多 Agent 求职实战项目。IM 渠道（微信 ClawBot / 钉钉 / 飞书 / WebSocket）接入共享的 `core/` 多 Agent Harness，消息经过两级意图识别后路由到 5 个可插拔业务 Agent（身份采集、岗位抓取、岗位推荐、岗位匹配度诊断、VIP 状态化模拟面试）。`app/` 模块负责组装所有模块，并承载管理后台、LangGraph4J 岗位数据流水线（含 Checkpoint 持久化与飞书卡片审批）、微信支付与 TCC 三阶段（预占 / 结算 / 释放）Token 额度账务，以及 MCP Server 与 Client 主体配置。

**语言**：中文优先的代码库。注释、提交信息、文档和界面文案以中文为主。

## 常用命令

### 后端

```bash
./mvnw install -DskipTests                   # 首次构建（所有模块）
./mvnw spring-boot:run -pl app               # 启动开发服务器（MySQL 8 + Liquibase，端口 8087）
./mvnw clean package -DskipTests             # 打包所有模块
./mvnw test                                  # 运行所有测试
./mvnw test -pl app -Dtest=ExcelLoadTest     # 运行单个测试类
```

### 前端（在 ui-react/ 目录下执行）

```bash
pnpm install        # 安装依赖
pnpm dev            # 开发服务器，端口 3000
pnpm build          # 静态导出到 out/
pnpm run deploy     # 构建并复制静态资源到 app/src/main/resources/static/
```

### 首次启动

```bash
cp .env.example .env                                              # 创建环境配置
# 编辑 .env：填写本地 MySQL 8 账号密码（DATABASE_USERNAME / DATABASE_PASSWORD），启动时自动建库并执行 Liquibase 初始化；模型 API Key 在管理后台配置
# macOS：设置 MCP_SERVERS_CONFIG=classpath:mcp-servers-mac.json
./mvnw install -DskipTests && ./mvnw spring-boot:run -pl app
```

## 架构

### 模块依赖

```
app ──► core（多 Agent Harness 与共享基础层）
    ──► channels/{wechat-clawbot, dingding, feishu, jobclaw-websocket} ──► core
    ──► providers/{openai, gemini, anthropic}                          ──► core
    ──► plugins/{playwright, job-library, plan-notebook}               ──► core
    ──► agents/{identity-collector-agent, job-fetch-agent,
                job-recommend-agent, job-match-agent,
                mock-interview-agent}                                  ──► core
```

新的业务 Agent 放在 `agents/` 下，不要放到 `app/` 里，除非它完全属于管理后台的岗位数据流水线。

### 消息流转（核心流水线）

```
IM 消息 → Channel.adaptToReceive() → ChannelReceiveMessage
  → ChannelEventPublisher（Spring ApplicationEvent）
  → MsgRouter.onMessageReceived():
      1. IIdentityAgent.triggerToCollectIdentity()   （自动采集用户画像）
      2. SystemCommandDispatcher                      （/help, /agent, /reset）
      3. SessionAgentBinder.needsIntentRecognition()
      4. IntentClassifier.classify()                  （关键词 + LLM 复合分类）
      5. AgentRouter.route()                          （意图 → Agent）
      6. SessionAgentBinder.bind()
      7. BizAgent.process()/stream()
  → ChannelEventPublisher.publishMessageResponse()
  → Channel.responseToUser()
```

### 模型解析

通过 `ModelProviders.getModel(userId, modelType)` 按用户解析模型。偏好格式为 `provider#modelName`（如 `deepseek#deepseek-flash`）。供应商配置在 `application.yml` 的 `agent.ai.providers` 下维护。每个供应商模块实现 `ModelProvider` 接口，通过 `apiStyle` 标识协议风格。

### App 模块业务域

`app/src/main/java/com/git/hui/jobclaw/`：
- `agents/` — LangGraph4J 岗位数据工作流（TaskClassify → TaskGather → DraftWasher → DraftPublish）
- `gather/` — AI 驱动的岗位数据采集（GatherAiAgent、OfferGatherService）
- `oc/` — 岗位信息增删改查、草稿管理、MCP 服务端点
- `user/` — 用户管理、微信扫码登录、会员、支付
- 分层模式：`dao/entity/` → `dao/repository/` → `service/` → `convert/`（BO/Entity 映射）

### 身份系统（三层用户画像）

- **Soul**（`workspace/users/{id}/soul/`）— 性格特征、职业愿景（AI 提取）
- **Identity**（`workspace/users/{id}/user/`）— 技能、教育、工作经历
- **Info**（`workspace/users/{id}/info/`）— 基本人口信息

当用户画像不完整时，由 `MsgRouter` 中的 `IIdentityAgent.triggerToCollectIdentity()` 自动触发采集。

### 运行时数据路径

- `workspace/lucene/jobs/` — 本地持久化 Apache Lucene 职位混合检索索引
- `workspace/users/{userId}/` — 用户画像（soul.md、identity.md、info.md）
- `workspace/conversations/{userId}/` — 聊天会话历史（YAML）
- `logs/oc.log` — 主应用日志

## 技术栈

- Java 21（record、模式匹配、虚拟线程）
- Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith
- LangGraph4J 1.6.0-rc4（`app/agents/` 中的多 Agent 工作流）
- JPA/Hibernate、MySQL 8 + Liquibase（`dev` / `test` / `prod` 全环境同构，关闭 `ddl-auto`）
- JobRunr 后台任务调度（管理面板端口 8099）
- React 19 / Next.js 15（静态导出）/ TailwindCSS / shadcn/ui

## 配置

运行时配置来源于 `.env`（不提交到仓库）或管理后台的全局配置。要点：
- LLM 供应商的 API Key 和 Base URL 在管理后台的「LLM 供应商」页面配置，不通过环境变量覆盖
- `JOBCLAW_DATABASE_NAME` — MySQL 数据库名（默认：`jobclaw`，支持自动建库）
- `AGENT_AI_PREFERENCE_TEXT` / `AGENT_AI_PREFERENCE_VISION` — 可选的默认模型覆盖
- `MCP_SERVERS_CONFIG` — `classpath:mcp-servers.json`（Windows）或 `classpath:mcp-servers-mac.json`（macOS/Linux）

Maven Profile：`dev`（默认）、`test`、`prod` 全环境统一使用 MySQL 8 + Liquibase。环境相关配置在 `app/src/main/resources-env/{dev,test,prod}/` 下。

本地覆盖配置：`application-private.yml`（已加入 .gitignore，自动导入）。

## 当前模型版本（2026 年 7 月）

写文章、文档和注释时引用模型名称，必须使用当前版本，不能用旧版本号。

### 各供应商最新主力模型

- **Anthropic**：Opus 5（Claude 3 / Claude 3.5 已过时）
- **OpenAI**：GPT-5.6（GPT-4o / GPT-4 已过时）
- **Google**：Gemini 2.5 / Gemini 3 系列（通过 `providers/gemini` 的 Google GenAI 协议接入）
- **DeepSeek**：DeepSeek V4.1 Flash（本项目默认模型，文本 + 多模态，配置 id `deepseek-flash`）/ DeepSeek V4 Pro（旗舰文本模型，配置 id `deepseek-v4-pro`）
- **通义千问（阿里）**：最新一代 Qwen 3.7 系列——旗舰 qwen3.7-max、均衡 qwen3.7-plus、轻量 qwen3.7-flash；多模态推荐 qwen3.5-omni-flash。百炼（bailian.console.aliyun.com）是阿里的 MaaS 平台，统一通过 `providers/openai` 的 OpenAI 兼容协议接入。

### 本项目协议与模型配置

- **协议适配子模块（`providers/`）**：按 `openai`（OpenAI 兼容，承载 DeepSeek / 硅基流动 / 通义千问等 OpenAI 兼容网关）、`gemini`（Google GenAI 协议）、`anthropic`（Anthropic 协议）拆分为三个独立子模块；旧版 `providers/ali`（DashScope）和 `zhipu` 均已下线移除。
- **两级模型路由与故障切换**：按免费用户与付费 VIP 区分默认模型池，主模型异常时沿备用链故障切换。
- **文本 + 视觉默认**：`deepseek-flash`（DeepSeek V4.1 Flash，`deepseek#deepseek-flash`，多模态）；旗舰文本：`deepseek-v4-pro`（`deepseek#deepseek-v4-pro`）；其他内置供应商：`silicon`（硅基流动）、`step` 等。

### 统一术语规范（代码注释、文档与教程共用）

- 使用 `Agent`（不用“智能体”）、`Harness`（不用“运行时内核”）、`Agent Loop`（不用“ReAct 循环”）、`Context Engineering`、`Prefix Cache`（不用“Prefix Prompt Caching”）、`Checkpoint`（不用“检查点”）、`安全围栏`（不用“安全护栏”）。
- 模型路由为 **两级模型路由与故障切换**（免费 / VIP）。
- 额度计费为 **TCC 三阶段（预占 / 结算 / 释放）Token 额度账务**（统一用“释放”，不用“冲正”）。
- 岗位评估统一称 **岗位匹配度诊断**（保留用户输入关键词“人岗匹配”兼容）。
- VIP 状态化模拟面试四阶段固定为：**八股问答 -> 项目深挖 -> 场景设计 -> 综合复盘**。
- Lucene 混合检索自定义二元分词器保留 `C++`、`C#`、`.NET` 带符号技术栈词项。

### 文章引用规则

正文中泛指"当前主流模型"时，必须用上面的最新版本号。引用项目配置中的具体模型名时如实写。

## 编码规范

### 后端（Java）

- Agent 注册：实现 `BizAgent` 接口并标注 `@Component`，由 `AgentRegistry` 自动发现
- LLM 调用：使用 `LlmCaller` 或 `BizAgentLlmCaller`，不要直接使用 Spring AI 的原始客户端 API
- 记忆管理：`SmartWindowChatMemory`，上下文窗口通过 `agent.context.window.*` 配置
- 全局使用 Lombok（`@Data`、`@Slf4j`、`@Builder`）
- 可使用 Hutool（`cn.hutool`）工具库
- Service 类不单独抽接口，直接实现
- 术语规范：Java 的 constructor 在中文文档和注释中统一使用"构造方法"，不使用"构造器"
- 术语规范：模型的 provider 统一使用"供应商"，不使用"提供商"

### 前端（TypeScript/React）

- 只用函数组件 + Hooks
- 组件 Props 用 `interface XxxProps`，不使用 `any`
- `useState<T>` 显式指定泛型
- 用联合类型 + `as const` 代替 `enum`
- 样式：TailwindCSS 配合 `cn()`（clsx + tailwind-merge）

### 锚点注释

- AI 生成的代码标注 `AI-GENERATED`
- 使用前缀：`AIDEV-NOTE:`、`AIDEV-TODO:`、`AIDEV-QUESTION:`
- 不要删除已有的 `AIDEV-NOTE` 注释
