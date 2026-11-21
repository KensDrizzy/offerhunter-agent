# app/AGENTS.md

本文件补充 `app/` 主应用装配层、业务域、Spring Modulith 与 Liquibase 的开发规范，与根目录 [AGENTS.md](../AGENTS.md) 配合使用。

## 定位与业务域划分

`app/` 负责组装 `core`、`channels`、`providers`、`plugins`、`agents`，并承载 Web 管理后台、职位数据域与状态化工作流。通用 Agent 抽象不要放进 `app/`。

基础包：`app/src/main/java/com/git/hui/jobclaw/`

- `agents/`：LangGraph4J 岗位数据工作流（`TaskClassify` -> `TaskGather` -> `DraftWasher` -> `HitlReviewGate` -> `DraftPublish`）、Checkpoint 持久化与飞书人工审批；其子包 `agents/jobfetch/` 为职位抓取共享契约。
- `gather/`：AI 职位采集流水线（`GatherAiAgent`、`OfferGatherService`）。
- `oc/`：职位信息增删改查、草稿管理、投递看板、MCP 服务端点。
- `user/`：用户管理、微信登录、会员支付与 JPA 配额管理。
- `llm/`：大模型调用审计、供应商配置与计量统计。
- `configs/`：全局字典与动态环境配置。
- `web/`：前台与管理后台 Controller、拦截器、配置与 Hook。
- `openapi/`：跨平台账号集成客户端。
- `constants/`：各业务域枚举；`components/`：异步执行、ID 生成、`.env` 处理等横切组件；`util/`：网络与通用工具。

常见域内分层：`dao/entity/` -> `dao/repository/` -> `service/` -> `convert/`。Service 默认写实现类，不为形式新增单实现接口。

## Spring Modulith 模块边界（强制）

[application.yml](src/main/resources/application.yml) 启用了 `spring.modulith.detection-strategy: explicitly-annotated`，各业务模块在 `package-info.java` 中声明允许依赖关系，并由 [ModulithStructureTest.java](src/test/java/com/git/hui/jobclaw/ModulithStructureTest.java) 守护无环依赖：

| 模块 ID | 允许依赖（`allowedDependencies`） |
|---|---|
| `configs` | 无（`{}`） |
| `jobfetch`（`agents.jobfetch`） | 无（`{}`） |
| `oc` | `configs`、`jobfetch` |
| `gather` | `configs`、`oc`、`jobfetch` |
| `user` | `configs`、`gather` |
| `llm` | `user` |
| `agents` | `configs`、`oc`、`gather`、`jobfetch` |

新增跨包依赖前先核对上表：严禁制造反向或循环依赖；若确需扩展模块依赖，同步更新对应 `package-info.java` 并通过 `ModulithStructureTest`。

## 数据库与 Liquibase 红线

- `dev` / `test` / `prod` 全环境统一使用 **MySQL 8 + Liquibase**，关闭 Hibernate 自动改表（`ddl-auto=none`）。
- 环境差异资源位于 `app/src/main/resources-env/{dev,test,prod}/`。
- 变更表结构或初始化数据时：在 `app/src/main/resources/db/changelog/` 新增带日期后缀的 SQL 文件（如 `update_schema_YYMMDD.sql` / `update_data_YYMMDD_*.sql`），再追加到 `db.changelog-master.xml`。
- **严禁修改已执行的历史 SQL 文件**，否则会破坏 Liquibase checksum 校验导致启动失败。

## Web 接口与状态契约

- Controller 统一使用 `ResVo<T>` / `PageListVo<T>` 返回结构，业务错误统一抛 `BizException(StatusEnum)`。
- 可选能力（如 IM 渠道、微信支付、MCP 等）在关闭时，查询接口仍须返回明确的结构化状态，区分“未启用”“已启用但暂无数据”和“加载失败”，不靠缺失路由或返回首页 HTML 表达禁用。
- 后端返回给前端的提示文案同步遵守 [ui-react/AGENTS.md](../ui-react/AGENTS.md) 中的精简规则，不在后端重新拼入冗余介绍。

## 验证命令

```bash
# 架构边界守护（涉及 app/ 跨包改动必跑）
./mvnw test -pl app -Dtest=ModulithStructureTest

# 离线评测回归（涉及 Prompt、意图、抽取或状态图改动必跑）
./mvnw test -pl app -Dtest=JobClawOfflineEvalSuiteTest

# 定向单测示例
./mvnw test -pl app -Dtest=ExcelLoadTest
```

涉及启动类、配置或 Liquibase 改动时，实际启动 `./mvnw spring-boot:run -pl app`，确认 `http://localhost:8087/actuator/health` 返回正常，并检查目标表与 Liquibase changelog 执行结果。
