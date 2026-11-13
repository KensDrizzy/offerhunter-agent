---
title: 02、本地H2零依赖启动与MySQL-Liquibase开发联调手册
date: 2026-11-13
categories:
  - Java
  - SpringBoot
  - SpringAI
tags:
  - 求职派
  - JobClaw
  - Liquibase
author: 沉默王二
---

大家好，我是二哥呀。

上一篇我们把求职派 22 个 Maven 模块的分工和双模构建骨架理顺了，这一篇就到了真刀真枪把服务跑起来的环节。很多同学在跑开源项目时都有过类似阴影：文档里轻描淡写一句“导入 SQL 即可运行”，结果打开目录一看有四五份日期不同的 `.sql` 脚本，导进去之后启动还是报缺字段；或者改了几条测试数据后想切分支，发现连 Git 工作区里的本地库文件也跟着脏了。

求职派在本地研发体验上做了双轨制设计：第一次接触项目时，你可以利用仓库内置的 H2 种子数据库文件，不装任何外部中间件就把前后端完整工作台跑起来；进入深水区做商业化配额账本、状态图断点恢复或多租户并发联调时，又能通过一条 Maven Profile 指令切到 MySQL 8，由自动建库引导器与 Liquibase 变更集接管全量表结构演进。今天二哥就手把手带你走完这两套启动流程、后台大模型供应商配置以及高频排障方法。（全文比较肝，保证大家能学到很多）

## 01、H2 种子库隔离启动与内置控制台调试

我们先从门槛最低的默认 `dev` 模式开始。求职派在 `workspace/datas/jobclaw.mv.db` 中预先内置了一份干净的 H2 种子数据库，里面已经初始化好了基础管理员账号、默认全局字典以及若干条演示用的校招职位数据。但要注意，`jobclaw.mv.db` 受 Git 版本控制跟踪，如果启动应用时读写原始文件，你本地产生的会话记录、测试草稿和密钥修改都会污染仓库工作区，后续执行 `git pull` 时很容易触发二进制文件冲突。

因此在首次启动之前，标准动作是在仓库根目录复制出一份专属的配置文件和个人数据库副本：

```bash
cp .env.example .env
cp workspace/datas/jobclaw.mv.db workspace/datas/jobclaw-my.mv.db
```

复制完成后，打开根目录的 `.env` 文件，把 `JOBCLAW_DATABASE_NAME` 改成刚才新建的文件名前缀 `jobclaw-my`（切记不要填 `.mv.db` 扩展名，驱动会自动拼接后缀）。我们对照 `app/src/main/resources-env/dev/application-dal.yaml` 中的数据源模板就能看明白它的拼接原理：

```yaml
jobclaw:
  database:
    name: ${JOBCLAW_DATABASE_NAME:jobclaw}
spring:
  datasource:
    url: jdbc:h2:${AGENT_WORKSPACE:file:./workspace/}datas/${jobclaw.database.name};DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
```

如上方配置所示，H2 连接串会自动定位到 `./workspace/datas/jobclaw-my` 文件，并附带 `DB_CLOSE_DELAY=-1` 参数保持虚拟机存活期间连接池不断开；同时 `dev` 模式下开启了 Hibernate `ddl-auto: update` 与 `/h2-console` 网页控制台。确认当前终端位于仓库根目录后，先安装一次本地子模块快照，再启动主应用：

```bash
./mvnw -U -DskipTests install
./mvnw spring-boot:run -pl app
```

这里之所以推荐首次运行时先执行 `install`，是因为 `-pl app` 仅编译主装配模块本身，如果本地 `.m2` 仓库里还没有 `jobclaw-websocket`、`core` 等兄弟模块的 `0.0.1-SNAPSHOT` 构件，Maven 解析器就会报依赖缺失。等控制台打印出端口 `8087` 监听就绪的日志后，打开浏览器访问 `http://localhost:8087` 就能看到求职派工作台界面，访问 `http://localhost:8087/h2-console` 还能在网页端执行 SQL 检查实时表数据：

![H2 模式启动成功后访问本地工作台](https://cdn.paicoding.com/stutymore/01-✅求职派本地开发环境搭建指南-20260617173903.png)

```mermaid
flowchart LR
    Seed["workspace/datas/jobclaw.mv.db 种子库"] -->|"cp 拷贝隔离"| MyDb["jobclaw-my.mv.db 个人开发库"]
    Env[".env 设置 JOBCLAW_DATABASE_NAME=jobclaw-my"] --> MyDb
    MyDb --> RunDev["根目录执行 ./mvnw spring-boot:run -pl app"]
    RunDev --> Web8087["访问 localhost:8087 与 /h2-console"]
```

【截图：H2零依赖种子库拷贝与启动流转图；风格：checklist-card；截图目标：展示复制.env、拷贝jobclaw-my.mv.db、根目录install与启动app四个标准步骤及防污染原理；关键词：H2种子库、jobclaw-my、零外部依赖、h2-console】

在 IDEA 中配置启动项时同理，运行主类选择 `app` 模块下的启动入口，Working Directory 保持为项目根目录，Active profiles 留空或填 `dev` 即可运行：

![IDEA 本地运行配置与控制台输出示意](https://cdn.paicoding.com/stutymore/01-✅求职派本地开发环境搭建指南-20260617171734.png)

## 02、切换 MySQL 8 开发模式与自动建库引导器

跑通 H2 体验之后，如果你要开发涉及行级锁、乐观锁版本号并发校验或者多会话持久化恢复的功能，就需要切换到 `test` 模式联调本地 MySQL 8.0。很多项目的本地联调要求开发者先手动打开 Navicat 创建 `jobclaw` 数据库并设置字符集，一旦忘记选 `utf8mb4` 就会在存入带 Emoji 的职位文案时报错。

求职派在 `app` 模块的数据源初始化阶段内置了一个基于 `@ConditionalOnClass(name = "liquibase.Liquibase")` 条件装配的自动建库引导器。只要激活了携带 Liquibase 依赖的 `test` 或 `prod` Profile，它就会在业务持久层与迁移脚本执行前，先从 JDBC URL 中解析出主机、端口和库名，连接 MySQL 服务端执行幂等建库语句：

```java
String createSql = String.format(
        "CREATE DATABASE IF NOT EXISTS `%s` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci",
        dbName);
try (Connection conn = DriverManager.getConnection(serverUrl, username, password);
     Statement stmt = conn.createStatement()) {
    stmt.execute(createSql);
}
```

有了这段前置引导逻辑，本地只需保证 MySQL 8 实例处于运行状态且账号具备建库权限，连空的 Schema 都不用手动创建。我们在根目录 `.env` 中填入本地 MySQL 连接信息并开启 Liquibase 开关：

```dotenv
DATABASE_HOST=127.0.0.1
DATABASE_PORT=3306
DATABASE_SCHEMA=jobclaw
DATABASE_USERNAME=root
DATABASE_PASSWORD=your_local_password
DATABASE_LIQUIBASE_ENABLED=true
```

接着在仓库根目录显式携带 `-Ptest` 参数完成构建与启动：

```bash
./mvnw -U -Ptest -DskipTests install
./mvnw -Ptest -pl app spring-boot:run
```

观察 `app/src/main/resources-env/test/application-dal.yaml` 可以发现，`test` 模式下 `spring.jpa.hibernate.ddl-auto` 被严格设为了 `none`。这意味着在 MySQL 环境里，Hibernate 被剥夺了私自改表的权力，所有表创建、字段扩充和唯一索引维护都收归 Liquibase 统一管控，避免了开发期随手改一个实体属性就在库里留下野生字段的乱象。

```mermaid
sequenceDiagram
    participant Dev as 开发者终端
    participant Maven as Maven (-Ptest)
    participant Init as 数据源前置引导器
    participant LB as Liquibase 迁移引擎
    participant MySQL as MySQL 8.0 实例

    Dev->>Maven: 执行 ./mvnw -Ptest -pl app spring-boot:run
    Maven->>Init: 注入 resources-env/test 与 Liquibase 依赖
    Init->>MySQL: CREATE DATABASE IF NOT EXISTS jobclaw (utf8mb4)
    Init->>LB: 移交已就绪的目标数据源
    LB->>MySQL: 校验 DATABASECHANGELOG 并按序执行增量变更集
```

【截图：MySQL模式自动建库与Liquibase接管时序；风格：swimlane；截图目标：呈现-Ptest激活、自动创建utf8mb4数据库、Hibernate禁用ddl-auto以及Liquibase接管Schema的完整先后顺序；关键词：-Ptest、自动建库、utf8mb4、ddl-auto=none】

![MySQL 数据库连接与建表结果查看](https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618092718.png)

## 03、Liquibase 主干账本与 V3 七组增量变更集演进

为什么求职派在 V3 商业化升级中重度依赖 Liquibase？因为老用户的数据库里已经存有成百上千条校招岗位和账号记录，升级架构时绝不能粗暴地 `DROP TABLE` 重来。打开 `app/src/main/resources/db/changelog/db.changelog-master.xml`，可以看到主控账本按演进时间轴串联了初始基线与多组增量文件，其中 V3 核心商业化底座集中在 `261113_00000001` 至 `261113_00000007` 七组变更集中。

为了让同一份 XML 变更集在全新空库和已有历史表结构的存量库上都能安全重放，每一组变更集顶部都配置了严密的 `<preConditions onFail="MARK_RAN">` 前置断言。我们截取第 7 组 MCP 访问令牌表的变更声明来看：

```xml
<changeSet id="261113_00000007" author="jobclaw-v3">
    <preConditions onFail="MARK_RAN">
        <not>
            <tableExists tableName="mcp_api_token"/>
        </not>
    </preConditions>
    <createTable tableName="mcp_api_token" remarks="MCP API Token哈希鉴权与限流表">
```

当 Liquibase 扫描到当前库中尚未存在 `mcp_api_token` 表时，会创建该表并建立 `uk_mcp_token_sha256` 唯一索引，随后在 `DATABASECHANGELOG` 元数据表中记下一笔执行哈希；如果存量库此前已经建过同名表，`MARK_RAN` 策略会将其平滑标记为已执行而不会抛异常中断启动。

我们把这七组 V3 增量变更集承载的业务演进脉络串起来看：第一组 `261113_00000001` 为核心职位表 `oc_info` 扩充了 `salary`、`salary_min`、`salary_max`、`education`、`experience`、`tech_tags` 等结构化筛选字段及复合索引，同时在 `user_interest` 订阅表新增 `last_pushed_oc_id` 增量水位线与推送开关，支撑结构化精准检索与防重复主动推送；第二组 `261113_00000002` 新建 `user_job_application` 投递进度跟踪表，通过 `(user_id, oc_id)` 唯一约束承载求职看板状态流转；第三组 `261113_00000003` 与第四组 `261113_00000004` 联合构建了 `user_quota_account`（默认每日 50,000 免费额度并带乐观锁 `version` 列）和 `quota_ledger`（基于 `biz_id + phase` 唯一索引的三阶段幂等配额流水表），守住商业化算力成本防线；第五组 `261113_00000005` 创建 `langgraph_checkpoint` 表，用 `clob` 大文本列持久化多步采集工作流节点状态；第六组 `261113_00000006` 创建 `draft_hitl_review` 人工审核队列表，接住低置信度或高风险职位草稿；第七组 `261113_00000007` 则落地 `mcp_api_token` 表，用 SHA-256 哈希替代早期的明文标识鉴权。

```mermaid
flowchart TD
    Master["db.changelog-master.xml 主账本"] --> CS1["01: oc_info结构化薪资标签与推送水位"]
    CS1 --> CS2["02: user_job_application 求职投递看板"]
    CS2 --> CS34["03-04: user_quota_account 与 quota_ledger 配额账本"]
    CS34 --> CS56["05-06: langgraph_checkpoint 与 draft_hitl_review"]
    CS56 --> CS7["07: mcp_api_token SHA-256哈希鉴权表"]
```

【截图：V3七组Liquibase增量变更集演进蓝图；风格：data-board；截图目标：按01至07编号清晰展示每组ChangeSet对应的核心表名、唯一索引约束及其支撑的V3商业化特性；关键词：Liquibase、7组变更集、MARK_RAN、配额账本、检查点】

以后大家自己在二次开发中要给求职派加新表或加字段时，切记照着这套规范新增独立编号的 `<changeSet>`，声明标准 JDBC 跨库类型（如 `bigint`、`varchar`、`clob`、`timestamp`），千万不要去篡改已经合入主干的历史变更集，否则 Liquibase 校验 MD5 摘要不匹配时会拒绝启动以保护线上表结构一致性。

## 04、后台可视化接入大模型供应商与工作台实测

数据库与后端服务跑起来之后，下一步就是给业务 Agent 接上聪明的“大脑”。很多同学习惯去翻 `.env` 找填 `OPENAI_API_KEY` 的地方，但在求职派里，多供应商接入与模型路由是通过后台数据库动态管理的，这样运营人员在生产环境更换备用 Key、调整默认模型或者新增兼容厂商时，无需重启后端进程即可生效。

先在浏览器打开 `http://localhost:8087` 登录管理端，点击左侧导航栏的「LLM 供应商」菜单，可以看到系统内置支持的四大接入风格（`apiStyle`）：`openai`（兼容 DeepSeek、智谱 GLM、月之暗面、硅基流动等一切遵循标准 `/v1/chat/completions` 协议的服务商）、`ali`（阿里百炼 DashScope）、`anthropic`（Claude 系列）以及本地兼容网关：

![后台大模型供应商管理列表界面](https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626172134.png)

点击新增或编辑供应商，填入厂商对应的 `Base URL` 与你在官方控制台申请的 `API Key`，再添加该供应商旗下的具体模型编码（例如 `deepseek-chat`、`qwen-plus` 或支持视觉理解的多模态模型）并勾选模型能力类型（文本对话、视觉多模态或向量嵌入）：

![新增或编辑大模型供应商配置弹窗](https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626201455.png)

点击保存后，后端模型提供者管理器会监听配置变更事件，即时重建底层模型实例缓存。而且普通求职者进入前台工作台时并不会被迫面对复杂的模型参数下拉框，系统会自动按照“用户个人偏好（格式如 `deepseek#deepseek-chat`） -> 平台全局默认模型”的顺序解析可用模型，同时为每位普通注册用户自动开通每日 50,000 Tokens 的免费体验配额。

```mermaid
flowchart LR
    AdminUI["后台 LLM供应商 页面保存配置"] --> DbStore["落库持久化并触发刷新事件"]
    DbStore --> Registry["模型注册表重建 Provider 实例"]
    UserChat["工作台发送提示词或斜杠命令"] --> Quota["三阶段幂等配额预占校验"]
    Quota --> Registry
```

【截图：后台LLM供应商动态注册与工作台调用流；风格：whiteboard；截图目标：展示管理员在Web界面配置BaseURL与APIKey后动态刷新内存模型池并响应前台/match与/interview指令的过程；关键词：LLM供应商、provider#modelName、50000免费配额、动态刷新】

配置妥当后，回到前台对话工作台发送提示词下达任务即可验证联调效果。你可以先输入 `/help` 查看当前注册的全部系统斜杠命令，输入 `/agents` 浏览五大业务专家，再挑选职位广场里的任意岗位编号输入 `/match 1001` 体验四维人岗匹配与差距诊断，或者输入 `/interview 1001` 开启带追问评估的模拟面试：

![工作台大模型对话与业务指令交互验证](https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626202907.png)

## 05、Actuator 健康检查与高频启动故障排查手册

在日常本地联调和代码评审验证中，二哥总结了一套百试不爽的排障顺序：**先看 Actuator 健康端点，再看 Profile 激活日志，最后查元数据锁表**，千万不要一看到网页打不开就盲目怀疑 `.env` 密码写错了。

每次执行完启动命令后，第一步先用终端或浏览器请求健康检查接口：

```bash
curl -s http://localhost:8087/actuator/health
```

只要返回状态码 200 且响应体包含 `"status":"UP"`，就证明 Spring 容器、底层数据库连接池以及磁盘空间均已健康就绪，此时再去打开首页 `http://localhost:8087` 或启动 `ui-react` 的 `3000` 端口联调。如果健康检查不通或启动中途退出，按下面四个高频症状对号入座，十有八九能在一分钟内定位病灶。

第一种典型症状是：**连上了本地 MySQL，打开库一看只有几张 `jobrunr_` 开头的定时任务表，`oc_info`、`user_quota_account` 等几十张业务表一张都没建出来**。这几乎百分之百是因为你只改了 `.env` 里的 MySQL 地址，启动命令却漏加了 `-Ptest`（或者在 IDEA 的 Maven 面板里没有勾选 `test` Profile），导致 `spring-boot-starter-liquibase` 根本没进类路径；少数情况则是 `.env` 里误把 `DATABASE_LIQUIBASE_ENABLED` 设成了 `false`。检查控制台启动日志里有没有打印 `The following 1 profile is active: "test"` 就能一眼识破。

第二种常见报错是 **Liquibase 等待变更锁超时（`Waiting for changelog lock`）**。这是因为上一次在执行迁移脚本中途强行 `kill -9` 杀掉了进程，导致 MySQL 的 `DATABASECHANGELOGLOCK` 表里 `LOCKED` 字段残留为 `1`。此时连接本地 MySQL 执行一行解锁语句即可恢复：

```sql
UPDATE DATABASECHANGELOGLOCK SET LOCKED = 0, LOCKEDBY = NULL, LOCKGRANTED = NULL WHERE ID = 1;
```

第三种症状是 **Maven 报错找不到 `com.git.hui.jobclaw:jobclaw-websocket:jar:0.0.1-SNAPSHOT` 或工作区相对路径写到了 `app/workspace/` 下**。这说明你违规进入了 `cd app` 子目录执行启动命令，切回仓库根目录运行 `./mvnw -U -Ptest -DskipTests install` 后再用 `-pl app` 启动即可。第四种则是端口 `8087` 被上次未退出的僵尸 Java 进程占用，在 macOS 下通过 `lsof -i :8087` 查出 PID 终止旧进程，或在 `.env` 中临时调整 `SERVER_PORT` 即可解决。

```mermaid
flowchart TD
    Fail["本地启动异常或业务表缺失"] --> Check1{"日志激活 Profile 是否正确?"}
    Check1 -->|"仅看到 dev 却想连 MySQL"| Fix1["补加 -Ptest 重新 install 并启动"]
    Check1 -->|"已激活 test 仍缺业务表"| Check2{"检查 DATABASE_LIQUIBASE_ENABLED"}
    Check2 -->|"卡在 Waiting for changelog lock"| Fix2["清理 DATABASECHANGELOGLOCK 残留锁"]
    Check2 -->|"报本地 SNAPSHOT 模块缺失"| Fix3["退回仓库根目录执行 ./mvnw -U install"]
```

【截图：求职派本地启动高频故障诊断决策树；风格：checklist-card；截图目标：针对只见JobRunr表缺业务表、Liquibase锁残留、SNAPSHOT依赖缺失及端口占用四类故障给出精准排查路径；关键词：Actuator健康检查、JobRunr表、DATABASECHANGELOGLOCK、排障决策树】

![本地开发常见控制台日志与状态核验](https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618093900.png)

## ending

跟着这篇手册走完一遍，不论是三分钟跑通 H2 种子库做功能尝鲜，还是挂载本地 MySQL 8 走通 Liquibase 七组商业化变更集联调，相信你都已经轻车熟路了。你可以看到，求职派把许多容易绊倒开发者的繁琐手工步骤——比如首次建库设字符集、存量表幂等升级、大模型密钥热更新——都转化成了确定性的工程代码与标准契约。

【优秀的本地联调体验绝不是靠写十页免责说明堆出来的，而是用种子库物理隔离、自动建库引导和可重放的数据库变更集把人为失误挡在启动之前。】

本地联调跑顺之后，下一篇我们就把视角拉到线上云服务器与容器集群，看看在生产环境如何完成 `-Pprod` 打包、安装 Playwright 无头浏览器系统依赖、挂载可选 Redis 高可用组件以及配置多渠道反向代理与回调域名。

没有什么使我停留——除了目的，纵然岸旁有玫瑰、有绿荫、有宁静的港湾，我是不系之舟。我们下篇见！

### 如何把求职派写到简历上？

在面试中当面试官追问“你们团队平时怎么管理多环境数据库变更和本地联调稳定性”时，把本篇涉及的工程机制组织进简历与回答里，能展现出扎实的研发效能与生产敬畏心：

- **可重放数据库版本演进体系落地**：基于 Liquibase 构建跨 H2 与 MySQL 8 的声明式 Schema 变更流水线，通过前置条件幂等断言管理职位结构化索引、三阶段幂等配额账本、状态图检查点及哈希令牌等 7 组核心增量变更集，禁用生产与联调态 ORM 自动改表，保障存量数据零损升级。
- **自适应数据源前置引导与零配置体验优化**：设计条件化数据库初始化引导组件，在迁移脚本执行前自动解析 JDBC 元数据并幂等创建 `utf8mb4` 目标库；配合嵌入式种子库副本隔离策略，将新成员本地全栈环境首次跑通耗时压缩至 3 分钟以内。
- **多供应商大模型动态注册与热切换**：研发基于数据库的 LLM 供应商与模型能力管理中心，统一纳管 OpenAI 兼容、DeepSeek、阿里百炼与 Anthropic 等多模态端点，支持运行时在线变更密钥与用户级偏好模型路由而无需重启后端实例。
- **多租户每日免费配额与工作台命令交互联调**：结合乐观锁账户表与流水账本为注册求职者提供每日 50,000 Tokens 默认额度保障，支持通过网页工作台与 IM 斜杠命令实时触发四维人岗匹配与差距诊断及多轮模拟面试问答。
- **标准化健康探针与数据库迁移锁自愈规范**：集成 Spring Boot Actuator 构建应用与数据源存活探针，梳理 Profile 构建资源核验、快照反应堆构建及迁移元数据锁恢复SOP，大幅降低多模块并行开发期的环境排障耗时。
