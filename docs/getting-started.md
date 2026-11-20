# JobClaw（求职派）V3 快速启动指南

本文档面向首次拉取仓库的开发者，提供从环境自检、MySQL 8 与 Liquibase 一键启动、大模型供应商接入到工作台交互验证的完整步骤。

## 01、前置环境要求

本地运行求职派后端主应用需要安装 JDK 21 与本地 MySQL 8.0 实例，建议在终端执行 `java -version` 确认主版本号为 21。项目根目录内置了 Maven Wrapper（对应 Maven 3.9.10），无需单独配置全局 Maven 即可通过 `./mvnw` 编译与启动全部 22 个子模块。检索与缓存限流层保持本地轻量开发体验：职位混合检索依托工作空间内的本地持久化 Apache Lucene 9.12.3 索引，限流与热缓存依托进程内 Guava 滑动窗口实现，无需额外部署搜索引擎集群或外部 Redis。

若需开发调试 `ui-react/` 目录下的 Next.js 15 前端源码，本地需准备 Node.js 20 及以上版本与 `pnpm` 包管理器。若仅体验完整业务功能，后端 `app` 模块已内置打包好的前端静态资源，启动 Spring Boot 后访问 `http://localhost:8087` 即可使用。

## 02、配置环境变量与一键启动（默认 dev 模式）

求职派在本地开发（默认 `dev`）、测试联调（`test`）与生产环境（`prod`）全环境同构使用 **MySQL 8 + Liquibase**，统一关闭 Hibernate 自动改表（`ddl-auto: none`），消除开发环境自动改表与上线迁移脚本不一致的风险。首次启动无需手动建库导表，先从模板复制一份个人环境变量文件：

```bash
cp .env.example .env
```

打开根目录 `.env` 文件，填写本地 MySQL 8 的库名、连接地址与账号密码（`.env.example` 默认用户名已设为 `root`，请填入本机真实密码）：

```dotenv
JOBCLAW_DATABASE_NAME=jobclaw
DATABASE_HOST=localhost
DATABASE_PORT=3306
DATABASE_USERNAME=root
DATABASE_PASSWORD=your_mysql_password
JOBCLAW_SERVER_PORT=8087
```

随后始终在**仓库根目录**执行启动命令（切勿进入 `app/` 子目录执行，否则多模块依赖与工作区相对路径将无法正常解析）：

```bash
./mvnw spring-boot:run -pl app
```

应用启动时会通过 `createDatabaseIfNotExist=true` 自动创建 `jobclaw` 数据库，并由 Liquibase 按序执行主干与全部增量变更集、写入初始字典与供应商元数据。若首次拉取代码提示本地 `0.0.1-SNAPSHOT` 子模块找不到，先在仓库根目录执行一次全量安装再启动主应用：

```bash
./mvnw -U -DskipTests install
./mvnw spring-boot:run -pl app
```

## 03、多环境资源切换与生产扩展说明（test / prod 模式）

当需要按测试服或生产服参数隔离运行（加载 `app/src/main/resources-env/test` 或 `prod` 目录下的日志、调度及外部扩展配置）时，可在启动或打包命令中显式指定对应的 Maven Profile：

```bash
./mvnw -Ptest -pl app spring-boot:run
```

全环境共享同一套 `db/changelog/db.changelog-master.xml` 幂等变更集；在高并发多实例生产环境下，还可通过开启 `jobclaw.infra.redis.enabled=true` 按需挂载外部 Redis 扩展承接分布式限流、Webhook 幂等去重与配额热缓存。

## 04、健康检查与前端联调

后端控制台输出启动完成日志后，先访问健康检查端点确认数据源与核心组件就绪状态：

```bash
curl http://localhost:8087/actuator/health
```

返回 `{"status":"UP"}` 后，浏览器打开 `http://localhost:8087` 即可进入求职派工作台。若需修改前端界面，可在另一个终端进入 `ui-react/` 启动热更新服务：

```bash
cd ui-react
pnpm install
pnpm dev
```

前端开发服务默认监听 `http://localhost:3000`，修改组件代码后会实时刷新预览，验证无误前无需执行静态资源部署脚本。

## 05、配置大模型供应商与 MCP 访问令牌

普通体验无需把所有模型密钥硬编码进 `.env`。使用管理员账号登录后台（默认开发账号密码可查阅初始化数据脚本 `init_data_250722.sql` 或后台配置页），进入「LLM 供应商」管理页面，填入 OpenAI 兼容（如 DeepSeek、硅基流动）、Gemini 或 Anthropic 的 `Base URL` 与 `API Key` 并保存，运行时会自动刷新模型注册表。

V3 版本内置了多租户每日免费 Token 额度（默认 50,000 Tokens/天）与 TCC 三阶段（预占、结算、释放）Token 额度账务。若希望在 Cursor、Claude Desktop 等外部客户端中通过 MCP 协议检索求职派职位库，请在个人中心签发以 `jc_mcp_` 开头的专属访问令牌，并将其配置到客户端 `Authorization: Bearer jc_mcp_xxx` 请求头中（系统服务端默认已关闭旧版明文标识鉴权）。

## 06、工作台与多渠道斜杠命令速查

在网页工作台、微信 ClawBot、飞书或钉钉会话中，除发送自然语言提示词下达任务外，还支持以下系统级斜杠命令快速调度业务 Agent：

| 命令格式 | 适用场景与执行效果 |
| :--- | :--- |
| `/help` | 查看当前会话支持的全部系统斜杠命令及用法说明 |
| `/agents` | 列出运行时已注册的全部业务 Agent 及其职责简介 |
| `/current` | 查看当前会话绑定的活跃 Agent 与生效模型信息 |
| `/agent <agentId>` | 手动将当前会话固定绑定至指定业务 Agent |
| `/match <ocId>` | 针对指定职位编号执行四维岗位匹配度诊断与简历差距分析 |
| `/interview <ocId>` | 基于目标岗位 JD 与个人画像开启 VIP 四阶段状态化模拟面试（八股问答 / 项目深挖 / 场景设计 / 综合复盘） |
| `/plan` | 查看或管理当前求职准备计划与任务执行进度清单 |
| `/model` | 查看可用模型列表或切换当前用户的个人偏好推理模型 |
| `/reset` | 清空当前会话绑定关系与上下文状态，恢复自动意图路由 |
