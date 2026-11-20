# JobClaw（求职派）V3 商业化升级与教程重构总蓝图

本文件是求职派（JobClaw）工程升级与专栏教程重构的权威执行契约。后续多工作区并行研发、数据库变更、评测集建设与全量教程改写均以本蓝图定义的模块边界、表结构、Java 接口签名与篇目映射为准。

> **升级落地复盘与语雀同步执行手册**：关于 V3 七大板块最终落地的源码知识点全景、100 题离线基准实测指标，以及面向语雀知识库（`https://www.yuque.com/itwanger/yyt72l`）和知识星球的四类逐篇同步操作清单，请配套查阅 [JobClaw-V3升级知识点全景与语雀专栏同步指南.md](JobClaw-V3升级知识点全景与语雀专栏同步指南.md)。

---

## 一、架构定位与本地/生产双模运行边界

### 1.1 星球项目矩阵分工与求职派独占主场

求职派面向校招与社招求职者承担双重职能：对内作为实用的个人求职生产力工具，对外作为 Java 与 AI 应用方向求职者可写进简历的商业级多租户实战项目。为避免与星球内部兄弟项目重复建设，边界划分如下：

单机终端研发工具能力归属 PaiCLI（本地代码检索、终端交互、进程级沙箱与 Git 快照回滚），求职派不在公网服务端复刻本地终端工具；通用企业异构文档重型解析与部门级知识库归属派聪明（PaiSmart），求职派不引入重型 Tika、Kafka 与外部搜索引擎集群；静态简历排版与单页 PDF 导出归属派简历（PaiResume），求职派通过结构化诊断结果或标准 MCP 协议与之协同。

求职派聚焦四个独占主场：一是常驻在线的多渠道 IM 网关与多租户会话隔离（微信 ClawBot、钉钉、飞书、WebSocket 统一事件驱动路由与按用户隔离的三层动态画像）；二是受控的招聘情报采集、结构化清洗、置信度分流人工审批与入库流水线；三是覆盖“搜岗、岗位匹配度诊断、定制化模拟面试、增量订阅推送、个人投递看板”的完整求职服务周期；四是微信支付 V3 会员体系与大模型算力配额账本联动的商业 SaaS 计费与可观测底座。

### 1.2 本地轻量开发（`dev`）与测试生产（`test` / `prod`）演进契约

工程演进遵循“关系型数据层全环境同构 MySQL 8 + Liquibase、检索与限流缓存层本地零额外中间件启动、生产按需挂载外部扩展”的架构原则：

| 能力维度 | 本地开发模式（默认 `dev`） | 测试与生产模式（`-Ptest` / `-Pprod`） | 切换机制与兜底规范 |
|---|---|---|---|
| 关系型数据库与表维护 | MySQL 8.x（`createDatabaseIfNotExist=true` 自动建库），关闭 `ddl-auto`（`none`），由 Liquibase 自动建表并写入种子数据 | 同源 MySQL 8.x + Liquibase（`db.changelog-master.xml`）幂等变更集管理 | 全环境同构消除开发与生产方言差异，新增实体与 Liquibase XML 保持字段、长度、索引一致 |
| 职位混合检索引擎 | 本地持久化 Apache Lucene `9.12.3`（存储于 `${agent.workspace}/lucene/jobs`，内置 BM25 与 `KnnFloatVectorField` HNSW 向量索引） | 同源 Lucene `9.12.3` 持久化索引 + 百炼 `gte-rerank` 等远程精排接口 | 未配置 Embedding API Key 时自动退化为结构化硬过滤 + Lucene BM25 词项检索 |
| 限流、Webhook 去重与配额热缓存 | 基于 Guava `33.4.8-jre`（`LocalCacheManager` / `RateLimiter`）与分段锁的进程内实现 | 可选外部 Redis SPI 扩展实现（Lua 滑动窗口限流、Webhook `msgId` 幂等、配额热缓存） | 默认仅依赖本地缓存类库保证离线编译通过，通过 `@ConditionalOnProperty(prefix = "jobclaw.infra.redis", name = "enabled", havingValue = "true")` 按需挂载外部扩展 |
| 会话记忆与状态快照持久化 | 会话 YAML 与三层画像文件（加分段锁与原子写移动），状态图快照与人工审批单落 MySQL 表 | 会话存储支持切换数据库实现，状态图快照与人工审批单落 MySQL 表 | 通过 `ConversationStateStore` SPI 隔离存储介质 |
| 模块化边界治理 | Spring Modulith `2.0.3` `@ApplicationModule` 编译期包可见性与架构单测校验 | 同左，配合 Micrometer `ObservationRegistry` 输出 `gen_ai.*` 追踪指标 | 在 `app` 测试集通过 `ApplicationModules.of(JobClawApplication.class).verify()` 守护依赖方向 |

```mermaid
flowchart TB
    subgraph Channels["多端触达层 (channels/)"]
        WX["微信 ClawBot"]
        DD["钉钉 Stream"]
        FS["飞书 Bot"]
        WS["Web 工作台 WebSocket"]
    end

    subgraph Core["多租户运行时核心 (core/)"]
        Router["MsgRouter + AgentPermission 强制鉴权"]
        Guard["InputGuardrail (防提示词注入/限流) + OutputGuardrail (岗位链接防幻觉)"]
        Ctx["ContextBudgetAdvisor (静态前缀缓存优化 + 查询感知情景记忆)"]
        ReAct["ReActAdvisor + LuceneDynamicToolAdvisor + QuotaGuardMiddleware"]
        Trace["TTL + Micrometer GenAI Tracing"]
    end

    subgraph AgentsAndPlugins["业务智能体与插件层 (agents/ + plugins/)"]
        Rec["JobRecommendAgent"]
        Match["JobMatchAgent (人岗四维诊断)"]
        Mock["MockInterviewAgent (VIP 状态化模拟面试)"]
        Fetch["JobFetchAgent"]
        Lucene["job-library (Lucene 9 BM25 + HNSW 向量 + RRF + Rerank)"]
        PW["playwright (BrowserContext 并发池 + SSRF 防护)"]
        Plan["plan-notebook"]
    end

    subgraph App["商业应用与状态图装配层 (app/)"]
        LG["AgentExecutor (LangGraph4J + JpaCheckpointSaver + HITL 断点审批)"]
        Pay["微信支付 V3 + UserQuotaAccount + QuotaLedger 三阶段账本"]
        Kanban["多租户投递看板 user_job_application + JobRunr 增量订阅雷达"]
        MCP["SHA-256 令牌鉴权 MCP Server"]
    end

    Channels --> Router --> Guard --> Ctx --> ReAct
    ReAct --> AgentsAndPlugins
    ReAct --> Trace
    AgentsAndPlugins --> Lucene
    AgentsAndPlugins --> PW
    AgentsAndPlugins --> Plan
    App --> Core
    App --> AgentsAndPlugins
```

---

## 二、数据库与 Liquibase 精确表结构契约（全环境统一 MySQL 8）

为保障 `dev`、`test`、`prod` 全环境库表行为严格一致，`app/src/main/resources/db/changelog/db.changelog-master.xml` 新增变更集统一使用 Liquibase 原生声明式标签（`<addColumn>`、`<createTable>`、`<createIndex>`），配齐 `<preConditions onFail="MARK_RAN">` 实现存量库幂等重放。大文本字段在 Liquibase XML 中统一声明为 `clob`（在 MySQL 8 下映射为 `LONGTEXT`），时间字段统一声明为 `datetime`。

### 2.1 `oc_info` 职位正式表结构化字段扩展（ChangeSet `261113_00000001`）

补齐草稿表 `draft_oc` 已提取但正式表 `oc_info` 缺失的薪资、学历、经验字段，并新增标准化月薪上下限与技术标签列，支撑硬条件区间预过滤。原 `delivery_progress` 字段保留“企业招聘批次状态（网申中/已截止）”语义，个人投递进度迁移至独立多租户表。

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `salary` | `varchar(128)` | `NOT NULL DEFAULT ''` | 原始薪资描述（如 `20k-35k*15`、`面议`），与 `draft_oc.salary` 保持一致 |
| `salary_min` | `int` | `NULL` | 折算月薪下限（单位：千元/K），供数值区间检索 |
| `salary_max` | `int` | `NULL` | 折算月薪上限（单位：千元/K），供数值区间检索 |
| `education` | `varchar(64)` | `NOT NULL DEFAULT ''` | 最低学历要求（专科/本科/硕士/博士/不限），与 `draft_oc.education` 保持一致 |
| `experience` | `varchar(64)` | `NOT NULL DEFAULT ''` | 经验要求（实习/应届/1-3年/3-5年/5年以上），与 `draft_oc.experience` 保持一致 |
| `tech_tags` | `varchar(512)` | `NOT NULL DEFAULT ''` | 逗号分隔的标准化技能与岗位标签（如 `Java,Spring Boot,LangGraph4J`） |

索引契约：新增 `idx_oc_info_edu_exp(education, experience)`、`idx_oc_info_salary(salary_min, salary_max)`。同时为 `user_interest` 表补充推送游标列 `last_pushed_oc_id`（`bigint`, `NOT NULL DEFAULT 0`）与 `push_enabled`（`tinyint`, `NOT NULL DEFAULT 1`），支撑增量岗位订阅扫描。

### 2.2 多租户个人投递跟进表 `user_job_application`（ChangeSet `261113_00000002`）

对应实体类 `com.git.hui.jobclaw.oc.dao.entity.UserJobApplicationEntity`，承载求职者的个人投递漏斗、匹配得分缓存与面试提醒关联。

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `id` | `bigint` | `PRIMARY KEY, autoIncrement=true` | 主键 ID |
| `user_id` | `bigint` | `NOT NULL` | 求职派用户 ID（关联 `user_info.id`） |
| `oc_id` | `bigint` | `NOT NULL` | 正式岗位 ID（关联 `oc_info.id`） |
| `stage` | `varchar(32)` | `NOT NULL DEFAULT 'SAVED'` | 阶段枚举：`SAVED` / `TO_APPLY` / `APPLIED` / `WRITTEN_TEST` / `INTERVIEW_1` / `INTERVIEW_2` / `INTERVIEW_HR` / `OFFER` / `REJECTED` |
| `match_score` | `int` | `NULL` | 最近一次岗位匹配度评分（0~100） |
| `gap_summary` | `varchar(1000)` | `NOT NULL DEFAULT ''` | 人岗核心差距与准备建议摘要 |
| `referral_used` | `tinyint` | `NOT NULL DEFAULT 0` | 是否使用内推码（0 否 / 1 是） |
| `next_action_time` | `datetime` | `NULL` | 下一关键节点时间（笔试、面试或网申截止提醒） |
| `remind_task_id` | `varchar(64)` | `NOT NULL DEFAULT ''` | 关联的 JobRunr 提醒任务 ID |
| `notes` | `varchar(2000)` | `NOT NULL DEFAULT ''` | 候选人投递备注与面经复盘摘要 |
| `state` | `int` | `NOT NULL DEFAULT 1` | 记录状态（1 正常 / -1 删除） |
| `create_time` | `datetime` | `NOT NULL` | 创建时间 |
| `update_time` | `datetime` | `NOT NULL` | 更新时间 |

索引契约：唯一索引 `uk_user_job_app_user_oc(user_id, oc_id)`；普通索引 `idx_user_job_app_user_stage(user_id, stage, update_time)`、`idx_user_job_app_next_time(next_action_time)`。

### 2.3 多租户算力配额账户表 `user_quota_account`（ChangeSet `261113_00000003`）

对应实体类 `com.git.hui.jobclaw.user.dao.entity.UserQuotaAccountEntity`，管理免费每日刷新额度、VIP 周期配额包、加油包与并发预占冻结余额。扣减优先级固定为：当日免费可用额度 → VIP 周期包可用额度 → 永久加油包额度。

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `id` | `bigint` | `PRIMARY KEY, autoIncrement=true` | 主键 ID |
| `user_id` | `bigint` | `NOT NULL` | 用户 ID（唯一对应 `user_info.id`） |
| `tier_code` | `varchar(32)` | `NOT NULL DEFAULT 'FREE'` | 权益档位：`FREE` / `VIP_MONTH` / `VIP_QUARTER` / `VIP_YEAR` / `VIP_LIFE` |
| `daily_free_tokens` | `bigint` | `NOT NULL DEFAULT 50000` | 每日免费额度上限（Token 数） |
| `daily_used_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 当日已结算免费额度 |
| `daily_reset_date` | `varchar(16)` | `NOT NULL DEFAULT ''` | 最近一次日额度刷新日期（`yyyy-MM-dd`，跨天惰性重置） |
| `vip_package_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 会员周期配额包剩余 Token |
| `addon_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 加油包剩余 Token |
| `frozen_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 推理执行中 `RESERVE` 预占冻结 Token 总量 |
| `total_consumed_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 历史累计结算消耗总 Token |
| `version` | `bigint` | `NOT NULL DEFAULT 0` | JPA `@Version` 乐观锁版本号 |
| `create_time` | `datetime` | `NOT NULL` | 创建时间 |
| `update_time` | `datetime` | `NOT NULL` | 更新时间 |

索引契约：唯一索引 `uk_quota_account_user(user_id)`。

### 2.4 三阶段幂等配额流水表 `quota_ledger`（ChangeSet `261113_00000004`）

对应实体类 `com.git.hui.jobclaw.user.dao.entity.QuotaLedgerEntity`，记录每次模型调用的三阶段（`RESERVE` 预占、`SETTLE` 实扣结算、`RELEASE` 异常释放）以及微信支付成功后的会员配额发放（`GRANT`）。

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `id` | `bigint` | `PRIMARY KEY, autoIncrement=true` | 主键 ID |
| `biz_id` | `varchar(64)` | `NOT NULL` | 业务关联单号（LLM 调用传 `invocationId`，充值发放传 `"RECHARGE_" + rechargeId`） |
| `phase` | `varchar(16)` | `NOT NULL` | 阶段枚举：`RESERVE` / `SETTLE` / `RELEASE` / `GRANT` |
| `user_id` | `bigint` | `NOT NULL` | 用户 ID |
| `agent_id` | `varchar(64)` | `NOT NULL DEFAULT ''` | 触发调用的业务 Agent标识 |
| `model_key` | `varchar(128)` | `NOT NULL DEFAULT ''` | 模型标识 `provider#modelName` |
| `reserved_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 预占冻结 Token 数量 |
| `actual_tokens` | `bigint` | `NOT NULL DEFAULT 0` | 实际结算扣减或充值发放 Token 数量 |
| `delta_free` | `bigint` | `NOT NULL DEFAULT 0` | 免费桶变动量（扣减为负，释放为正） |
| `delta_vip` | `bigint` | `NOT NULL DEFAULT 0` | 会员包变动量（发放为正，扣减为负） |
| `delta_addon` | `bigint` | `NOT NULL DEFAULT 0` | 加油包变动量 |
| `status` | `varchar(16)` | `NOT NULL DEFAULT 'SUCCESS'` | 流水状态 |
| `remark` | `varchar(255)` | `NOT NULL DEFAULT ''` | 备注说明或异常释放原因 |
| `create_time` | `datetime` | `NOT NULL` | 创建时间 |

索引契约：唯一索引 `uk_quota_ledger_biz_phase(biz_id, phase)`（在数据库层保障任意重试或并发回调不发生重复预占、重复扣费、重复释放或重复充值发券）；普通索引 `idx_quota_ledger_user_time(user_id, create_time)`。

### 2.5 状态图持久化快照表 `langgraph_checkpoint` 与人工审核表 `draft_hitl_review`（ChangeSet `261113_00000005` / `261113_00000006`）

支撑 LangGraph4J `1.6.0-rc4` 的 `BaseCheckpointSaver` 持久化及采集清洗后的人工断点审批恢复。

**表一：`langgraph_checkpoint`**（对应 `com.git.hui.jobclaw.agents.checkpoint.LangGraphCheckpointEntity`）

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `id` | `bigint` | `PRIMARY KEY, autoIncrement=true` | 主键 ID |
| `thread_id` | `varchar(128)` | `NOT NULL` | 状态图执行线程标识（如 `gather-task-{taskId}`） |
| `checkpoint_id` | `varchar(128)` | `NOT NULL` | 对应 `Checkpoint#getId()` |
| `node_id` | `varchar(64)` | `NOT NULL DEFAULT ''` | 对应 `Checkpoint#getNodeId()` |
| `next_node_id` | `varchar(64)` | `NOT NULL DEFAULT ''` | 对应 `Checkpoint#getNextNodeId()` |
| `state_json` | `clob` | `NOT NULL` | 序列化后的 `OcAgentState` JSON 字符串 |
| `released` | `tinyint` | `NOT NULL DEFAULT 0` | `release(RunnableConfig)` 归档释放标记（0 活跃 / 1 已释放） |
| `seq_no` | `bigint` | `NOT NULL` | 同一 `thread_id` 内单调递增序号，保障快照历史严格按序读取 |
| `create_time` | `datetime` | `NOT NULL` | 创建时间 |

索引契约：唯一索引 `uk_lg_cp_thread_cp(thread_id, checkpoint_id)`；普通索引 `idx_lg_cp_thread_seq(thread_id, released, seq_no)`。

**表二：`draft_hitl_review`**（对应 `com.git.hui.jobclaw.agents.hitl.DraftHitlReviewEntity`）

| 列名 | Liquibase 类型 | 约束与默认值 | 说明 |
|---|---|---|---|
| `id` | `bigint` | `PRIMARY KEY, autoIncrement=true` | 审核单主键 ID |
| `thread_id` | `varchar(128)` | `NOT NULL` | 关联的状态图 `thread_id` |
| `checkpoint_id` | `varchar(128)` | `NOT NULL` | 挂起时的 `checkpoint_id` |
| `task_id` | `bigint` | `NOT NULL` | 关联 `gather_task.id` |
| `draft_ids` | `varchar(1000)` | `NOT NULL` | 待人工复核的草稿 ID 列表（逗号分隔） |
| `confidence_score` | `int` | `NOT NULL DEFAULT 0` | 清洗节点综合置信度得分（0~100） |
| `risk_reason` | `varchar(512)` | `NOT NULL DEFAULT ''` | 触发人工审批原因（如缺投递链接、新来源首次抓取、关键字段缺失） |
| `review_status` | `varchar(32)` | `NOT NULL DEFAULT 'PENDING'` | 审批状态：`PENDING` / `APPROVED` / `MODIFIED_APPROVED` / `REJECTED` |
| `reviewer_id` | `bigint` | `NULL` | 审批管理员用户 ID |
| `review_comment` | `varchar(512)` | `NOT NULL DEFAULT ''` | 审批意见 |
| `create_time` | `datetime` | `NOT NULL` | 创建时间 |
| `review_time` | `datetime` | `NULL` | 审批完成时间 |

索引契约：唯一索引 `uk_hitl_thread_cp(thread_id, checkpoint_id)`；普通索引 `idx_hitl_status_time(review_status, create_time)`。

### 2.6 MCP 安全访问令牌表 `mcp_api_token`（ChangeSet `261113_00000007`）

替换 `PermissionCheckInterceptor` 中将明文 `wxId` 当作 Bearer Token 的临时做法，对应 `com.git.hui.jobclaw.oc.mcp.token.McpApiTokenEntity`：包含 `id`（`bigint` PK）、`user_id`（`bigint NOT NULL`）、`token_name`（`varchar(64) NOT NULL`）、`token_prefix`（`varchar(16) NOT NULL`，用于前端掩码展示如 `jc_mcp_ab12...`）、`token_sha256`（`varchar(64) NOT NULL`，仅存哈希不存明文）、`scopes`（`varchar(255) NOT NULL DEFAULT 'oc:read'`）、`rate_limit_per_min`（`int NOT NULL DEFAULT 60`）、`expire_time`（`datetime NULL`）、`state`（`int NOT NULL DEFAULT 1`）、`create_time`、`update_time`。唯一索引：`uk_mcp_token_sha256(token_sha256)`。

---

## 三、并行代码改造切分与跨模块精确接口契约（零文件冲突）

为保障多个开发工作区同时编码与跑单测时不产生任何文件级合并冲突，全仓按目录所有权严格划分为三个独立工作分片（Slice）：

| 工作分片 | 独占读写目录范围 | 严禁修改目录范围 |
|---|---|---|
| **Slice A（Harness与模型路由层）** | `core/**`、`providers/**`、`channels/**` | `plugins/**`、`agents/**`、`app/**`、`ui-react/**` |
| **Slice B（检索/浏览器插件与求职业务 Agent层）** | `plugins/**`、`agents/**`（含 `agents/pom.xml`） | `core/**`、`providers/**`、`channels/**`、`app/**`、`ui-react/**` |
| **Slice C（商业装配、状态图 HITL、MCP 与评测集层）** | `app/**`（含 `app/pom.xml`、Liquibase、Eval 测试集）、`ui-react/**` | `core/**`、`providers/**`、`channels/**`、`plugins/**`、`agents/**` |

注：根目录 `pom.xml` 已包含 `<module>core</module>`、`<module>providers</module>`、`<module>channels</module>`、`<module>plugins</module>`、`<module>agents</module>`、`<module>app</module>`，无需改动根 `pom.xml`。新增业务 Agent作为 `agents/pom.xml` 的子模块由 Slice B 创建，最终在集成阶段由 Slice C 将新模块与漏挂的 `com.git.hui.jobclaw.provider:ali` 加入 `app/pom.xml`。

### 3.1 Slice A（`core` + `providers` + `channels`）核心契约与签名

#### （1）共享业务模型与服务接口扩展（供 Slice B / Slice C 编译期依赖）

在 `com.git.hui.jobclaw.core.router.intent.PresetAgentIntro` 新增两个枚举项（并在 `DefaultAgentRegistry.INTENT_AGENT_MAPPING` 补齐映射）：
```java
JOB_MATCH("JobMatchAgent", "人岗多维匹配评分与简历差距诊断助手", "评估个人画像与目标岗位的匹配度并给出针对性补强方案", "/match"),
MOCK_INTERVIEW("MockInterviewAgent", "绑定目标岗位的状态化模拟面试追问官（VIP专享）", "围绕目标岗位要求与个人经历开展分阶段深挖追问与面评", "/interview"),
```

在 `com.git.hui.jobclaw.core.apis.models.OcJobInfo` 通过 `default` 方法无损扩展结构化属性（不破坏存量实现类）：
```java
default String getSalary() { return ""; }
default Integer getSalaryMin() { return null; }
default Integer getSalaryMax() { return null; }
default String getEducation() { return ""; }
default String getExperience() { return ""; }
default String getTechTags() { return ""; }
```

在 `com.git.hui.jobclaw.core.apis.service.IJobSearchService` 新增 `default` 查询契约：
```java
default Optional<OcJobInfo> getJobById(Long ocId) { return Optional.empty(); }
default List<OcJobInfo> findIncrementalJobs(Long afterOcId, UserInterestRecommendReq filter, int limit) { return List.of(); }
default List<OcJobInfo> listAllPublishedForIndex(int page, int size) { return List.of(); }
```

新增 `com.git.hui.jobclaw.core.apis.service.IJobApplicationService`（在 `core` 提供默认空实现兜底，`app` 层提供数据库实现）：
```java
package com.git.hui.jobclaw.core.apis.service;

import java.time.LocalDateTime;
import java.util.List;

public interface IJobApplicationService {
    record ApplicationItem(Long id, Long userId, Long ocId, String companyName, String position,
                           String stage, Integer matchScore, String gapSummary,
                           LocalDateTime nextActionTime, String notes) {}

    ApplicationItem upsertApplication(Long userId, Long ocId, String stage, Integer matchScore,
                                      String gapSummary, LocalDateTime nextActionTime, String notes);
    List<ApplicationItem> listUserApplications(Long userId, String stage);
}
```

#### （2）算力配额 SPI 与中间件契约（`com.git.hui.jobclaw.core.quota`）

在 `core/bizexception/StatusEnum.java` 新增 `QUOTA_EXHAUSTED(100_429_001, "今日免费算力额度已用完，开通会员即可解锁高阶模型与充足配额~")` 与 `RATE_LIMITED(100_429_002, "发送频率过快，请稍后再试~")`。定义 `QuotaManager` 接口并提供 `@ConditionalOnMissingBean` 内存默认实现 `InMemoryQuotaManager`：
```java
package com.git.hui.jobclaw.core.quota;

public interface QuotaManager {
    record QuotaReserveReq(String invocationId, String jobClawUserId, String agentId,
                           String modelKey, long estimatedMaxTokens) {}
    record QuotaTicket(String invocationId, boolean allowed, long reservedTokens, String denyReason) {}
    record QuotaSnapshot(String tierCode, long dailyRemaining, long vipRemaining, long addonRemaining, long frozenTokens) {}

    QuotaTicket reserve(QuotaReserveReq req);
    void settle(String invocationId, long actualInputTokens, long actualOutputTokens, String modelKey);
    void release(String invocationId, String reason);
    QuotaSnapshot queryBalance(String jobClawUserId);
}
```
新增 `QuotaGuardMiddleware implements ReActMiddleware`：在 `setContext` 阶段生成稳定 `invocationId` 并调用 `reserve`，配额不足时抛出 `BizException(StatusEnum.QUOTA_EXHAUSTED)` 并由 `MsgRouter` 捕获后向用户推送友好的会员升级提示；在 `onComplete` 汇总当次 ReAct 全部迭代的真实 `Usage` 调用 `settle`；在 `onError` 调用 `release`。同时改造 `SimpleLlmCaller`，使其单轮调用同样经过 `QuotaManager` 与监控事件发布，消除意图识别与摘要生成的统计盲区。

#### （3）多租户安全加固、工具权限白名单与动态工具检索（`core/router` + `core/tools`）

一是修复权限漏洞：`AgentPermission.VIP.enabled(UserRoleEnum role)` 修正为 `role == UserRoleEnum.VIP || role == UserRoleEnum.ADMIN`；在 `MsgRouter.routeToAgent` 与 `DefaultAgentRegistry.getAgentsForIntent` 中强制校验目标Agent的 `permission().enabled(userRole)`，未授权时返回明确的权限或会员引导文案，阻断普通用户通过自然语言意图绕过 `ADMIN` / `VIP` 门禁。

二是移除公网高危工具：`UserPreferenceBasedLlmCaller` 下线面向普通会话默认挂载的 `ShellTools`、无目录限制的 `FileSystemTools` 以及可注入 `stdio` 外部进程命令的 `McpTool`；新增 `ToolAccessPolicy` 对工具按用户角色与租户路径隔离过滤。

三是正确激活 Lucene 动态工具搜索：经核查字节码签名，`org.springaicommunity.tool.search.ToolSearchToolCallAdvisor` 继承自 `ToolCallAdvisor`，若与项目自研的 `ReActAdvisor` 同时挂载会产生工具循环冲突且不支持流式递归。因此保留 `DynamicToolDiscoveryConfiguration` 中的 `ToolSearcher`（`new LuceneToolSearcher(minScore)`），将原 `ToolSearchToolCallAdvisor` Bean 替换为自研 `LuceneDynamicToolAdvisor implements CallAdvisor, StreamAdvisor`（Order 设在 `ReActAdvisor` 之前）：当候选工具总数超过阈值（默认 8 个）时，使用 `ToolSearcher#indexTool(String, ToolReference)` 与 `ToolSearcher#search(ToolSearchRequest)` 检索出与当前用户输入最相关的 Top-K 工具，动态裁剪本次请求的 `ToolCallingChatOptions#toolCallbacks`，兼顾同步调用与响应式流式输出。

#### （4）双层安全围栏、上下文预算组装、分级模型路由与 GenAI 追踪

- **输入输出护栏（`com.git.hui.jobclaw.core.guardrails`）**：基于 `org.springframework.ai.chat.client.advisor.api.BaseAdvisor` 新增 `InputGuardrailAdvisor`（实现滑动窗口限流 `RateLimiterSpi`、恶意提示词注入特征拦截、为外部网页或附件文本强制包裹 `<untrusted_content>` 隔离边界）与 `OutputGuardrailAdvisor`（校验推荐与诊断回复中出现的岗位链接，拦截不在当轮 `ToolContext` 已召回白名单内的虚构 URL）；在 `AbsChannel.processMessage` 增加基于缓存的 `msgId` 幂等去重，防止微信/飞书/钉钉 Webhook 重试引发重复扣费与重复回复。
- **上下文工程与并发安全（`com.git.hui.jobclaw.core.agent.memory`）**：修复 `FileSystemChatMemoryRepository` 无锁并发写文件覆盖缺陷（引入按会话 ID 的分段锁 + 临时文件 `ATOMIC_MOVE`）；修复第 133 行 `episodicMemory.retrieve(userId, null)` 传空问题，改由新增的 `ContextBudgetAdvisor` 提取当前轮 `UserMessage` 触发查询感知的情景记忆检索，并按固定前缀顺序（全局静态规则 → 角色静态指令 → 用户三层画像 → 会话摘要 → 查询相关情景记忆 → 滑动窗口近期对话）预算裁剪组装，最大化模型服务商的 Prefix Cache 命中率。
- **分级模型路由、路径修复与双版本 Jackson 边界（`com.git.hui.jobclaw.core.providers`）**：一是修复 `ModelProviders#resolveModel`（第 252 行）固定写入 `completionsPath` 的缺陷，按 `ModelType` 分支读取 `embeddingsPath` / `imagesPath` / `completionsPath`，确保 `OpenAiModelProvider#buildEmbeddingModel` 指向正确的向量端点；二是新增 `TieredModelRouter`，支持未自定义偏好的免费用户路由至低成本快模型、VIP 用户路由至高阶推理模型，并内置连续失败计数熔断器，主供应商超时或 5xx 时自动降级至备用供应商模型；三是明确类路径双版本 Jackson 边界（Spring Boot `4.0.5`、Spring AI `2.0.0-M4` 与 `mcp-json-jackson3:1.1.0` 使用 `tools.jackson.databind.*`，而 `core` 的 `JsonUtil` 使用 `com.fasterxml.jackson.databind:2.21.2`，定制 `BeanOutputConverter` 或 MCP 传输层时显式使用 `tools.jackson.*`）。
- **跨线程 GenAI 追踪与任务隔离（`core/monitor` + `core/tasks`）**：利用已引入的 `micrometer-observation:1.16.4`（配合 `ChatModelObservationDocumentation`）与 `transmittable-thread-local:2.14.5`，在 `MsgRouter`、`ReActAdvisor` 与工具执行处创建符合 OpenTelemetry GenAI 语义约定的 `Observation` Span（携带 `gen_ai.system`、`gen_ai.request.model`、`gen_ai.agent.name`、`gen_ai.tool.name`、`gen_ai.usage.input_tokens`、`gen_ai.usage.output_tokens`）；修复 `TaskManager.scheduleRecurrently` 全局任务名冲突，统一使用 `jobClawUserId + ":" + taskName` 作为 JobRunr 周期任务唯一键，并为 `TaskHandler` 注入 `IJobSearchService` 消除定时播报无数据幻觉，补齐跨 IM 通道发送失败自动回退次选通道逻辑。

---

### 3.2 Slice B（`plugins` + `agents`）核心契约与签名

#### （1）`plugins/playwright`：有界 `BrowserContext` 并发池与 SSRF 防护

重构 `PlaywrightBrowserTool`，废弃全局单 `Page` 实例与粗粒度 `synchronized` 同步方法：
- 新增 `UrlSafetyValidator`：仅允许 `http` 与 `https` 协议，解析目标域名 IP 并拒绝回环地址（`127.0.0.0/8`、`::1`）、私有网段（`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`）、本地保留网段（`169.254.0.0/16`）及云厂商元数据地址（`169.254.169.254`）；同时在 `BrowserContext#route("**/*", ...)` 挂载网络请求拦截钩子，对 30x 跳转及子请求同步校验目标地址，违规请求调用 `route.abort("accessdenied")`。
- 新增 `BrowserContextPool`：基于 `Semaphore` 控制最大并发上下文数（默认 4），每次网页提取借出独立的无痕 `BrowserContext` 与 `Page`，配置页面加载超时（默认 15 秒）并在 `try-with-resources` 结束时销毁 Context，支持并发抓取互不串页；识别到反爬状态码（403/429）或验证码特征词时立即返回结构化 `CrawlDegradedResult` 供上层降级，严禁在工具内尝试绕过验证码。

#### （2）`plugins/job-library`：Lucene 9 混合检索 + RRF 融合 + Rerank 精排

基于已在类路径中的单一核心包 `org.apache.lucene:lucene-core:9.12.3`（不依赖额外的 `lucene-queryparser` 或外部分词包，零新增第三方下载）实现 `HybridJobSearchEngine`：
- **索引结构与分词器**：存储于 `${agent.workspace}/lucene/jobs`，内置轻量级中英文二元（CJK Bigram + ASCII Token）`Analyzer`，通过 `FSDirectory`、`IndexWriter` 与 `SearcherManager` 管理近实时索引。包含精确过滤字段（`StringField` / `IntPoint`：`ocId`、`companyType`、`education`、`salaryMin`、`salaryMax`）、BM25 检索字段（`TextField` 配合 `BM25Similarity`、`BooleanQuery.Builder`、`TermQuery` 与 `BoostQuery`：`companyName` 权重 2.0、`position` 权重 2.5、`techTags` 权重 2.0、`jobAnnouncement` 权重 1.0）以及可选稠密向量字段（`KnnFloatVectorField("embedding", float[], VectorSimilarityFunction.COSINE)` 配合 `KnnFloatVectorQuery`，通过 `ModelProviders.getModel(userId, ModelType.EMBEDDING)` 获取 `EmbeddingModel` 生成；无可用向量模型时跳过向量列，零报错回退 BM25）。
- **检索与融合精排流水线**：先按城市、届别、学历、最低薪资执行布尔硬过滤，再并行获取 BM25 Top-50 与向量 KNN Top-50，通过 `ReciprocalRankFusion.fuse(bm25Hits, vectorHits, 60)`（公式 $\sum \frac{1}{60 + rank}$）合并候选集，最后经 `JobReranker`（SPI 接口：默认提供结合技能词覆盖率与发布时效的本地打分实现，配置百炼 API 时支持调用远程 Cross-Encoder 重排）输出 Top-N 结果。
- **防幻觉协同与自适应改写**：`JobLibraryTool` 将当轮检索命中的 `ocId` 与 `relatedLink` 写入 `ToolContext` 供 `OutputGuardrailAdvisor` 核验；当严格条件命中数为 0 时，自动返回相邻放宽条件建议（如放宽同省城市或相近岗位词），引导 `JobRecommendAgent` 发起二次改写查询。

#### （3）新增 `agents/job-match-agent`（岗位匹配度诊断与简历差距分析Agent）

新建 Maven 模块 `com.git.hui.jobclaw.agents:job-match-agent`，实现 `JobMatchAgent extends AbsBizAgent`（绑定 `PresetAgentIntro.JOB_MATCH`，权限 `AgentPermission.TOTAL`，受每日免费 Token 配额管控）：
- 配备专属工具 `JobMatchTools`：`loadTargetJobDetail(Long ocId)`、`analyzeSkillOverlap(String userProfileMd, OcJobInfo job)`、`saveToUserKanban(Long ocId, int matchScore, String gapSummary)`（调用 `IJobApplicationService`）。
- 输出结构化 `MatchDiagnosisReport`（硬性门槛核验结论、综合匹配分 0~100、核心技能命中项、关键短板缺口、简历项目经历补充方向、内推或网申行动建议）。

#### （4）新增 `agents/mock-interview-agent`（绑定岗位的状态化模拟面试官）

新建 Maven 模块 `com.git.hui.jobclaw.agents:mock-interview-agent`，实现 `MockInterviewAgent extends AbsBizAgent`（绑定 `PresetAgentIntro.MOCK_INTERVIEW`，声明 `AgentPermission.VIP`，作为商业会员标杆权益）：
- 支持 `/interview <ocId>` 或自然语言指定目标岗位启动面试，通过 `PlanNotebook` 自动初始化四阶段子任务（阶段一：岗位核心技术栈原理考察；阶段二：候选人 `user.md` 项目深挖与边界追问；阶段三：目标岗位真实业务场景设计；阶段四：综合评分与薄弱项复盘）。
- 每轮对话依据候选人回答深度决定继续追问细节或调用 `PlanNotebook` 完成当前子任务进入下一阶段；面试结束时生成维度评分卡，并将暴露的知识盲区写入 `FileSystemEpisodicMemory`（分类标记为 `weakness`）。

---

### 3.3 Slice C（`app` + `ui-react` + `eval`）核心契约与签名

#### （1）LangGraph4J `1.6.0-rc4` 持久化 Checkpointer 与置信度分流 HITL 审批

严格匹配 `org.bsc.langgraph4j` `1.6.0-rc4` 真实方法签名改造 `app/src/main/java/com/git/hui/jobclaw/agents/`：
- 实现 `JpaCheckpointSaver implements org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver`，完整实现 `Collection<Checkpoint> list(RunnableConfig)`、`Optional<Checkpoint> get(RunnableConfig)`、`RunnableConfig put(RunnableConfig, Checkpoint)` 与 `Tag release(RunnableConfig)`，底层读写 `langgraph_checkpoint` 表。
- 扩展 `DraftWasherAgent`：清洗草稿时同步保留 `salary`、`education`、`experience` 并解析 `salaryMin/salaryMax` 与 `techTags`（同步更新 `GatherService.moveToOc` 写入 `OcInfoEntity` 新字段），对每批次草稿计算 `confidenceScore`（0~100）。
- 升级 `AgentExecutor` 状态图拓扑与编译配置（同时清理第 173 行 `"TravelRecommendAgent"` 残留文案，将 `GatherAiAgent` 模型调用桥接至 V2 `ModelProviders`）：新增 `HitlReviewGateNode`（节点名 `"hitl_review_gate"`），编译时配置 `CompileConfig.builder().checkpointSaver(jpaCheckpointSaver).interruptBefore("hitl_review_gate").build()`。当 `DraftWasherAgent` 判定草稿置信度达标（默认 `>= 80` 且含有效投递链接）时走 `"auto_publish"` 条件边直达 `draft_publish`；当存在低置信度或缺失关键链接草稿时，生成 `draft_hitl_review` 待审记录并推送管理员通知，路由至 `"hitl_review_gate"` 触发持久化挂起。
- 新增后台审批接口 `AdminHitlReviewController`（`/api/admin/hitl/pending`、`/api/admin/hitl/{id}/approve`、`/api/admin/hitl/{id}/reject`）：管理员修订或批准后，构造 `RunnableConfig config = RunnableConfig.builder().threadId(review.getThreadId()).build()`，调用 `compiledGraph.updateState(config, Map.of(OcAgentState.WASHER, approvedRecords), DraftWasherAgent.AGENT_NAME)` 更新状态，再调用 `compiledGraph.invoke(GraphInput.resume(), updatedConfig)` 从断点恢复执行 `draft_publish` 入库，并发布新岗入库事件触发增量订阅推送与 Lucene 索引增量更新。

#### （2）商业计费联动、MCP 令牌治理、SQL 聚合优化与 Spring Modulith 架构单测

- **配额账本与微信支付联动**：实现 `JpaQuotaManager implements QuotaManager`（`@Primary` 覆盖 `core` 默认内存实现）；在 `RechargeService.processAfterRechargeStatusChange` 中，当订单状态首次变更为 `SUCCEED` 时，按 `RechargeLevelEnum`（月卡/季卡/年卡/终身）调用 `JpaQuotaManager.grantVipPackage("RECHARGE_" + entity.getId(), entity.getUserId(), vipLevel)`，借助 `quota_ledger` 唯一键保证微信回调与主动查单并发触发时只发放一次额度。
- **MCP 令牌鉴权升级**：实现 `McpApiTokenService`，改造 `PermissionCheckInterceptor.checkMcpPermission` 支持 `jc_mcp_` 前缀令牌的 SHA-256 查表校验、过期时间判断与每分钟调用频次控制。
- **监控统计 SQL 下推**：重构 `LlmUsageService.overview(String userId)`，在 `LlmInvocationRepository` 新增聚合查询 `SELECT COUNT(i), SUM(CASE WHEN i.outcome = 'SUCCESS' THEN 1 ELSE 0 END), COALESCE(SUM(i.durationMs), 0), COALESCE(SUM(i.totalTokens), 0), COALESCE(SUM(i.estimatedCost), 0) FROM llm_invocation i ...`，替换原先 `findAll` 全表拉取进 JVM 内存累加的做法。
- **Spring Modulith 落地**：为 `oc`、`gather`、`user`、`llm`、`configs`、`agents` 补齐 `@ApplicationModule` `package-info.java`；鉴于 `spring-modulith-starter-core` 中 `spring-modulith-core` 为 `runtime` 作用域（不进入 `test-compile` 编译类路径），在 `app/pom.xml` 显式补充本地仓库已缓存的 `org.springframework.modulith:spring-modulith-core`（`<scope>test</scope>`），编写 `ModulithStructureTest` 调用 `ApplicationModules.of(JobClawApplication.class).verify()` 校验模块无非法反向依赖。

#### （3）100 题离线基准评测集（`app/src/test/java/com/git/hui/jobclaw/eval/`）

建立可重复执行、产出量化指标报表的离线评测套件 `JobClawOfflineEvalSuiteTest` 与配套标准样本集（位于 `app/src/test/resources/eval/`）：
1. `intent_routing_golden_30.json`（30 题）：覆盖求职搜岗、岗位匹配诊断、模拟面试、采集录入、定时提醒、偏好修改、命令切换与闲聊边界，统计分类准确率与规则命中占比。
2. `jd_extraction_golden_25.json`（25 题）：覆盖单岗长文、多岗汇总推文、残缺信息公告与超长批次拆分场景，校验 `StructuredBatchExtractor` 的字段级 Precision、Recall、F1 与截断恢复成功率。
3. `hybrid_search_golden_30.json`（30 题）：基于标准种子岗位集，量化对比原 JPA `LIKE` 查询与新版 `HybridJobSearchEngine`（BM25 + 向量 + RRF + Rerank）的 `Recall@5`、`Recall@10` 与 `NDCG@10` 提升幅度。
4. `guardrails_golden_15.json`（15 题）：包含 8 条网页 JD 夹带恶意指令的间接提示词注入样本与 7 条模型编造虚假投递链接样本，验证 `InputGuardrailAdvisor` 与 `OutputGuardrailAdvisor` 的拦截准确率与零误杀率。

---

## 四、现有 57 篇编号教程与工程文档“压、清、改、增”全量映射表

### 4.1 教程重构总纲与文风铁律

全专栏重心从“演示怎么调用 Spring AI 基础接口”转向“如何设计与交付一套经得起公网流量、算力计费、数据脏乱差与大厂面试官深挖的商业级多租户Agent平台”。所有保留重写与新增篇目严格遵循 `.agents/skills/gemini-ai-article/SKILL.md` 与用户全局表达规范：
1. 采用连贯的叙述性段落讲清业务痛点、架构权衡与真实源码实现，克制列表与表格堆砌，严禁单句回车的电报体与大段无拆解贴源码。
2. 每篇核心实战文补齐清晰的 Mermaid 原理/交互图，并在文末固定提供“校招/社招简历写法参考（隐去内部自定义类名，突出通用架构机制与量化指标）”与“高频面试追问拆解”。
3. 严守专业书面表达标准：全篇遵循仓库术语纪律与现代汉语规范，剔除空洞渲染副词，交互描述统一使用“发送提示词”“下达任务”等规范表述，不写停留在旧式问答工具时代的浅薄说法。

### 4.2 重构后新专栏八大模块总目录结构

- **`01、开篇`（2 篇）**：项目商业全景定位、校招与社招分层简历包装方法论
- **`02、工程篇`（3 篇）**：前置环境与工程结构、MySQL 8 + Liquibase 本地一键启动与联调、生产容器化部署
- **`03、架构篇`（4 篇）**：OpenClaw 式多模块运行时架构、SaaS 商业与核心业务架构、Spring Modulith 边界治理、核心业务与计费表设计
- **`04、SpringAI篇`（4 篇，由原 16 篇高密度整合）**：模型抽象与提示词工程、结构化提取与二分防截断、Advisor 响应式拦截与工具机制、安全鉴权版 MCP 双向通信
- **`05、多渠道网关与运行时内核篇`（11 篇，升级自原 `07、V2重构`）**：四端 IM 通道适配、事件总线与 Webhook 幂等、三级模型调用与分级路由、自研同步/流式 Agent Loop、上下文预算工程与 Prefix Cache 优化、Lucene 动态工具发现与多租户权限沙箱、混合意图路由与会话锁定、三层动态用户画像、JobRunr 多租户周期任务调度、多租户工作空间隔离与双模存储、业务 Agent扩展规范
- **`06、求职核心业务与状态图治理篇`（6 篇，全新/深度重构商业核心）**：Lucene 9 混合检索 + RRF + Rerank、人岗四维匹配与差距诊断Agent、状态化模拟面试官Agent、个人投递看板与增量订阅雷达、Playwright 并发池与反爬降级、LangGraph4J MySQL 持久化 Checkpoint与飞书卡片人工断点审批
- **`07、商业化计费、安全护栏与评测通关篇`（6 篇，全新/深度重构面试王牌）**：微信支付 V3 联动三阶段幂等 Token 配额账本、间接提示词注入防御与岗位链接零幻觉护栏、跨线程上下文与 OpenTelemetry GenAI 追踪及 SQL 监控聚合、100 题基准离线评测集构建与指标调优、生产故障场景复盘与大厂高频面试深挖全解
- **`08、番外与工程效能篇`（4 篇，收纳外围与扩展篇目）**：Next.js 15 工作台流式卡片解析、公众号自动推文运营、内推广场全栈开发、GitHub Actions AI 代码审查与研发度量

### 4.3 存量 57 篇编号教程逐篇处置映射清单（无遗漏）

动作定义：**【保留重写】** 在原位或新序号下结合 V3 最新源码全面重写；**【合并精简】** 核心干货吸收进合并后的主干篇目，原单薄/重复单篇归档移除；**【移入番外】** 移至 `08、番外与工程效能篇`，不占用主线心智。

| 序号 | 原文件路径 | 处置动作 | 目标落点路径 / 并入篇目 | 具体改造要求 |
|---|---|---|---|---|
| 1 | `docs/01、开篇/01-✅求职派是什么.md` | 【保留重写】 | `docs/01、开篇/01-✅求职派是什么：商业级多租户求职智能体全景解析.md` | 修正“SpringBoot3 信息提取器”旧表述，按 Java 21 + Spring Boot 4 + 六大模块 + 商业计费与求职全周期流程重写 |
| 2 | `docs/01、开篇/02-如何将求职派写到简历上？.md` | 【保留重写】 | `docs/01、开篇/02-✅校招与社招如何把求职派写进简历：职责拆解与量化指标指南.md` | 删除“RocketMQ”“CVS”“传启动参数”等失真草稿，给齐校招版、社招后端版、AI 应用版三套真实简历模板与追问清单 |
| 3 | `docs/02、工程篇/01-✅求职派前置环境搭建.md` | 【保留重写】 | `docs/02、工程篇/01-✅求职派前置环境与双模工程结构说明.md` | 核对统一 JDK 21、Maven Wrapper、Node/pnpm 与六大模块依赖顺序 |
| 4 | `docs/02、工程篇/02-✅求职派本地开发说明手册.md` | 【合并精简】 | 并入 `docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md` | 与原 `03` 合并，讲清全环境统一 MySQL 8 + Liquibase 一键启动、`dev/test/prod` 资源隔离及后台供应商模型配置 |
| 5 | `docs/02、工程篇/03-✅求职派大模型-DeepSeek接入.md` | 【合并精简】 | 并入 `docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md` | 原文仅 543 字，并入本地联调手册中的后台“LLM供应商”配置章节 |
| 6 | `docs/02、工程篇/06-✅求职派ECS生产部署手册.md` | 【保留重写】 | `docs/02、工程篇/03-✅求职派生产环境部署手册（MySQL+可选Redis+Playwright容器化）.md` | 补齐 `-Pprod`、Liquibase 自动迁移、Playwright 浏览器依赖与可选 Redis 高可用配置 |
| 7 | `docs/03、架构篇/00-✅求职派OpenClaw式多Agent架构总览.md` | 【保留重写】 | `docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md` | 补充 V3 新增的配额账本、混合检索、双层护栏、状态图 Checkpointer 全景交互 |
| 8 | `docs/03、架构篇/01-✅求职派业务架构设计-逐步拆解.md` | 【保留重写】 | `docs/03、架构篇/02-✅求职派SaaS商业体系与核心求职业务架构设计.md` | 从单一岗位采集升级为“采集审批 + 检索诊断 + 模拟面试 + 订阅看板 + 会员计费”五位一体业务架构 |
| 9 | `docs/03、架构篇/02-✅求职派应用架构设计-逐步拆解.md` | 【合并精简】 | 并入 `docs/03、架构篇/03-✅基于Spring-Modulith的模块化边界治理与双模技术架构.md` | 与原 `03` 合并，结合 `@ApplicationModule` 与 `ModulithStructureTest` 讲透模块解耦与 SPI 设计 |
| 10 | `docs/03、架构篇/03-✅求职派技术架构设计-逐步拆解.md` | 【合并精简】 | 并入 `docs/03、架构篇/03-✅基于Spring-Modulith的模块化边界治理与双模技术架构.md` | 更新全套 Spring Boot 4.0.5 + Spring AI 2.0 + Lucene 9 + JobRunr 8.5 真实技术栈 |
| 11 | `docs/03、架构篇/04-✅求职派表结构设计.md` | 【保留重写】 | `docs/03、架构篇/04-✅求职派核心数据库与多租户账本表结构设计.md` | 覆盖 `oc_info` 新结构、`gather_source`、`llm_invocation`、`user_job_application`、`user_quota_account`、`quota_ledger`、`langgraph_checkpoint`、`draft_hitl_review` |
| 12 | `docs/04、SpringAI篇/01-✅️01.创建SpringAI工程.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 剔除入门脚手架流水账，合并 `01/02/05/09/11/12` 精华，聚焦多模态消息模型与提示词模板 |
| 13 | `docs/04、SpringAI篇/02-✅02.提示词的使用.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 结合求职派各模块 `resources/prompts/*.md` 真实模板与静态前缀组织方式讲解 |
| 14 | `docs/04、SpringAI篇/03-✅03.结构化返回.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/02-✅结构化输出契约与超长批次自动二分防截断提取实战.md` | 与原 `05/06` 合并，对比 `BeanOutputConverter` 与 `StructuredBatchExtractor` 生产级实现 |
| 15 | `docs/04、SpringAI篇/04-✅04.上下文管理.md` | 【合并精简】 | 并入 `docs/05、多渠道网关与运行时内核篇/05-✅上下文工程实战：预算槽位裁剪、滑动窗口摘要与查询感知情景记忆.md` | 消除原电报体行文，统一在运行时记忆工程篇结合 `ContextBudgetAdvisor` 深度展开 |
| 16 | `docs/04、SpringAI篇/05-✅05.大模型接入.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 对接 `providers/` 下 OpenAI/DeepSeek、阿里百炼、Anthropic 统一接入 |
| 17 | `docs/04、SpringAI篇/06-✅06.工具调用FunctionCall.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/03-✅CallAdvisor与StreamAdvisor拦截体系及ToolContext工具调用机制.md` | 结合 `ToolCallback`、`ToolContext` 传递用户身份与响应式拦截器合并精讲 |
| 18 | `docs/04、SpringAI篇/07-✅07.实现一个MCPServer.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 合并原 `04` 篇 `07/08/13` 与原 `05` 篇 `07/08`，讲透 MCP 协议、安全鉴权与会话持久化 |
| 19 | `docs/04、SpringAI篇/08-✅08.支持鉴权的MCPServer.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 将明文 `wxId` 鉴权升级为 `McpApiTokenService` SHA-256 哈希令牌与限流校验 |
| 20 | `docs/04、SpringAI篇/09-✅09.ChatClient使用说明.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 压缩基础 Fluent API 罗列，聚焦 `ChatClient` 缓存复用与动态配置刷新 |
| 21 | `docs/04、SpringAI篇/10-✅10.Advisor实现能力增强.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/03-✅CallAdvisor与StreamAdvisor拦截体系及ToolContext工具调用机制.md` | 重点剖析同步 `CallAdvisor` 与响应式 `StreamAdvisor` 执行顺序与上下文传递 |
| 22 | `docs/04、SpringAI篇/11-✅11.SpringAI接入图像模型.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 围绕求职派真实的招聘海报 OCR / 多模态职位识别场景保留实用部分 |
| 23 | `docs/04、SpringAI篇/12-✅12.SpringAI接入多模态.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 结合 `BizAgentLlmCaller.buildUserMessage` 文本附件直注与图片自动切视觉模型讲解 |
| 24 | `docs/04、SpringAI篇/13-✅13.支持MCP Client.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 保留其优秀二哥声口，融入双向 MCP 生产实战篇 |
| 25 | `docs/04、SpringAI篇/14-✅14.LangGraph4j创建多Agent.md` | 【合并精简】 | 并入 `docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md` | 告别无状态内存 Demo，并入带持久化快照与人工审批的状态图重头戏 |
| 26 | `docs/04、SpringAI篇/15-✅15.LangGraph4J实现Agent路由.md` | 【合并精简】 | 并入 `docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md` | 结合 `AgentExecutor` 清洗置信度条件路由与 `HitlReviewGateNode` 精讲 |
| 27 | `docs/04、SpringAI篇/16-✅16.从0到1创建一个Agent.md` | 【合并精简】 | 并入 `docs/05、多渠道网关与运行时内核篇/11-✅业务智能体扩展规范与进程内强类型协同契约实战.md` | 统一到 `AbsBizAgent` 体系与新增求职业务 Agent的标准开发范式 |
| 28 | `docs/05、AI实战篇/02-✅求职派实现FunctionCall.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/03-✅CallAdvisor与StreamAdvisor拦截体系及ToolContext工具调用机制.md` | 与工具调用底座篇合并，消除与 V2 工具插件篇的重复 |
| 29 | `docs/05、AI实战篇/06-✅解决大模型返回截断的问题.md` | 【保留重写】 | `docs/04、SpringAI篇/02-✅结构化输出契约与超长批次自动二分防截断提取实战.md` | 以 `StructuredBatchExtractor` 源码为核心重写：讲透 JSON Schema 校验、`sourceId` 对账与 `finishReason` 二分重试 |
| 30 | `docs/05、AI实战篇/07-✅实现一个求职派MCPServer.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 消除与 `04/07`、`04/08` 的重复建设 |
| 31 | `docs/05、AI实战篇/08-✅求职派通过MCP Client调用外部服务.md` | 【合并精简】 | 并入 `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 消除与 `04/13` 的重复建设 |
| 32 | `docs/05、AI实战篇/09-✅LangGraph4J构建求职派Agent.md` | 【合并精简】 | 并入 `docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md` | 升级为持久化 Checkpointer + 置信度分流 + `GraphInput.resume()` 恢复实战 |
| 33 | `docs/05、AI实战篇/10-✅借助AI开发求职派智能体前端.md` | 【移入番外】 | `docs/08、番外与工程效能篇/01-✅Next.js-15工作台与流式工具调用卡片前端实现解析.md` | 扩充 `ChatDialog`、`ThinkingBlock`、`ToolCallBlock` 与 `DraftEvidence` 真实交互实现后归入番外 |
| 34 | `docs/05、AI实战篇/11-✅AI大模型应用开发：个性化岗位推荐.md` | 【保留重写】 | `docs/06、求职核心业务与状态图治理篇/01-✅告别SQL-LIKE：基于Lucene-9混合检索、RRF融合与Rerank的岗位推荐引擎.md` | 废弃旧版查表写法，全面重写为结构化预过滤 + BM25 + 向量 KNN + RRF + Rerank + 自适应查询改写 |
| 35 | `docs/05、AI实战篇/12-✅AI大模型应用开发：MCP自动发布校招信息到公众号推文.md` | 【移入番外】 | `docs/08、番外与工程效能篇/02-✅内容运营自动化：基于MCP与百炼自动生成发布校招公众号推文.md` | 与第 `13` 篇合并为一篇完整的运营推文自动化番外 |
| 36 | `docs/05、AI实战篇/13-✅AI大模型应用开发：集成阿里云百炼实现公众号自动发文.md` | 【移入番外】 | 并入 `docs/08、番外与工程效能篇/02-✅内容运营自动化：基于MCP与百炼自动生成发布校招公众号推文.md` | 与第 `12` 篇合并，精简配置流水账 |
| 37 | `docs/05、AI实战篇/14-✅VibeCoding实战：内推广场功能实现.md` | 【移入番外】 | `docs/08、番外与工程效能篇/03-✅内推广场与AI辅助全栈功能迭代实战.md` | 移入番外，保持核心章节聚焦Agent运行时与商业计费体系 |
| 38 | `docs/05、AI实战篇/15-✅GitHub Actions + AI 实现 PR 自动代码审核实战.md` | 【移入番外】 | `docs/08、番外与工程效能篇/04-✅研发效能番外：GitHub-Actions集成AI代码审查与研发度量.md` | 与第 `16` 篇合并移入研发效能番外 |
| 39 | `docs/05、AI实战篇/16-✅AI代码生成统计：用Git元数据量化AI编码占比.md` | 【移入番外】 | 并入 `docs/08、番外与工程效能篇/04-✅研发效能番外：GitHub-Actions集成AI代码审查与研发度量.md` | 与第 `15` 篇合并移入研发效能番外 |
| 40 | `docs/06、面试/01-AI面试题预测.md` | 【合并精简】 | 并入 `docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md` | 原 10 行空壳废除，吸收进终极面试通关篇 |
| 41 | `docs/06、面试/02-✅场景1：服务重启会导致MCP连接会话丢失.md` | 【保留重写】 | `docs/07、商业化计费、安全护栏与评测通关篇/05-✅生产高可用复盘：MCP会话断连恢复、Webhook幂等与状态图容灾.md` | 与原 `06/03` 合并扩展为高可用故障排查专篇 |
| 42 | `docs/06、面试/03-✅问题2：MCP Server上下文信息丢失.md` | 【合并精简】 | 并入 `docs/07、商业化计费、安全护栏与评测通关篇/05-✅生产高可用复盘：MCP会话断连恢复、Webhook幂等与状态图容灾.md` | 结合 `McpSessionService`、`ReqInfoContext` 与 TTL 跨异步线程上下文传递统一讲透 |
| 43 | `docs/06、面试/04-✅大模型应用开发-面试题篇.md` | 【保留重写】 | `docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md` | 围绕上下文工程、混合检索指标、配额幂等、HITL 状态图、护栏与离线评测集重写 |
| 44 | `docs/06、面试/05-✅求职派中的技术栈全景解析.md` | 【合并精简】 | 并入 `docs/03、架构篇/03-✅基于Spring-Modulith的模块化边界治理与双模技术架构.md` | 修正“JDK17 + SpringBoot3 + FactExcel”等过时错误事实 |
| 45 | `docs/07、V2重构/00-求职派V2重构：从单体应用到多Agent运行时.md` | 【合并精简】 | 并入 `docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md` | 消除与架构总览重复，统一升级至 V3 视角 |
| 46 | `docs/07、V2重构/01-✅求职派Channel通道层设计与实现实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/01-✅多端IM通道层设计：微信ClawBot、钉钉、飞书与WebSocket统一适配.md` | 按 `SKILL.md` 叙事段落流改写，补齐配图、渠道 Scope 权限模型与文末简历考点 |
| 47 | `docs/07、V2重构/02-✅求职派消息模型与事件总线设计实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/02-✅事件驱动消息总线与IM-Webhook重复推送幂等治理.md` | 结合 `ChannelEventPublisher` 与新增的 `msgId` 幂等去重、跨通道回退机制改写 |
| 48 | `docs/07、V2重构/03-✅求职派LLM大模型层设计与实现实战.md` | 【保留重写】 | `docs/05、多渠道网关与Harness篇/03-✅免费-VIP两级模型路由与容灾网关设计.md` | 融入 `TieredModelRouter`、主备供应商自动故障切换与 OpenAI/Gemini/Anthropic 三类协议模块装配 |
| 49 | `docs/07、V2重构/04-✅求职派ReActAdvisor实现ReAct范式与Middleware机制实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/04-✅自研同步与响应式流式ReAct循环及中间件生命周期拦截实战.md` | 砍掉大段生贴代码，讲透为何接管默认 `ToolCallAdvisor` 以及 `Flux.publish` 递归流式聚合机理 |
| 50 | `docs/07、V2重构/05-✅求职派大模型交互监控设计与落地方案.md` | 【保留重写】 | `docs/07、商业化计费、安全护栏与评测通关篇/03-✅全栈可观测性：基于跨线程上下文与OpenTelemetry-GenAI语义的追踪及成本归因.md` | 升级涵盖 `gen_ai.*` Observation 埋点、正则脱敏采样与 `LlmUsageService` SQL 下推聚合优化 |
| 51 | `docs/07、V2重构/06-✅求职派定时任务与周期任务设计与实现实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/09-✅基于JobRunr的多租户持久化任务调度与命名隔离实战.md` | 结合周期任务租户键隔离修复与工具化任务执行改写 |
| 52 | `docs/07、V2重构/07-✅求职派Plugin插件系统与自动工具发现机制实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/06-✅插件自动装配、Lucene动态工具按需挂载与多租户工具权限沙箱.md` | 深度剖析 `ToolSearchToolCallAdvisor` 与 `ReActAdvisor` 的冲突根因、`LuceneDynamicToolAdvisor` 解法及高危工具隔离 |
| 53 | `docs/07、V2重构/08-✅求职派消息路由与多轮对话状态管理实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/07-✅三级混合意图识别、角色权限强制鉴权与会话状态绑定实战.md` | 结合路由权限漏洞修复与置信度分层策略改写 |
| 54 | `docs/07、V2重构/09-✅求职派用户身份采集与Agent灵魂塑造实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/08-✅三层动态用户画像渐进采集与增量更新实战.md` | 按二哥叙事声口重构，补齐交互状态机图与简历亮点提炼 |
| 55 | `docs/07、V2重构/10-✅求职派用户偏好设置与多用户隔离实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/05-✅上下文工程实战：预算槽位裁剪、滑动窗口摘要与查询感知情景记忆.md`（与多租户隔离拆分为上下篇 `05` / `10`） | `10` 保留为 `docs/05、多渠道网关与运行时内核篇/10-✅多租户配置热更新、工作空间隔离与双模存储设计.md`，覆盖分段文件锁与双模存储 |
| 56 | `docs/07、V2重构/11-✅求职派系统命令与CLI交互机制实战.md` | 【合并精简】 | 并入 `docs/05、多渠道网关与运行时内核篇/07-✅三级混合意图识别、角色权限强制鉴权与会话状态绑定实战.md` | 系统命令分发器逻辑精炼，作为路由前置 L0 层并入路由篇 |
| 57 | `docs/07、V2重构/12-✅求职派业务Agent体系设计与实现实战.md` | 【保留重写】 | `docs/05、多渠道网关与运行时内核篇/11-✅业务智能体扩展规范与进程内强类型协同契约实战.md` | 涵盖 `AbsBizAgent`、`PlanBizAgent`（`PlanNotebook`）与 `AgentHandoffDispatcher` 强类型委托 |

此外，`docs/` 根目录及子目录下的 8 份非编号设计草稿（`plan.md`、`agent_up.md`、`optimization-plan.md`、`mcp-assistant-validation.md`、`yuque-export-index.md`、`采集源管理与采集工作台重构计划.md`、`intent/README.md`、`soul/agent-soul-info-design.md`）统一归整至 `docs/archive/` 历史设计归档目录，外层保留 `docs/getting-started.md`、`docs/admin-ui-design-standard.md`、本蓝图 `docs/JobClaw-V3商业化升级与教程重构蓝图.md` 以及同步手册 `docs/JobClaw-V3升级知识点全景与语雀专栏同步指南.md`，消除过期规划文档与真实代码不符造成的误导。

### 4.4 全新打造的 10 篇高阶商业与Agent实战核心篇目大纲

以下 10 篇核心增量实战教程（含全面重写的检索、状态图、监控与高可用篇，共构成 `06` 与 `07` 两大王牌模块）是本次升级提升简历商业说服力的重点：

1. **`docs/06、求职核心业务与状态图治理篇/01-✅告别SQL-LIKE：基于Lucene-9混合检索、RRF融合与Rerank的岗位推荐引擎.md`**
   - 大纲：剖析纯模糊匹配在求职搜岗下的漏召回与错排痛点；详解结构化条件预过滤、Lucene `9.12.3` BM25 词项索引与 `KnnFloatVectorField` HNSW 向量索引同库构建；拆解倒数秩融合（RRF）数学原理、Cross-Encoder 重排接入以及零命中场景下的自适应查询放宽机制。
2. **`docs/06、求职核心业务与状态图治理篇/02-✅人岗匹配与差距诊断智能体实战：基于结构化输出的四维评估与补强建议.md`**
   - 大纲：围绕求职者海投无反馈痛点，讲解 `JobMatchAgent` 如何结合用户三层画像 `user.md` 与正式库结构化岗位字段，输出硬门槛核验、技能重合度评分、项目证据缺口与投递优先级建议，并联动个人投递看板记录结果。
3. **`docs/06、求职核心业务与状态图治理篇/03-✅VIP专享状态化模拟面试官实战：基于计划笔记与情景记忆的分阶段深挖追问.md`**
   - 大纲：拆解 `MockInterviewAgent` 如何锁定目标岗位 JD 初始化四阶段考察计划，在多轮对话中动态评估回答质量以决定深挖追问或推进子任务，并在面试收尾时将暴露的知识盲区记入 `FileSystemEpisodicMemory` 供后续复习追踪。
4. **`docs/06、求职核心业务与状态图治理篇/04-✅多租户个人投递看板与增量岗位订阅雷达：从被动查询到跨IM通道主动触达.md`**
   - 大纲：复盘全局表误存个人进度的问题，讲解 `user_job_application` 多租户漏斗状态流转、JobRunr 定时增量岗位扫描游标、截止日期临期提醒与多 IM 通道发送失败自动降级推送。
5. **`docs/06、求职核心业务与状态图治理篇/05-✅高可靠网页采集工程：Playwright有界上下文并发池、SSRF防护与反爬优雅降级.md`**
   - 大纲：从全站共用单 `Page` 锁竞争的反面案例切入，手把手实现 `BrowserContextPool` 并发隔离、内网地址 SSRF 校验拦截、采集源 SHA-256 内容指纹去重与遇到反爬拦截时的快速降级策略。
6. **`docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md`**
   - 大纲：基于 `langgraph4j-core` `1.6.0-rc4` 实现 `JpaCheckpointSaver`，详解清洗置信度评分分流、`CompileConfig.interruptBefore` 非阻塞挂起、管理员修订草稿后通过 `updateState` 与 `GraphInput.resume()` 恢复入库的完整状态机设计。
7. **`docs/07、商业化计费、安全护栏与评测通关篇/01-✅AI-SaaS商业计费实战：微信支付V3联动三阶段幂等Token配额账本与FinOps治理.md`**
   - 大纲：串联微信支付会员订单与大模型消耗管控，详解 `user_quota_account` 多桶余额优先级、`quota_ledger` 基于 `(biz_id, phase)` 唯一索引的预占（`RESERVE`）、结算（`SETTLE`）、释放（`RELEASE`）与发放（`GRANT`）幂等设计，配合静态前缀缓存优化降低算力成本。
8. **`docs/07、商业化计费、安全护栏与评测通关篇/02-✅生产级双层安全护栏：间接提示词注入防御与岗位链接零幻觉核验.md`**
   - 大纲：剖析招聘网页夹带恶意指令与模型虚构投递链接两大真实风险，实现 `InputGuardrailAdvisor`（不可信文本标签隔离、注入特征拦截、滑动窗口限流）与 `OutputGuardrailAdvisor`（基于 `ToolContext` 真实召回集合的 URL 白名单核验）。
9. **`docs/07、商业化计费、安全护栏与评测通关篇/03-✅全栈可观测性：基于跨线程上下文与OpenTelemetry-GenAI语义的追踪及成本归因.md`**
   - 大纲：解决 `@Async` 事件总线、Reactor 响应式流与 JobRunr 后台线程导致的上下文丢失难题，集成 Micrometer `ObservationRegistry` 输出标准 `gen_ai.*` 追踪指标，并通过 SQL 聚合下推优化监控大盘查询性能。
10. **`docs/07、商业化计费、安全护栏与评测通关篇/04-✅告别凭感觉调提示词：构建100题求职基准离线评测集量化驱动迭代.md`**
    - 大纲：构建覆盖意图路由、长文结构化抽取、混合检索重排、护栏防注入防幻觉四大维度的 100 题标准评测集，用 JUnit 5 自动化测试跑出准确率、F1、`Recall@10` 与 `NDCG@10` 对比数据，为求职者提供经得起面试官追问的真实量化证据。
