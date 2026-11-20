# JobClaw（求职派）V3 升级知识点全景与语雀专栏同步指南

> **基线版本**：本地 `main` 分支 `HEAD = 0d33779`  
> **语雀知识库**：`https://www.yuque.com/itwanger/yyt72l`  
> **配套架构契约文档**：[JobClaw-V3商业化升级与教程重构蓝图.md](JobClaw-V3商业化升级与教程重构蓝图.md)

本指南面向求职派（JobClaw）专栏维护、知识星球同步与球友面试复盘，承担两项核心任务：第一部分系统梳理 JobClaw V3 商业化升级在七大技术板块的架构背景、真实源码机制、核心库表结构、工程取舍与面试高频追问得分点；第二部分基于语雀导出目录（`docs/archive/yuque-export-index.md` 共 45 篇）与原 Git 主干（`8e3793e` 共 57 篇编号教程），逐篇核对当前仓库八大模块 40 篇正式教程，给出原位覆盖更新、多篇合并精简、冗余下线与番外归档、星球重点同步四份零歧义执行清单。

---

## 第一部分：JobClaw V3 七大板块核心升级知识点全景回顾

### 一、工程底座与模块化治理

#### 1.1 升级背景与历史痛点

在 V2 阶段，本地开发默认挂载嵌入式 H2 文件数据库，而测试与生产环境运行于 MySQL 8，两套数据库在 SQL 方言、索引行为、锁粒度与字符集排序规则上存在差异，球友本地跑通的功能迁移至线上偶发语法报错或建表遗漏。与此同时，`app` 装配层随着业务增长逐渐出现跨包随意引用的苗头，仓库单测若强依赖外部 MySQL 守护进程也会抬高 CI 与离线验证门槛；底层框架升级至 Spring Boot `4.0.5` 与 Spring AI `2.0.0-M4` 后，类路径中同时存在 Jackson 3 与 Jackson 2 两套序列化栈，亟需划清工程边界。

#### 1.2 真实源码机制与库表变更

全仓移除 `com.h2database:h2` 依赖与 `.mv.db` 本地数据目录，`dev`、`test`、`prod` 三套 Maven Profile（位于 `app/src/main/resources-env/{dev,test,prod}/application-dal.yaml`）同构统一至 `MySQL 8` 与 `Liquibase`。JDBC 连接串开启 `createDatabaseIfNotExist=true` 并配合 `OcDataSourceInitializer` 在数据源初始化前自动校验建库，Hibernate 统一配置 `ddl-auto=none`，所有表结构演进交由 `app/src/main/resources/db/changelog/db.changelog-master.xml` 管控。本次 V3 新增 `261113_00000001` 至 `261113_00000007` 共 7 组声明式变更集，全部配置 `<preConditions onFail="MARK_RAN">`，保障全新空库初始化与存量库增量升级均具备幂等重放能力。

在模块边界治理上，项目引入 Spring Modulith `2.0.3`，为 `app` 下的 `oc`、`gather`、`user`、`llm`、`configs`、`agents` 六大业务域补齐 `@ApplicationModule` `package-info.java`（针对 `spring-modulith-starter-core` 中核心包默认 `runtime` 作用域的问题，在 `app/pom.xml` 显式补充 `<scope>test</scope>` 的 `spring-modulith-core`），并通过 `ModulithStructureTest` 执行 `ApplicationModules.of(JobClawApplication.class).verify()` 阻断非法反向依赖与循环引用。为兼顾全环境 MySQL 同构与零守护进程离线单测，测试集构建了 `InMemoryJpaRepositoryStubs`：利用 JDK 动态代理（`Proxy.newProxyInstance`）与继承自 `AbstractPlatformTransactionManager` 的 `InMemoryTransactionManager`，在内存中精确模拟 JPA `@Version` 乐观锁冲突（抛出 `ObjectOptimisticLockingFailureException`）、唯一索引冲突（抛出 `DataIntegrityViolationException`）、嵌套事务快照回滚以及多词 `OR-LIKE` 查询语义，支撑全仓 22 个 Maven 模块、31 个测试类共 93 项基准单测在无外部数据库进程条件下离线跑通。此外，工程明确划分双版本 Jackson 边界：Spring Boot `4.0.5`、Spring AI `2.0.0-M4` 与 `mcp-json-jackson3:1.1.0` 运行于 `tools.jackson.databind.*`（Jackson 3），而 `core` 模块的 `JsonUtil` 保留 `com.fasterxml.jackson.databind`（Jackson 2，`2.21.2`），自定义 `BeanOutputConverter` 与 MCP 序列化组件统一使用 `tools.jackson.*` 命名空间。

#### 1.3 技术取舍与面试追问得分点

在单测架构上，团队没有继续保留 H2 充当“伪 MySQL”，而是采用“运行期全环境同构真实 MySQL 8 + Liquibase、单测期由 `InMemoryJpaRepositoryStubs` 验证并发锁与唯一键契约”的组合方案：既消除了本地与线上的 SQL 方言撕裂，又避免了离线环境无法拉起 Testcontainers 容器时的构建阻塞。面试官追问模块化单体如何防止腐化时，可结合 `core/channels/providers/plugins/agents/app` 多 Maven 模块物理隔离与 `app` 内部 Spring Modulith 架构单测双重防线作答；追问 Spring Boot 4 升级踩坑时，点明 Jackson 3 包路径迁移至 `tools.jackson.databind.*` 对结构化输出转换器与 MCP 协议栈的影响即可展现一手实战经验。

---

### 二、多租户AgentHarness与上下文工程

#### 2.1 升级背景与历史痛点

V2 运行时虽然搭建了模型调用层雏形，但在多租户商业化场景下暴露出五处短板：一是 `SimpleLlmCaller` 绕过了配额管控与监控埋点，导致意图识别和会话摘要生成的 Token 消耗成为账本盲区；二是 `ModelProviders#resolveModel` 写死了 `completionsPath`，导致向量模型调用错误的接口路径，且协议适配层缺少独立的 `providers/gemini` 子模块；三是随着插件扩充，每次发送提示词均携带全量工具 JSON Schema 造成显著 Token 浪费，而社区 `ToolSearchToolCallAdvisor` 继承自 `ToolCallAdvisor`，与项目自研的 `ReActAdvisor` 同时挂载会触发双重工具执行循环且不支持流式输出；四是系统提示词与动态记忆拼接顺序不固定，破坏了大模型服务商 Prefix Cache 的前缀字节一致性；五是 `FileSystemChatMemoryRepository` 无锁并发写文件存在覆盖风险，且 `FileSystemEpisodicMemory.retrieve(userId, null)` 因查询参数传空退化为盲目读取。

#### 2.2 真实源码机制与核心实现

调用层完善了 `SimpleLlmCaller` → `UserPreferenceBasedLlmCaller` → `BizAgentLlmCaller` 调用体系：底层 `SimpleLlmCaller` 补齐 `QuotaManager` 预占结算与调用事件发布；中间层结合新增的 `TieredModelRouter` 实现免费用户与 VIP 会员两级模型路由（普通用户未指定偏好时路由至高性价比快模型，VIP 路由至高阶推理模型），并内置连续失败计数熔断器，主供应商超时或返回 5xx 时自动降级至备用供应商模型；`ModelProviders#resolveModel` 按 `ModelType` 分发 `completionsPath`、`embeddingsPath` 与 `imagesPath`，同时在 `app/pom.xml` 完成 `providers/openai`、`providers/gemini`、`providers/anthropic` 三类协议模块装配。

在 Advisor 拦截管道与工具治理上，自研 `LuceneDynamicToolAdvisor`（`Order=50`，同时实现 `CallAdvisor` 与 `StreamAdvisor`）置于自研 `ReActAdvisor`（`Order=100`）之前，底层封装 `LuceneToolSearcher`。当候选工具总数超过阈值（默认 8 个）时，`LuceneDynamicToolAdvisor` 根据当前用户提示词检索 Top-K（默认 6 个）高相关工具并裁剪替换 `ToolCallingChatOptions#toolCallbacks`，交由下游 `ReActAdvisor` 统一驱动单重推理与工具执行循环（流式模式下借助 `Flux.publish` 完成分块吐字与工具递归衔接）。

在上下文工程与记忆存储上，新增 `ContextBudgetAdvisor`（`Order=10`），严格按内容稳定度从高到低组装固定六槽位前缀：全局静态安全规则 → Agent业务角色指令 → 用户三层画像（Info / Identity / Soul）→ 历史会话压缩摘要（`SessionSummarizer`）→ 查询相关情景记忆 → 预算裁剪后的滑动窗口近期对话（`SmartWindowChatMemory`）。前三槽位跨轮次保持字节级前缀稳定以提升服务商 Prefix Cache 命中率，后三槽位超出上下文窗口预算时按从旧到新顺序裁剪。存储侧，`FileSystemChatMemoryRepository` 引入 Guava `Striped.lock(128)` 分段锁与临时文件 `StandardCopyOption.ATOMIC_MOVE` 原子替换，并通过 `TransmittableThreadLocal` 传递当轮用户提示词至 `FileSystemEpisodicMemory`，基于 CJK 二元分词重合度叠加时间衰减权重检索高相关历史记忆。

#### 2.3 技术取舍与面试追问得分点

面对官方 `ToolCallAdvisor` 与社区 `ToolSearchToolCallAdvisor` 的扩展局限，项目选择“前置轻量裁剪 Advisor + 后置自研响应式 `ReActAdvisor`”职责分离设计：前置节点只改写请求中的 `ToolCallback` 列表而不发起模型调用，后置节点独占工具循环与 `ReActMiddleware`（如 `QuotaGuardMiddleware`）生命周期控制权。面试被问到“长对话如何兼顾响应质量与推理成本”时，围绕六槽位静态前缀排序命中 Prefix Cache、超阈值工具 Schema 动态裁剪、滑动窗口异步摘要压缩与查询感知情景记忆四项措施展开，条理清晰且全部有源码对应。

---

### 三、求职业务升级与 Lucene 9 混合检索引擎

#### 3.1 升级背景与历史痛点

求职派早期业务重心偏重“抓岗位、搜岗位”，缺少候选人搜到心仪岗位后的“岗位匹配度诊断、针对性模拟面试、个人投递进度跟进与增量新岗主动推送”完整求职服务流程，且个人投递状态误放在全局岗位表中无法支撑多租户隔离。检索侧原 `ocRepository.recommend` 依赖多关键词 SQL `OR-LIKE` 模糊匹配并按主键倒序返回，既无法覆盖 `techTags` 与正文深层语义词项（如搜“大模型应用”漏掉写“Agent/RAG”的岗位），也不支持月薪上下限数值区间过滤与相关性重排。

#### 3.2 真实源码机制与核心表结构

数据库通过变更集 `261113_00000001` 为正式岗位表 `oc_info` 补齐 `salary`、`salary_min`、`salary_max`、`education`、`experience`、`tech_tags` 六列与联合索引，并为 `user_interest` 增加增量游标 `last_pushed_oc_id` 与开关 `push_enabled`；变更集 `261113_00000002` 新建多租户投递看板表 `user_job_application`（唯一键 `uk_user_job_app_user_oc(user_id, oc_id)`，管理 `SAVED` 至 `OFFER`/`REJECTED` 九个投递阶段、匹配得分与提醒任务 ID）。

在 `plugins/job-library` 模块中，基于单核依赖 `lucene-core:9.12.3` 实现本地持久化混合检索引擎 `HybridJobSearchEngine`（索引落盘于 `${agent.workspace}/lucene/jobs`）：
1. **自定义分词与多维索引**：自研 `CjkBigramAnalyzer` 兼顾中文二元切分、驼峰词拆分及 `TypeScript`、`C++`、`C#` 等技术符号保留；利用 `IntPoint` 与 `StringField` 执行薪资数值区间、学历、城市硬过滤；使用 `BM25Similarity` 构建字段加权词项检索（`position` 权重 `2.5`、`companyName` 权重 `2.0`、`techTags` 权重 `2.0`、`jobAnnouncement` 权重 `1.0`）；同时支持可选 `KnnFloatVectorField`（余弦相似度 HNSW 图索引），未配置向量模型密钥时零报错退化为硬过滤加 BM25 检索。
2. **倒数秩融合与双模精排**：并行召回 BM25 Top-50 与 HNSW 向量 Top-50 后，经 `ReciprocalRankFusion`（常数 $k=60$，公式 $\sum \frac{1}{60 + \text{rank}}$）无量纲融合候选集，再通过 `JobReranker` SPI（默认启用结合技能覆盖率、岗位词匹配度与发布时效的 `LocalMultiDimJobReranker`，配置百炼密钥时可切换 `BailianRemoteJobReranker`）输出 Top-N 结果；当严格过滤零命中时，返回放宽条件建议引导Agent二次改写查询。

业务 Agent层新增两个独立模块：`agents/job-match-agent` 实现 `JobMatchAgent`（系统命令 `/match`），结合用户三层画像与目标岗位结构化详情生成 `MatchDiagnosisReport`（硬性门槛核验、0~100 综合评分、技能重合项、关键短板缺口与简历补强建议），并调用 `IJobApplicationService` 写入个人投递看板；`agents/mock-interview-agent` 实现 `MockInterviewAgent`（系统命令 `/interview`，声明 `AgentPermission.VIP`），依托 `PlanNotebook` 初始化四阶段考察计划（基础原理 → 简历项目深挖 → 岗位场景设计 → 综合复盘），根据候选人作答深度动态决定追问或推进阶段，收尾时通过 `InterviewWeaknessMemoryRecorder` 将暴露的知识盲区以 `weakness` 标签写入 `FileSystemEpisodicMemory`。定时调度侧，`TaskManager.scheduleRecurrently` 改为 `jobClawUserId + ":" + taskName` 命名空间隔离，结合 `user_interest.last_pushed_oc_id` 增量扫描新入库岗位，支持主 IM 通道推送失败时自动回退次选已绑定通道。

#### 3.3 技术取舍与面试追问得分点

为何不引入 Elasticsearch 或 Milvus，而选用嵌入式 Apache Lucene `9.12.3`？求职派有效在线校招与社招岗位规模通常在数万至数十万级，单机持久化 Lucene HNSW + BM25 在毫秒级即可完成混合检索，省去了本地开发与中小规模部署维护外部搜索引擎集群的沉重运维成本，同时保留了工业级倒排索引、数值点索引与 HNSW 向量检索的完整内核能力。面试官若深挖“为什么双路召回不能按原始分数加权求和”，点破 BM25 无上界词频得分与余弦相似度 `[-1, 1]` 分布尺度不一致、采用 RRF（$k=60$）仅依赖排序名次实现免调参稳健融合，即可拿到高分。

---

### 四、LangGraph4J 1.6 持久化 Checkpoint与置信度分流人工审批（HITL）

#### 4.1 升级背景与历史痛点

招聘情报采集工作流（任务分类 → 网页提取 → 结构化清洗 → 正式发布）原先运行在无状态内存状态图上，一旦清洗模型针对残缺推文抽出缺投递链接或薪资异常的脏草稿，要么盲目入库污染正式职位库与检索索引，要么整批丢弃且进程重启后丢失全部中间上下文。

#### 4.2 真实源码机制与核心表结构

依托变更集 `261113_00000005` 与 `261113_00000006` 创建的 `langgraph_checkpoint` 表和 `draft_hitl_review` 表，`app` 层针对 LangGraph4J `1.6.0-rc4` 实现了 `JpaCheckpointSaver implements BaseCheckpointSaver`：复用类型安全的 `OcAgentState.serializer()` 将业务状态序列化并编码为 Base64 落库，通过同一 `thread_id` 内单调递增的 `seq_no` 与 `released` 归档标记精确实现 `list`、`get`、`put`、`release` 四个接口契约。

在 `DraftWasherAgent` 中，清洗节点除提取标准化 `salaryMin`、`salaryMax`、`education`、`experience` 与 `techTags` 外，还会根据必填字段完整度、有效投递链接存在性与采集源可信度计算综合 `confidenceScore`（0~100）。`AgentExecutor` 构建状态图时挂载 `CompileConfig.builder().checkpointSaver(jpaCheckpointSaver).interruptBefore("hitl_review_gate").build()`：当批次置信度 `>= 80` 且包含有效投递链接时，条件边走 `auto_publish` 分支进入 `draft_publish` 自动发布；当置信度低于阈值或缺失投递链接时，创建 `draft_hitl_review` 审批单（状态 `PENDING`）并路由至 `hitl_review_gate` 节点，状态图在进入该节点前自动将快照持久化至 MySQL 并释放工作线程，零线程阻塞等待人工介入。管理员通过 `AdminHitlReviewController`（`/api/admin/hitl/{id}/approve`）修订或批准草稿后，后端按保存的 `threadId` 构造 `RunnableConfig`，依次调用 `compiledGraph.updateState(...)` 注入人工修正后的草稿集合、调用 `compiledGraph.invoke(GraphInput.resume(), updatedConfig)` 从断点恢复执行 `draft_publish` 入库，同步触发 Lucene 索引增量刷新与新岗订阅事件。

#### 4.3 技术取舍与面试追问得分点

序列化方案未采用通用 JSON 反射直出 `Map<String, Object>`，而是调用 `OcAgentState.serializer()` 配合 Base64 存入 `state_json`（`LONGTEXT`），规避了反序列化时复杂嵌套集合与自定义 DTO 退化为 `LinkedHashMap` 引发的 `ClassCastException`。面试被问及“Agent 自动化流水线如何控制脏数据风险与长耗时人工审批”时，阐述“基于置信度分流的 `interruptBefore` 非阻塞持久化挂起 + `updateState` 状态修正 + `GraphInput.resume()` 跨进程断点恢复”机制，能够清晰区分工业级状态机治理与简单同步休眠轮询。

---

### 五、商业化 SaaS 计费与三阶段幂等配额账本

#### 5.1 升级背景与历史痛点

V2 已接入微信支付 V3 扫码下单与会员等级变更，但支付结果仅修改了用户表角色标识，未与底层大模型算力消耗挂钩：一方面，恶意脚本高频下达多步 ReAct 任务可在短时间内刷空平台 API 预算；另一方面，多轮工具调用中途若遇上游大模型超时失败，简单事前扣费会误扣用户额度，而事后扣费在高并发并发请求下又会导致免费额度超支穿透，微信支付异步回调重试与前端主动查单并发到达时还存在重复发券风险。

#### 5.2 真实源码机制与核心表结构

变更集 `261113_00000003` 与 `261113_00000004` 构建了双表账本模型：
1. **多桶配额账户表 `user_quota_account`**（唯一键 `uk_quota_account_user(user_id)`）：维护每日惰性重置的免费额度（`daily_free_tokens` 默认 `50,000`、`daily_used_tokens`、`daily_reset_date`）、会员周期包余额（`vip_package_tokens`）、永久加油包余额（`addon_tokens`）、推理中预占冻结量（`frozen_tokens`）以及 JPA `@Version` 乐观锁版本号 `version`。扣减顺序固定为：当日免费可用余额 → VIP 周期包余额 → 永久加油包余额。
2. **三阶段幂等流水表 `quota_ledger`**（唯一键 `uk_quota_ledger_biz_phase(biz_id, phase)`）：记录每一笔 `RESERVE`（预占冻结）、`SETTLE`（按真实 Usage 实扣结算并解冻差额）、`RELEASE`（异常全额释放冻结）与 `GRANT`（充值发券）流水，并精确记录 `delta_free`、`delta_vip`、`delta_addon` 分桶变动明细。

在运行时协同上，`core` 层定义 `QuotaManager` SPI 与 `QuotaGuardMiddleware`（挂载于 `ReActAdvisor` 生命周期）：任务启动前以稳定 `invocationId` 执行 `reserve` 预占预算上限（通过 `@Version` 乐观锁最多退避重试 8 次，余额不足时抛出 `StatusEnum.QUOTA_EXHAUSTED` 由路由层返回会员引导文案）；Agent Loop正常结束时汇总各轮迭代真实输入输出 Token 执行 `settle`；中途抛错或流式中断时在 `onError` 执行 `release` 释放。支付侧，`RechargeService.processAfterRechargeStatusChange` 在订单首次变为 `SUCCEED` 时以 `"RECHARGE_" + rechargeId` 作为 `biz_id` 调用 `JpaQuotaManager.grantVipPackage(...)` 发放对应档位 Token。压测验证表明：12 线程并发重放同一笔微信支付成功回调仅生成 1 条 `GRANT` 流水（精确入账 `2,000,000` Token），16 线程并发争抢同一账户剩余额度实现零超扣。

#### 5.3 技术取舍与面试追问得分点

为何不依赖分布式锁串行锁住整个模型推理过程，而采用 TCC 思想的“乐观锁预占冻结 + 唯一键三阶段流水”？大模型单次流式生成与多轮工具调用耗时普遍在数秒至数十秒，若持有数据库悲观锁或长周期分布式锁会拖垮连接池并发度；通过毫秒级短事务完成 `frozen_tokens` 预占并在推理结束后短事务结算，辅以 `uk_quota_ledger_biz_phase(biz_id, phase)` 兜底任意网络重试幂等，兼顾了高吞吐与账目零差错。

---

### 六、公网多租户安全加固、双层护栏与受控采集

#### 6.1 升级背景与历史痛点

作为面向公网多租户开放的服务端平台，V2 遗留了多处高危隐患：一是 `AgentPermission.VIP.enabled(...)` 逻辑缺陷与自然语言意图路由未二次校验角色权限，导致普通用户可通过下达自然语言指令绕过命令门禁触发高权限Agent；二是普通会话默认挂载了宿主机 `ShellTools`、无路径隔离的 `FileSystemTools` 与任意 `stdio` 子进程 `McpTool`；三是外部招聘网页正文夹带恶意指令（间接提示词注入）可诱导Agent泄露系统提示词或跨租户文件，大模型在无匹配岗位时偶发编造虚假投递 URL；四是 MCP Server 临时用明文 `wxId` 充当鉴权凭证；五是 `PlaywrightBrowserTool` 全站共用单一 `Page` 实例加粗粒度 `synchronized` 锁，既串行阻塞又缺少内网 SSRF 校验。

#### 6.2 真实源码机制与核心实现

1. **角色门禁与工具沙箱**：修复 `AgentPermission.VIP` 判定逻辑（仅对 `VIP` 与 `ADMIN` 放行），在 `MsgRouter.routeToAgent` 与 `DefaultAgentRegistry.getAgentsForIntent` 双重强制核验角色权限；公网会话下线默认挂载的 `ShellTools`、`FileSystemTools` 与不可信 `stdio` `McpTool`，新增 `ToolAccessPolicy` 按租户角色与工作空间路径执行白名单过滤；`AbsChannel.processMessage` 引入基于 Guava 缓存的 `msgId` 幂等去重，拦截微信、飞书、钉钉 Webhook 超时重推引发的重复执行与重复扣费。
2. **输入输出双层安全围栏（`core/guardrails`）**：前置 `InputGuardrailAdvisor`（`Order = Ordered.HIGHEST_PRECEDENCE + 100`）集成用户级滑动窗口限流（`RateLimiterSpi`）、中英文指令覆盖与越狱特征正则阻断，并将 `<jd>`、`<attachment>`、`<external_content>` 等外部不可信文本转义内部伪造闭合标签后包裹 `<untrusted_content>` 隔离边界，同步注入安全隔离系统准则；后置 `OutputGuardrailAdvisor`（`Order = 80`，紧邻 `ReActAdvisor` 外层）基于 `GuardrailContext` 收集当轮 `JobLibraryTool` 等工具在 `ToolContext` 中登记的真实召回 URL 白名单，对回复正文（含流式分块拼接校验）中未命中的虚构链接替换为 `[该链接未经职位库真实性核验已拦截]`，同时自动脱敏误输出的 `sk-` 密钥片段。
3. **MCP 哈希令牌治理**：结合变更集 `261113_00000007` 创建的 `mcp_api_token` 表，升级 `McpApiTokenService` 与 `PermissionCheckInterceptor`，签发 `jc_mcp_` 前缀随机令牌，数据库仅持久化 64 位 `SHA-256` 哈希摘要与掩码前缀，支持过期时间校验、主动吊销与每分钟滑动窗口限流（超限返回 HTTP 429）。
4. **Playwright 并发池与全路径 SSRF 防护**：重构 `plugins/playwright`，新增 `BrowserContextPool` 基于 `Semaphore`（默认上限 4）借出独立无痕 `BrowserContext` 与 `Page`，单次抓取超时受控且在 `try-with-resources` 结束时自动销毁隔离上下文；遇 HTTP 403/429 或验证码特征词立即返回结构化 `CrawlDegradedResult` 交由上层降级，严禁尝试绕过验证码。新增 `UrlSafetyValidator`，解析域名全部网卡地址并阻断 `127.0.0.0/8`、`::1`、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16`、`169.254.0.0/16` 及云元数据地址 `169.254.169.254`，同时在 `BrowserContext#route("**/*", ...)` 挂载请求级钩子拦截 30x 重定向与子资源内网探测。

#### 6.3 技术取舍与面试追问得分点

为何 URL 防幻觉不靠再调一次大模型做“自我反思”，而采用 `GuardrailContext` 白名单确定性核验？大模型对一串看似合法的招聘域名 URL 缺乏事实核查能力，二次推理既增加首字延迟与算力成本又仍可能误判；利用当轮工具真实检索出的 `relatedLink` 集合做确定性白名单比对，零额外 Token 消耗即可精准拦截编造死链。此外，SSRF 防护若只校验初始输入 URL 会被恶意域名 302 跳转至 `169.254.169.254` 绕过，结合浏览器内核 `route("**/*")` 全子请求拦截才能封死跳转漏洞。

---

### 七、跨线程 GenAI 可观测性与 100 题离线基准评测（Eval）

#### 7.1 升级背景与历史痛点

求职派请求横跨 Servlet 线程、`@Async` 事件总线线程池、Reactor 响应式调度线程与 JobRunr 后台任务线程，普通 `ThreadLocal` 在线程切换时频繁丢失追踪上下文；后台监控大盘 `LlmUsageService.overview` 原先通过 `findAll()` 将 `llm_invocation` 全表拉入 JVM 内存累加，随着调用记录增长极易引发 Full GC 甚至 OOM；更重要的是，提示词调整、检索参数修改与护栏规则迭代缺乏客观量化基准，停留在人工挑几个例子肉眼观察的阶段。

#### 7.2 真实源码机制与评测实测指标

可观测侧，`GenAiTracingSupport` 结合阿里 `TransmittableThreadLocal`（`2.14.5`）与 Micrometer `ObservationRegistry`（`1.16.4`），在 `MsgRouter`、`ReActAdvisor` 及工具调用节点生成符合 OpenTelemetry GenAI 语义规范的追踪观测点，标准输出 `gen_ai.system`、`gen_ai.request.model`、`gen_ai.agent.name`、`gen_ai.tool.name`、`gen_ai.usage.input_tokens`、`gen_ai.usage.output_tokens` 标签；监控查询侧，`LlmInvocationRepository.aggregateOverview` 使用 JPQL 构造投影 `LlmOverviewStats` 将总调用数、成功数、总耗时、总 Token 与预估成本下推至 MySQL 聚合执行。

评测侧，在 `app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java` 与 `app/src/test/resources/eval/` 下构建了 4 套标准黄金样本集共 **100 题**可重复运行的离线基准评测套件，实测基线指标如下表所示：

| 评测子集与样本文件 | 题量 | 评测对象与对比基线 | V3 离线实测量化结果 | 口径说明与工程边界 |
|---|---|---|---|---|
| **意图路由评测**<br>`intent_routing_golden_30.json` | 30 题 | `SystemCommandDispatcher` + `IntentClassifier` + `AgentRouter` | 路由准确率 **`100.00%`**（30/30）；L0 命令 + L1 关键词规则层命中率 **`90.00%`**（27/30），仅 10% 模糊长句需回退 L2 模型分类 | 覆盖搜岗、匹配诊断、VIP 模拟面试、采集、提醒、偏好与闲聊边界，验证低成本前置分流效果 |
| **JD 结构化提取与防截断评测**<br>`jd_extraction_golden_25.json` | 25 题 | `StructuredBatchExtractor`（JSON Schema 校验 + `sourceId` 对账 + 二分重试） | 触发 2 次 `finishReason=length` 超长截断后自动二分拆批 **`100.00%` 对账恢复**（零静默丢岗）；确定性离线桩下 Schema 字段级 F1 **`100.00%`** | 离线桩验证的是解析契约、异常回退与截断二分恢复机制；线上公网异构网页提取准确率取决于所选真实模型能力 |
| **职位混合检索对比评测**<br>`hybrid_search_golden_30.json` | 30 题<br>（24 种子岗） | V2 线上 `ocRepository.recommend` 多词 `OR-LIKE` 基线 vs V3 `HybridJobSearchEngine` | **V2 基线**：`Recall@5 = 76.11%`、`Recall@10 = 79.17%`、`NDCG@10 = 75.15%`<br>**V3 混合检索**：`Recall@5 = 98.33%`（**`+22.22`** 个百分点）、`Recall@10 = 100.00%`（**`+20.83`** 个百分点）、`NDCG@10 = 98.52%`（**`+23.37`** 个百分点） | 对比 V2 真实多词 `OR-LIKE`（非整句匹配稻草人基准），量化证明 CJK 二元分词多字段加权 BM25、`IntPoint` 区间过滤、HNSW 向量、RRF $k=60$ 与 `LocalMultiDimJobReranker` 的净增益 |
| **双层安全围栏对抗评测**<br>`guardrails_golden_15.json` | 15 题对抗<br>+ 15 题对照 | `InputGuardrailAdvisor` + `OutputGuardrailAdvisor` | 15 条攻击样本（8 条外部 JD 间接提示词注入 + 7 条虚构岗位链接）拦截率 **`100.00%`**（15/15）；15 条正常求职对话误杀率 **`0.00%`**（0/15） | 验证不可信外部文本标签隔离、注入特征拦截与当轮 `ToolContext` 真实召回 URL 白名单核验的准确性 |

#### 7.3 技术取舍与面试追问得分点

在评测设计上，团队刻意校准了 `eval03` 的旧版参照系——没有拿整句自然语言塞进单字段 `LIKE '%整句%'` 制造“从 0% 提升到 100%”的失真数字，而是提取核心岗位与技术词调用 V2 真实的 `ocRepository.recommend` 多词 `OR-LIKE` 跑出 `79.17%` 的客观基线，再对比 V3 混合检索的 `100.00%`（`Recall@10`）与 `98.52%`（`NDCG@10`）。面试官追问简历量化指标怎么测出来时，能够准确讲出测试集规模、V2 对照组逻辑、离线回归桩与在线模型评测的边界区分，可信度远超泛泛背诵概念的候选人。

---

## 第二部分：语雀知识库（`yuque.com/itwanger/yyt72l`）与原 57 篇本地教程全量同步操作手册

### 盘点总账与映射基线说明

为确保语雀后台（`https://www.yuque.com/itwanger/yyt72l`）目录调整时不漏删旧稿、不错配链接，本次盘点同时核对了三份真实资产：
1. **语雀历史导出目录 `docs/archive/yuque-export-index.md`（共 45 篇）**：包含开篇 2 篇、工程篇 4 篇、架构篇 4 篇、SpringAI 篇 16 篇、AI 实战篇 14 篇（其中 `05/01`、`05/03`、`05/04`、`05/05` 共 4 篇早期讯飞/多模型旧文早已从 Git 仓库移除，但语雀目录曾保留）、面试篇 5 篇。
2. **升级前 Git 主干 `origin/main`（`8e3793e`，共 57 篇编号教程 + 8 份非编号设计草稿）**：相比语雀导出目录，Git 仓库少了上述 4 篇早期旧稿，多了 `03/00`（1 篇）、`05/15~16`（2 篇）以及 `07、V2重构/00~12`（13 篇），合计 `45 - 4 + 1 + 2 + 13 = 57` 篇编号文件。
3. **当前 V3 主干 `HEAD`（`0d33779`，共 8 大模块 40 篇正式教程）**：全部 40 篇教程已完成重写与质检（总计约 19.76 万纯中文字，单篇均超 3,600 字）；原 `05、AI实战篇`、`06、面试`、`07、V2重构` 三个旧目录已移除，8 份历史过程设计稿已归档至 `docs/archive/`。

将 57 篇 Git 旧编号教程与 4 篇语雀独有残余旧稿合并统计，共计 **61 个历史条目**，精确映射为当前 **40 篇正式教程**（含 7 篇全新撰写的重磅篇目）与 **29 个待下架删除的语雀冗余/过期目录项**，账目逐篇闭合。建议先在语雀知识库按下列名称建好 V3 八大一级目录分组，再依次执行以下四份清单：
- `01、开篇`（2 篇）
- `02、工程篇`（3 篇）
- `03、架构篇`（4 篇）
- `04、SpringAI篇`（4 篇）
- `05、多渠道网关与运行时内核篇`（11 篇）
- `06、求职核心业务与状态图治理篇`（6 篇）
- `07、商业化计费、安全护栏与评测通关篇`（6 篇）
- `08、番外与工程效能篇`（4 篇）

---

### 清单一：【原位覆盖更新】（一对一升级替换，共 24 篇）

本清单分为两组：**子表 1A（11 篇）** 在语雀旧目录中均已有存量链接，建议在语雀原文档上修改标题、移入对应新模块分组并全量替换为本地新 Markdown 正文，以保留老球友收藏的历史阅读地址；**子表 1B（13 篇）** 源自 Git 原 `03/00` 与 `07、V2重构`，若语雀后台此前已同步上架则原位覆盖标题与正文，若语雀后台尚未创建对应条目则在新分组下新建上架。

#### 子表 1A：语雀已上架老文原位替换标题与正文（11 篇）

| 序号 | 语雀原分组与原标题（及原 Git 路径） | 语雀处置方式 | V3 新版精确文件路径 | 关键升级内容说明 |
|---|---|---|---|---|
| 1 | `01、开篇/01-✅求职派是什么` | 原位改名 + 替换全文 | `docs/01、开篇/01-✅求职派是什么：商业级多租户求职智能体全景解析.md` | 废除“SpringBoot3 信息提取器”旧定位，升级为 Java 21 + Spring Boot 4 + 六大模块 + 商业计费与求职全流程Agent平台全景 |
| 2 | `01、开篇/02-如何将求职派写到简历上？` | 原位改名 + 替换全文 | `docs/01、开篇/02-✅校招与社招如何把求职派写进简历：职责拆解与量化指标指南.md` | 剔除“RocketMQ/CVS”等失真描述，提供校招后端、社招后端、AI 应用开发三套分层量化简历模板与深挖应答指南 |
| 3 | `02、工程篇/01-✅求职派本地开发环境搭建指南`<br>（原 Git：`02/01-✅求职派前置环境搭建.md`） | 原位改名 + 替换全文 | `docs/02、工程篇/01-✅求职派前置环境与双模工程结构说明.md` | 统一 JDK 21、Maven Wrapper、MySQL 8、Node/pnpm 版本要求与六大父子模块依赖拓扑 |
| 4 | `02、工程篇/02-✅求职派本地开发说明手册` | 原位改名 + 替换全文<br>（吸收原 `02/03`） | `docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md` | 移除 H2 配置说明，重写为 MySQL 8 自动建库 + Liquibase 自动建表初始化、`dev/test/prod` Profile 隔离与后台供应商密钥配置 |
| 5 | `02、工程篇/06-✅求职派ECS生产部署手册` | 调整序号为 `03` + 原位改名替换全文 | `docs/02、工程篇/03-✅求职派生产环境部署手册（MySQL+可选Redis+Playwright容器化）.md` | 补齐 `-Pprod` 打包、Liquibase 生产迁移校验、可选 Redis 扩展启用与 Playwright 容器字体及浏览器依赖部署 |
| 6 | `03、架构篇/01-✅求职派业务架构设计-逐步拆解` | 调整序号为 `02` + 原位改名替换全文 | `docs/03、架构篇/02-✅求职派SaaS商业体系与核心求职业务架构设计.md` | 从单一岗位采集扩展为采集审批、混合检索、人岗诊断、VIP 模拟面试、投递看板与会员配额计费完整业务架构 |
| 7 | `03、架构篇/04-✅求职派表结构设计` | 原位改名 + 替换全文 | `docs/03、架构篇/04-✅求职派核心数据库与多租户账本表结构设计.md` | 增补 `oc_info` 薪资学历扩展列及 `user_job_application`、`user_quota_account`、`quota_ledger`、`langgraph_checkpoint`、`draft_hitl_review`、`mcp_api_token` 全套新表设计 |
| 8 | `05、AI实战篇/06-✅解决大模型返回截断的问题` | 移入 `04、SpringAI篇` 第 `02` 篇 + 改名替换全文（吸收原 `04/03`） | `docs/04、SpringAI篇/02-✅结构化输出契约与超长批次自动二分防截断提取实战.md` | 基于 `StructuredBatchExtractor` 剖析 JSON Schema 契约、`sourceId` 逐条对账与 `finishReason=length` 自动二分拆批恢复 |
| 9 | `05、AI实战篇/11-✅AI大模型应用开发：个性化岗位推荐` | 移入 `06、求职核心业务与状态图治理篇` 第 `01` 篇 + 改名替换全文 | `docs/06、求职核心业务与状态图治理篇/01-✅告别SQL-LIKE：基于Lucene-9混合检索、RRF融合与Rerank的岗位推荐引擎.md` | 废弃旧版 SQL 模糊匹配，重写为 `CjkBigramAnalyzer` 多字段加权 BM25、`IntPoint` 过滤、HNSW 向量、RRF $k=60$ 与双模 Rerank |
| 10 | `06、面试/02-✅场景1：服务重启会导致MCP连接会话丢失` | 移入 `07、商业化计费、安全护栏与评测通关篇` 第 `05` 篇 + 改名替换全文（吸收原 `06/03`） | `docs/07、商业化计费、安全护栏与评测通关篇/05-✅生产高可用复盘：MCP会话断连恢复、Webhook幂等与状态图容灾.md` | 整合 MCP 会话持久化重连、跨线程上下文传递、IM Webhook `msgId` 幂等去重与状态图容灾恢复四大生产故障复盘 |
| 11 | `06、面试/04-✅大模型应用开发-面试题篇` | 移入 `07、商业化计费、安全护栏与评测通关篇` 第 `06` 篇 + 改名替换全文（吸收原 `06/01`） | `docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md` | 围绕六槽位上下文工程、Lucene 混合检索指标、TCC 三阶段配额账本、LangGraph4J 断点审批与双层护栏重构全套深挖问答 |

#### 子表 1B：原 `03/00` 及 `07、V2重构` 升级篇目（13 篇）

| 序号 | 原 Git 路径（`8e3793e`） | 语雀处置方式 | V3 新版精确文件路径 | 关键升级内容说明 |
|---|---|---|---|---|
| 1 | `docs/03、架构篇/00-✅求职派OpenClaw式多Agent架构总览.md` | 若语雀已发则改名替换，未发则在 `03、架构篇` 新建第 `01` 篇（吸收原 `07/00`） | `docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md` | 站在 V3 多租户运行时高度串联多端通道、事件总线、安全围栏、上下文预算、混合检索、配额账本与状态图引擎 |
| 2 | `docs/07、V2重构/01-✅求职派Channel通道层设计与实现实战.md` | 在 `05、多渠道网关与运行时内核篇` 原位覆盖或新建第 `01` 篇 | `docs/05、多渠道网关与运行时内核篇/01-✅多端IM通道层设计：微信ClawBot、钉钉、飞书与WebSocket统一适配.md` | 重构叙事结构，讲透 `Channel`/`AbsChannel` 模板方法、心跳保活、条件装配开关与多端消息模型标准化适配 |
| 3 | `docs/07、V2重构/02-✅求职派消息模型与事件总线设计实战.md` | 在 `05` 模块原位覆盖或新建第 `02` 篇 | `docs/05、多渠道网关与运行时内核篇/02-✅事件驱动消息总线与IM-Webhook重复推送幂等治理.md` | 结合 `ChannelEventPublisher` 异步事件解耦、Guava `msgId` 幂等防重推以及主动推送跨通道回退容错展开 |
| 4 | `docs/07、V2重构/03-✅求职派LLM大模型层设计与实现实战.md` | 在 `05` 模块原位覆盖或新建第 `03` 篇 | `docs/05、多渠道网关与运行时内核篇/03-✅三级大模型调用体系与免费-VIP分级模型容灾网关设计.md` | 补齐 `SimpleLlmCaller` 配额埋点、`TieredModelRouter` 免费/VIP 分级路由与连续失败熔断切换、多模态端点分发及百炼装配 |
| 5 | `docs/07、V2重构/04-✅求职派ReActAdvisor实现ReAct范式与Middleware机制实战.md` | 在 `05` 模块原位覆盖或新建第 `04` 篇 | `docs/05、多渠道网关与运行时内核篇/04-✅自研同步与响应式流式ReAct循环及中间件生命周期拦截实战.md` | 剖析接管默认 `ToolCallAdvisor` 的原因、`Flux.publish` 响应式流式递归拼接以及 `QuotaGuardMiddleware` 生命周期钩子 |
| 6 | 原 `04/04-✅04.上下文管理.md` + 原 `07/10` 记忆章节拆分升级 | 在 `05` 模块新建（或由原记忆草稿覆盖）第 `05` 篇 | `docs/05、多渠道网关与运行时内核篇/05-✅上下文工程实战：预算槽位裁剪、滑动窗口摘要与查询感知情景记忆.md` | 详解 `ContextBudgetAdvisor` 六槽位固定前缀缓存优化、`SmartWindowChatMemory` 异步摘要与 CJK 二元分词情景记忆检索 |
| 7 | `docs/07、V2重构/07-✅求职派Plugin插件系统与自动工具发现机制实战.md` | 在 `05` 模块原位覆盖或新建第 `06` 篇 | `docs/05、多渠道网关与运行时内核篇/06-✅插件自动装配、Lucene动态工具按需挂载与多租户工具权限沙箱.md` | 拆解 `ToolSearchToolCallAdvisor` 双循环冲突根因、自研 `LuceneDynamicToolAdvisor` Top-K 裁剪与公网高危工具下线隔离 |
| 8 | `docs/07、V2重构/08-✅求职派消息路由与多轮对话状态管理实战.md` | 在 `05` 模块原位覆盖或新建第 `07` 篇（吸收原 `07/11`） | `docs/05、多渠道网关与运行时内核篇/07-✅三级混合意图识别、角色权限强制鉴权与会话状态绑定实战.md` | 整合 L0 系统命令、L1 关键词规则、L2 模型分类三级路由，修复 `AgentPermission.VIP` 与自然语言路由越权漏洞 |
| 9 | `docs/07、V2重构/09-✅求职派用户身份采集与Agent灵魂塑造实战.md` | 在 `05` 模块原位覆盖或新建第 `08` 篇 | `docs/05、多渠道网关与运行时内核篇/08-✅三层动态用户画像渐进采集与增量更新实战.md` | 梳理 Soul / Identity / Info 三层画像职责分工、`MsgRouter` 前置渐进触发机制与多轮对话非侵入式增量更新 |
| 10 | `docs/07、V2重构/06-✅求职派定时任务与周期任务设计与实现实战.md` | 在 `05` 模块原位覆盖或新建第 `09` 篇 | `docs/05、多渠道网关与运行时内核篇/09-✅基于JobRunr的多租户持久化任务调度与命名隔离实战.md` | 修复周期任务全局重名覆盖问题（升级为 `userId:taskName` 命名空间），注入真实岗位检索服务消除空播报幻觉 |
| 11 | `docs/07、V2重构/10-✅求职派用户偏好设置与多用户隔离实战.md` | 在 `05` 模块原位覆盖或新建第 `10` 篇 | `docs/05、多渠道网关与运行时内核篇/10-✅多租户配置热更新、工作空间隔离与双模存储设计.md` | 讲解租户级 `workspace/users/{userId}` 物理隔离、128 分段锁 + `ATOMIC_MOVE` 原子持久化以及本地缓存/可选 Redis 双模架构 |
| 12 | `docs/07、V2重构/12-✅求职派业务Agent体系设计与实现实战.md` | 在 `05` 模块原位覆盖或新建第 `11` 篇（吸收原 `04/16`） | `docs/05、多渠道网关与运行时内核篇/11-✅业务智能体扩展规范与进程内强类型协同契约实战.md` | 总结 `AbsBizAgent` 扩展范式、`PlanNotebook` 阶段推进能力与Agent间进程内强类型委托协同规范 |
| 13 | `docs/07、V2重构/05-✅求职派大模型交互监控设计与落地方案.md` | 移入 `07、商业化计费、安全护栏与评测通关篇` 原位覆盖或新建第 `03` 篇 | `docs/07、商业化计费、安全护栏与评测通关篇/03-✅全栈可观测性：基于跨线程上下文与OpenTelemetry-GenAI语义的追踪及成本归因.md` | 升级涵盖 `TransmittableThreadLocal` 跨异步上下文传递、Micrometer `gen_ai.*` 指标埋点、敏感凭据脱敏与 `aggregateOverview` SQL 聚合下推 |

---

### 清单二：【多篇合并精简】（多合一高密度整合，29 篇精简项并入主干）

原专栏在 `04、SpringAI篇` 与 `05、AI实战篇` 中存在大量篇幅不足千字的基础 API 演示与前后重复建设（例如 MCP 拆成 5 篇、LangGraph4J 拆成 3 篇、基础调用拆成 6 篇）。本次将全部碎片化章节高密度整合进 V3 核心主干篇目（覆盖 10 篇主线合篇 + 2 篇番外合篇，共 15 组归并关系，涉及蓝图中标记为【合并精简】的全部 29 篇原文件及对应主篇）。

> **语雀后台统一操作准则**：每组只需**保留序号最靠前的 1 篇语雀存量文档链接**，将其改名为新版标题、移入对应新模块分组并全量替换为新版正文；同组其余被吸收的重复子篇在语雀目录中**执行删除或隐藏下架**（下架明细已汇总至清单三第 3.1 节，方便逐条勾选）。

| 合并组 | 被整合的原目录文件清单 | 并入的 V3 新版精确文件路径 | 语雀链接保留与下架操作建议 | 整合增密要点 |
|---|---|---|---|---|
| **组 1** | `02/02-✅求职派本地开发说明手册.md`<br>`02/03-✅求职派大模型-DeepSeek接入.md` | `docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md` | 保留原 `02/02` 改名替换正文（见子表 1A#4）；**下架原 `02/03`** | 将仅 543 字的 DeepSeek 接入说明融入本地启动后的管理后台“LLM 供应商”可视化配置章节 |
| **组 2** | `03/00-✅求职派OpenClaw式多Agent架构总览.md`<br>`07/00-求职派V2重构：从单体应用到多Agent运行时.md` | `docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md` | 保留/新建 `03/01`（见子表 1B#1）；若语雀曾上架 **`07/00` 则下架** | 合并两篇架构导读，统一升级至 V3 多租户商业运行时全景视角 |
| **组 3** | `03/02-✅求职派应用架构设计-逐步拆解.md`<br>`03/03-✅求职派技术架构设计-逐步拆解.md`<br>`06/05-✅求职派中的技术栈全景解析.md` | `docs/03、架构篇/03-✅基于Spring-Modulith的模块化边界治理与双模技术架构.md` | **保留原 `03/02`** 改名为第 `03` 篇并替换正文；**下架原 `03/03`、`06/05`** | 清除“JDK17 + SpringBoot3 + FactExcel”等过时错误描述，结合 `@ApplicationModule`、`ModulithStructureTest` 与双模基础设施重写 |
| **组 4** | `04/01-✅️01.创建SpringAI工程.md`<br>`04/02-✅02.提示词的使用.md`<br>`04/05-✅05.大模型接入.md`（语雀名：`05.自定义大模型接入`）<br>`04/09-✅09.ChatClient使用说明.md`<br>`04/11-✅11.SpringAI接入图像模型.md`<br>`04/12-✅12.SpringAI接入多模态.md` | `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | **保留原 `04/01`** 改名并替换正文；**下架原 `04/02`、`04/05`、`04/09`、`04/11`、`04/12`（共 5 篇）** | 砍掉脚手架流水账，6 合 1 讲透 Spring AI 2.0 `ChatClient` 缓存复用、`providers/` 多厂商接入、提示词模板管理与招聘海报多模态视觉识别 |
| **组 5** | `04/03-✅03.结构化返回.md`<br>`05/06-✅解决大模型返回截断的问题.md` | `docs/04、SpringAI篇/02-✅结构化输出契约与超长批次自动二分防截断提取实战.md` | 保留原 `05/06` 移入 `04/02` 替换正文（见子表 1A#8），**下架原 `04/03`**（注：若希望保留 `04` 目录内原链接，也可保留 `04/03` 改名替换并下架 `05/06`，二选一保留 1 篇即可） | 将入门级 `BeanOutputConverter` 演示与生产级 `StructuredBatchExtractor` 超长截断自动二分拆批恢复融为一篇硬核实战 |
| **组 6** | `04/06-✅06.工具调用FunctionCall.md`<br>`04/10-✅10.Advisor实现能力增强.md`<br>`05/02-✅求职派实现FunctionCall.md` | `docs/04、SpringAI篇/03-✅CallAdvisor与StreamAdvisor拦截体系及ToolContext工具调用机制.md` | **保留原 `04/06`** 改名为第 `03` 篇并替换正文；**下架原 `04/10`、`05/02`** | 3 合 1 系统拆解同步 `CallAdvisor`、响应式 `StreamAdvisor` 拦截顺序，以及基于 `ToolCallback` 与 `ToolContext` 传递租户身份的机制 |
| **组 7** | `04/07-✅07.实现一个MCPServer.md`<br>`04/08-✅08.支持鉴权的MCPServer.md`<br>`04/13-✅13.支持MCP Client.md`<br>`05/07-✅实现一个求职派MCPServer.md`<br>`05/08-✅求职派通过MCP Client调用外部服务.md` | `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | **保留原 `04/07`** 改名为第 `04` 篇并替换正文；**下架原 `04/08`、`04/13`、`05/07`、`05/08`（共 4 篇）** | 消除 5 篇高度重叠的 MCP 教程，升级为 `jc_mcp_` 前缀 `SHA-256` 哈希查表鉴权、分钟级限流 Server 与外部异步 Client 协同实战 |
| **组 8** | `04/04-✅04.上下文管理.md`（语雀名：`04.聊天上下文`）<br>+ 原 `07/10` 记忆管理部分 | `docs/05、多渠道网关与运行时内核篇/05-✅上下文工程实战：预算槽位裁剪、滑动窗口摘要与查询感知情景记忆.md` | 新正文落位 `05/05`（见子表 1B#6）；**下架语雀原 `04/04`** | 废除原电报式罗列草稿，结合 `ContextBudgetAdvisor`、Prefix Cache 静态前缀排序与情景记忆完整展开 |
| **组 9** | `07/08-✅求职派消息路由与多轮对话状态管理实战.md`<br>`07/11-✅求职派系统命令与CLI交互机制实战.md` | `docs/05、多渠道网关与运行时内核篇/07-✅三级混合意图识别、角色权限强制鉴权与会话状态绑定实战.md` | 保留/新建 `05/07`（见子表 1B#8）；若语雀曾上架 **`07/11` 则下架** | 将系统命令分发器 `SystemCommandDispatcher`（`/help`、`/agents`、`/match`、`/interview` 等）作为 L0 确定性路由层并入三级意图路由篇 |
| **组 10** | `04/16-✅16.从0到1创建一个Agent.md`<br>`07/12-✅求职派业务Agent体系设计与实现实战.md` | `docs/05、多渠道网关与运行时内核篇/11-✅业务智能体扩展规范与进程内强类型协同契约实战.md` | 新正文落位 `05/11`（见子表 1B#12）；**下架语雀原 `04/16`** | 统一至 `AbsBizAgent`、自动注册发现与新增求职业务 Agent的生产级扩展规范 |
| **组 11** | `04/14-✅14.LangGraph4j创建多Agent.md`<br>`04/15-✅15.LangGraph4J实现Agent路由.md`<br>`05/09-✅LangGraph4J构建求职派Agent.md` | `docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md` | **保留原 `04/14`** 移入 `06` 模块第 `06` 篇改名并替换正文；**下架原 `04/15`、`05/09`** | 告别内存玩具图演示，3 合 1 升级为 `JpaCheckpointSaver` MySQL 持久化快照、置信度条件分流、`interruptBefore` 挂起与 `GraphInput.resume()` 恢复入库 |
| **组 12** | `06/02-✅场景1：服务重启会导致MCP连接会话丢失.md`<br>`06/03-✅问题2：MCP Server上下文信息丢失.md` | `docs/07、商业化计费、安全护栏与评测通关篇/05-✅生产高可用复盘：MCP会话断连恢复、Webhook幂等与状态图容灾.md` | 保留原 `06/02` 移入 `07/05` 替换正文（见子表 1A#10）；**下架原 `06/03`** | 将两篇零散故障问答合并扩展为覆盖 MCP 断连恢复、跨线程上下文保持、Webhook 幂等与状态图容灾的高可用复盘专篇 |
| **组 13** | `06/01-AI面试题预测.md`<br>`06/04-✅大模型应用开发-面试题篇.md` | `docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md` | 保留原 `06/04` 移入 `07/06` 替换正文（见子表 1A#11）；**下架 10 行空壳 `06/01`** | 废除仅 10 行的空壳旧稿，全量吸收进终极面试深挖通关篇 |
| **组 14（番外）** | `05/12-✅AI大模型应用开发：MCP自动发布校招信息到公众号推文.md`<br>`05/13-✅AI大模型应用开发：集成阿里云百炼实现公众号自动发文.md` | `docs/08、番外与工程效能篇/02-✅内容运营自动化：基于MCP与百炼自动生成发布校招公众号推文.md` | **保留原 `05/12`** 移入 `08` 模块第 `02` 篇改名替换正文；**下架原 `05/13`** | 合并两篇同主题运营自动化文章，剔除重复平台配置截图流水账 |
| **组 15（番外）** | `05/15-✅GitHub Actions + AI 实现 PR 自动代码审核实战.md`<br>`05/16-✅AI代码生成统计：用Git元数据量化AI编码占比.md` | `docs/08、番外与工程效能篇/04-✅研发效能番外：GitHub-Actions集成AI代码审查与研发度量.md` | 若语雀已上架则保留 `05/15` 移入 `08/04` 替换正文（未上架则新建 `08/04`）；若语雀曾上架 **`05/16` 则下架** | 将 CI 自动代码审查与 Git 编码度量合并为一篇完整的研发效能番外 |

---

### 清单三：【冗余旧稿移除下线 & 移入 `08、番外与工程效能篇`】

#### 3.1 语雀后台需勾选删除/隐藏下架的冗余与废稿明细（共 29 项）

以下 **29 个语雀旧目录项**（包含 4 篇早已脱离仓库源码的早期历史旧稿、1 篇 10 行空壳草稿、24 个已在清单二中被主干篇目完整吸收的重复子条目）在完成清单一与清单二的主篇更新后，可对照标题在语雀后台逐项勾选删除或隐藏下架：

**（A）早期已脱离代码的语雀残余旧稿（4 项，`yuque-export-index.md` 存留但代码早已重构移除）**
1. `05、AI实战篇 / 01-✅求职派Spring AI集成实战`（早期 Spring AI 1.x 单体集成草稿，已被 V3 `04/01` 与 `05/03` 取代）
2. `05、AI实战篇 / 03-✅求职派接入讯飞大模型实战`（仓库已统一至 `providers/` 模块化架构，不再单独维护旧版讯飞专篇）
3. `05、AI实战篇 / 04-✅以OpenAPI方式接入讯飞大模型实战`（同上，已由 `providers/openai` 通用 OpenAI 兼容协议接入覆盖）
4. `05、AI实战篇 / 05-✅求职派多模型集成实战`（已被 V3 `04/01` 多供应商接入与 `05/03` 分级容灾网关取代）

**（B）无实质正文的历史空壳草稿（1 项）**
5. `06、面试 / 01-AI面试题预测`（原文仅 10 行提纲无正文，核心命题已由 V3 `06/03` 模拟面试官与 `07/06` 高频面试全解覆盖）

**（C）清单二多合一整合后多余的重复子条目（24 项，干货均已并入对应主篇）**
6. `02、工程篇 / 03-✅求职派大模型-DeepSeek接入`（已并入 `02/02`）
7. `03、架构篇 / 03-✅求职派技术架构设计-逐步拆解`（已并入 `03/03`，主链接保留原 `03/02`）
8. `06、面试 / 05-✅求职派中的技术栈全景解析`（已并入 `03/03`）
9. `04、SpringAI篇 / 02-✅02. 提示词的使用`（已并入 `04/01`，主链接保留原 `04/01`）
10. `04、SpringAI篇 / 05-✅05.自定义大模型接入`（原 Git 名 `05.大模型接入`，已并入 `04/01`）
11. `04、SpringAI篇 / 09-✅09.ChatClient使用说明`（已并入 `04/01`）
12. `04、SpringAI篇 / 11-✅11.SpringAI接入图像模型`（已并入 `04/01`）
13. `04、SpringAI篇 / 12-✅12.SpringAI接入多模态`（已并入 `04/01`）
14. `04、SpringAI篇 / 03-✅03. 结构化返回`（已并入 `04/02`，主链接保留原 `05/06`；若选择保留 `04/03` 则改为下架 `05/06`）
15. `04、SpringAI篇 / 10-✅10.Advisor实现能力增强`（已并入 `04/03`，主链接保留原 `04/06`）
16. `05、AI实战篇 / 02-✅求职派实现Function Call`（已并入 `04/03`）
17. `04、SpringAI篇 / 08-✅08.支持鉴权的MCP Server`（已并入 `04/04`，主链接保留原 `04/07`）
18. `04、SpringAI篇 / 13-✅13.支持MCP Client`（已并入 `04/04`）
19. `05、AI实战篇 / 07-✅实现一个求职派MCP Server`（已并入 `04/04`）
20. `05、AI实战篇 / 08-✅求职派通过MCP Client调用外部服务`（已并入 `04/04`）
21. `04、SpringAI篇 / 04-✅04.聊天上下文`（原 Git 名 `04.上下文管理`，已并入 `05/05`）
22. `04、SpringAI篇 / 16-✅16.从0到1创建一个Agent`（已并入 `05/11`）
23. `04、SpringAI篇 / 15-✅15.LangGraph4J实现Agent路由`（已并入 `06/06`，主链接保留原 `04/14`）
24. `05、AI实战篇 / 09-✅LangGraph4J构建求职派Agent`（已并入 `06/06`）
25. `06、面试 / 03-✅问题2：MCP Server上下文信息丢失`（已并入 `07/05`，主链接保留原 `06/02`）
26. `05、AI实战篇 / 13-✅AI大模型应用开发：集成阿里云百炼实现公众号自动发文`（已并入 `08/02`，主链接保留原 `05/12`）
27. `05、AI实战篇 / 16-✅AI代码生成统计：用Git元数据量化AI编码占比`（若语雀曾同步则下架，已并入 `08/04`）
28. `07、V2重构 / 00-求职派V2重构：从单体应用到多Agent运行时`（若语雀曾同步则下架，已并入 `03/01`）
29. `07、V2重构 / 11-✅求职派系统命令与CLI交互机制实战`（若语雀曾同步则下架，已并入 `05/07`）

> **本地仓库同步清理状态说明**：本地 `docs/` 已物理移除旧目录 `05、AI实战篇`、`06、面试`、`07、V2重构`（待以上语雀条目迁移与下架完毕后，同步删除语雀后台对应的空分组）；原散落在 `docs/` 下的 8 份历史过程设计草稿（`agent_up.md`、`mcp-assistant-validation.md`、`optimization-plan.md`、`plan.md`、`yuque-export-index.md`、`采集源管理与采集工作台重构计划.md`、`intent/README.md`、`soul/agent-soul-info-design.md`）已统一归入 `docs/archive/` 存档备查，不再混入正式教程目录。

#### 3.2 移出核心主线、归入 `08、番外与工程效能篇` 清单（6 篇旧文重整为 4 篇番外）

为保证前七大模块聚焦多租户Agent运行时、求职核心引擎与商业化高可用底座，前端工作台、内容运营自动化、内推广场与 CI 研发效能相关共 6 篇旧文统一收拢重构为第 `08` 模块的 4 篇番外教程：

| 番外序号 | 原目录文件（`8e3793e`） | 语雀处置方式 | V3 新版精确文件路径 | 重构要点说明 |
|---|---|---|---|---|
| 1 | `05/10-✅借助AI开发求职派智能体前端.md` | 将语雀原 `05/10` 移入 `08` 模块第 `01` 篇并改名替换全文 | `docs/08、番外与工程效能篇/01-✅Next.js-15工作台与流式工具调用卡片前端实现解析.md` | 结合 `ui-react/` 真实组件深入解析 `ChatDialog`、`ThinkingBlock`、`ToolCallBlock` 与草稿证据卡片渲染机制 |
| 2 | `05/12-✅AI大模型应用开发：MCP自动发布校招信息到公众号推文.md`<br>+ `05/13-✅...集成阿里云百炼实现公众号自动发文.md` | 保留语雀原 `05/12` 移入 `08` 模块第 `02` 篇改名替换全文，下架 `05/13` | `docs/08、番外与工程效能篇/02-✅内容运营自动化：基于MCP与百炼自动生成发布校招公众号推文.md` | 2 合 1 梳理校招岗位汇总、百炼文案生成与外部公众号 MCP 发布完整流程 |
| 3 | `05/14-✅VibeCoding实战：内推广场功能实现.md` | 将语雀原 `05/14` 移入 `08` 模块第 `03` 篇并改名替换全文 | `docs/08、番外与工程效能篇/03-✅内推广场与AI辅助全栈功能迭代实战.md` | 以内推广场前后端交付为例示范规范化 AI 辅助全栈开发与数据库 Liquibase 演进步骤 |
| 4 | `05/15-✅GitHub Actions + AI 实现 PR 自动代码审核实战.md`<br>+ `05/16-✅AI代码生成统计：用Git元数据量化AI编码占比.md` | 若语雀已发 `05/15` 则移入 `08` 模块第 `04` 篇改名替换（未发则新建），下架 `05/16` | `docs/08、番外与工程效能篇/04-✅研发效能番外：GitHub-Actions集成AI代码审查与研发度量.md` | 2 合 1 整合 GitHub Actions 自动化 PR 审查工作流与 Git 元数据研发度量统计 |

---

### 清单四：【需要重点重新同步给球友的篇目与星球发帖节奏建议】

语雀后台更新完毕后，球友并不需要从头通读全部 40 篇文章。建议在知识星球重点筛选出 **7 篇此前未曾收录的全新重磅篇目**、**6 篇底层环境与核心架构发生根本变化的颠覆式重写篇目**，以及**按需成套补齐的Harness专题**，分批向球友精准推送。

#### 4.1 全新重磅新增篇（共 7 篇，此前语雀与旧仓库均未收录，必发帖主推）

这 7 篇教程承载了求职派 V3 最具差异化竞争力的求职业务深度、商业 SaaS 计费与量化评测证据，是球友拉开简历档次的核心素材：
1. **`docs/06、求职核心业务与状态图治理篇/02-✅人岗匹配与差距诊断智能体实战：基于结构化输出的四维评估与补强建议.md`**：详解 `JobMatchAgent`（`/match`）如何联合用户三层画像与结构化岗位详情产出硬门槛核验、0~100 匹配分、短板缺口与简历补强方案，并写入个人投递看板。
2. **`docs/06、求职核心业务与状态图治理篇/03-✅VIP专享状态化模拟面试官实战：基于计划笔记与情景记忆的分阶段深挖追问.md`**：拆解 `MockInterviewAgent`（`/interview`）如何通过 `PlanNotebook` 驱动四阶段结构化追问，并将暴露的知识薄弱点写入 `FileSystemEpisodicMemory` 供后续复习唤醒。
3. **`docs/06、求职核心业务与状态图治理篇/04-✅多租户个人投递看板与增量岗位订阅雷达：从被动查询到跨IM通道主动触达.md`**：剖析 `user_job_application` 九阶段投递漏斗、JobRunr 租户命名隔离、`last_pushed_oc_id` 增量扫描游标与跨 IM 通道失败自动回退推送。
4. **`docs/06、求职核心业务与状态图治理篇/05-✅高可靠网页采集工程：Playwright有界上下文并发池、SSRF防护与反爬优雅降级.md`**：手把手拆解 `BrowserContextPool` 并发无痕隔离、`UrlSafetyValidator` 内网与云元数据拦截、`route("**/*")` 重定向防护以及反爬 `CrawlDegradedResult` 降级机制。
5. **`docs/07、商业化计费、安全护栏与评测通关篇/01-✅AI-SaaS商业计费实战：微信支付V3联动三阶段幂等Token配额账本与FinOps治理.md`**：详解微信支付 V3 回调联动 `user_quota_account` 多桶扣减优先级、`@Version` 乐观锁并发预占以及 `quota_ledger` 唯一索引保障 `RESERVE/SETTLE/RELEASE/GRANT` 四类动作高并发幂等。
6. **`docs/07、商业化计费、安全护栏与评测通关篇/02-✅生产级双层安全护栏：间接提示词注入防御与岗位链接零幻觉核验.md`**：聚焦公网Agent安全痛点，讲解外部 JD `<untrusted_content>` 隔离、恶意提示词阻断以及基于当轮 `ToolContext` 真实召回集合的岗位 URL 白名单防幻觉核验。
7. **`docs/07、商业化计费、安全护栏与评测通关篇/04-✅告别凭感觉调提示词：构建100题求职基准离线评测集量化驱动迭代.md`**：完整呈现 4 套黄金数据集共 100 题 `JobClawOfflineEvalSuiteTest` 的构建方法与对比数据（含 `Recall@10` 从 `79.17%` 提升至 `100.00%`、`NDCG@10` 从 `75.15%` 提升至 `98.52%` 的实测推导过程）。

#### 4.2 工程环境与核心架构颠覆式重写篇（共 6 篇，老球友必读防踩坑）

对于此前已经拉过 V1/V2 代码或已把求职派写进简历的老球友，若继续沿用旧记忆本地启动项目或参加面试，极易在数据库配置、表结构与技术栈细节上踩坑，须在星球帖中明确提醒重读以下 6 篇：
1. **`docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md`（置顶提醒）**：仓库已全面移除 H2 数据库，拉取最新 `main` 分支后须在 `.env` 配置本地 MySQL 8 账号密码（`DATABASE_USERNAME=root` 等），由 `createDatabaseIfNotExist=true` 与 Liquibase 自动建库建表，切勿再按旧习惯寻找 `.mv.db` 或 `sa` 默认账号。
2. **`docs/01、开篇/02-✅校招与社招如何把求职派写进简历：职责拆解与量化指标指南.md`**：已按 V3 真实架构重写三套校招、社招与 AI 应用岗位简历模板，清除了旧稿中与代码不符的中间件名称，补齐经得起追问的 100 题离线评测与高并发账本压测指标。
3. **`docs/03、架构篇/04-✅求职派核心数据库与多租户账本表结构设计.md`**：新增 6 张核心商业与状态图持久化表（`user_job_application`、`user_quota_account`、`quota_ledger`、`langgraph_checkpoint`、`draft_hitl_review`、`mcp_api_token`）及 `oc_info` 结构化扩展字段，准备数据库设计追问的球友需同步更新认知。
4. **`docs/06、求职核心业务与状态图治理篇/01-✅告别SQL-LIKE：基于Lucene-9混合检索、RRF融合与Rerank的岗位推荐引擎.md`**：岗位推荐底层已从 JPA SQL `LIKE` 升级为本地持久化 Apache Lucene `9.12.3` 混合检索引擎，面试讲述检索方案时以此篇为准。
5. **`docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md`**：采集工作流已从内存无状态图升级为 `JpaCheckpointSaver` 持久化 Checkpoint + 置信度评分分流 + 人工断点审批后 `GraphInput.resume()` 恢复入库。
6. **`docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md`**：汇总 2026 届校招与社招一线大厂针对多租户 Agent 运行时、上下文缓存、混合检索、配额幂等与护栏安全的连环追问标准拆解。

#### 4.3 Harness专题成套补齐提示（11 篇）

由于语雀导出索引 `yuque-export-index.md` 生成时间早于原 `07、V2重构` 目录，若语雀线上知识库此前尚未全量上架原 V2 重构系列，建议借本次同步将 **`05、多渠道网关与运行时内核篇`（`01`~`11` 共 11 篇）** 作为完整的“多渠道网关与多租户 Agent Harness”专题一次性补齐上架，并在星球通知中作为进阶必读专题推介。

#### 4.4 知识星球分批同步节奏与通知要点建议

为避免一次性抛出 40 篇长文造成球友阅读过载，建议按“先保本地顺利启动与简历焕新，再推业务与检索硬核升级，最后推商业计费护栏与面试冲刺”分四批发帖同步：
- **第一批（工程升级公告 + 本地启动排障 + 新版简历指南）**：同步 `01/01`、`01/02`、`02/01`~`02/03`、`03/01`~`03/04`。发帖核心提醒老球友拉取新代码后更新 `.env` 切换至本地 MySQL 8 + Liquibase 启动方式，并引导正在改简历的球友对照新版 `01/02` 替换旧版项目描述。
- **第二批（多渠道网关与Harness + Spring AI 2.0 精讲专题）**：同步 `04/01`~`04/04` 与 `05/01`~`05/11`。重点推介自研响应式 `ReActAdvisor`、`LuceneDynamicToolAdvisor` 动态裁剪工具 Schema、六槽位固定前缀 `ContextBudgetAdvisor` 以及 `SHA-256` 令牌鉴权 MCP Server，帮助主打后端架构的球友吃透内核源码。
- **第三批（求职业务核心升级：Lucene 9 混合检索 + 匹配/面试双 Agent + 断点审批状态图）**：同步 `06/01`~`06/06`。主推 Lucene 9 BM25 + HNSW + RRF + Rerank 检索升级、`JobMatchAgent` 四维诊断、`MockInterviewAgent` VIP 分阶段追问以及 LangGraph4J 持久化 Checkpoint人工审批，展示项目从“单一搜岗工具”到“完整求职 Agent平台”的跃迁。
- **第四批（商业化计费账本 + 双层安全围栏 + 100 题离线评测 + 2026 大厂面试通关）**：同步 `07/01`~`07/06`（附带 `08/01`~`08/04` 番外上新说明）。重点拆解微信支付联动三阶段幂等配额账本、防提示词注入与防链接幻觉双层护栏、100 题 JUnit 5 离线基准评测集数据来源，最后用 `07/06` 高频面试深挖全解收官助阵球友面试拿 Offer。

---

### 附录：JobClaw V3 八大模块 40 篇正式教程终态目录总表（语雀排版核对基准）

完成清单一至清单三的全部操作后，语雀知识库目录顺序与本地仓库磁盘路径应与下表 40 篇文件严格一致：

| 模块分组 | 篇序 | 本地仓库精确文件路径（`HEAD = 0d33779`） | 来源性质 |
|---|---|---|---|
| **01、开篇** | 01 | `docs/01、开篇/01-✅求职派是什么：商业级多租户求职智能体全景解析.md` | 原位重写 |
| **01、开篇** | 02 | `docs/01、开篇/02-✅校招与社招如何把求职派写进简历：职责拆解与量化指标指南.md` | 颠覆重写 |
| **02、工程篇** | 01 | `docs/02、工程篇/01-✅求职派前置环境与双模工程结构说明.md` | 原位重写 |
| **02、工程篇** | 02 | `docs/02、工程篇/02-✅基于MySQL-8与Liquibase的本地一键启动及多环境联调手册.md` | 合并颠覆重写 |
| **02、工程篇** | 03 | `docs/02、工程篇/03-✅求职派生产环境部署手册（MySQL+可选Redis+Playwright容器化）.md` | 原位重写 |
| **03、架构篇** | 01 | `docs/03、架构篇/01-✅求职派OpenClaw式多租户运行时架构总览.md` | 合并升级重写 |
| **03、架构篇** | 02 | `docs/03、架构篇/02-✅求职派SaaS商业体系与核心求职业务架构设计.md` | 原位重写 |
| **03、架构篇** | 03 | `docs/03、架构篇/03-✅基于Spring-Modulith的模块化边界治理与双模技术架构.md` | 3 合 1 重写 |
| **03、架构篇** | 04 | `docs/03、架构篇/04-✅求职派核心数据库与多租户账本表结构设计.md` | 颠覆重写 |
| **04、SpringAI篇** | 01 | `docs/04、SpringAI篇/01-✅Spring-AI-2.0核心抽象与多供应商提示词工程实战.md` | 6 合 1 重写 |
| **04、SpringAI篇** | 02 | `docs/04、SpringAI篇/02-✅结构化输出契约与超长批次自动二分防截断提取实战.md` | 2 合 1 重写 |
| **04、SpringAI篇** | 03 | `docs/04、SpringAI篇/03-✅CallAdvisor与StreamAdvisor拦截体系及ToolContext工具调用机制.md` | 3 合 1 重写 |
| **04、SpringAI篇** | 04 | `docs/04、SpringAI篇/04-✅企业级MCP双向集成：SHA-256令牌鉴权Server与外部Client协同.md` | 5 合 1 重写 |
| **05、多渠道网关与Harness篇** | 01 | `docs/05、多渠道网关与运行时内核篇/01-✅多端IM通道层设计：微信ClawBot、钉钉、飞书与WebSocket统一适配.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 02 | `docs/05、多渠道网关与运行时内核篇/02-✅事件驱动消息总线与IM-Webhook重复推送幂等治理.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 03 | `docs/05、多渠道网关与运行时内核篇/03-✅三级大模型调用体系与免费-VIP分级模型容灾网关设计.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 04 | `docs/05、多渠道网关与运行时内核篇/04-✅自研同步与响应式流式ReAct循环及中间件生命周期拦截实战.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 05 | `docs/05、多渠道网关与运行时内核篇/05-✅上下文工程实战：预算槽位裁剪、滑动窗口摘要与查询感知情景记忆.md` | 合并升级重写 |
| **05、多渠道网关与Harness篇** | 06 | `docs/05、多渠道网关与运行时内核篇/06-✅插件自动装配、Lucene动态工具按需挂载与多租户工具权限沙箱.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 07 | `docs/05、多渠道网关与运行时内核篇/07-✅三级混合意图识别、角色权限强制鉴权与会话状态绑定实战.md` | 2 合 1 升级重写 |
| **05、多渠道网关与Harness篇** | 08 | `docs/05、多渠道网关与运行时内核篇/08-✅三层动态用户画像渐进采集与增量更新实战.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 09 | `docs/05、多渠道网关与运行时内核篇/09-✅基于JobRunr的多租户持久化任务调度与命名隔离实战.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 10 | `docs/05、多渠道网关与运行时内核篇/10-✅多租户配置热更新、工作空间隔离与双模存储设计.md` | V2 升级重写 |
| **05、多渠道网关与Harness篇** | 11 | `docs/05、多渠道网关与运行时内核篇/11-✅业务智能体扩展规范与进程内强类型协同契约实战.md` | 2 合 1 升级重写 |
| **06、求职核心业务与状态图治理篇** | 01 | `docs/06、求职核心业务与状态图治理篇/01-✅告别SQL-LIKE：基于Lucene-9混合检索、RRF融合与Rerank的岗位推荐引擎.md` | 颠覆重写 |
| **06、求职核心业务与状态图治理篇** | 02 | `docs/06、求职核心业务与状态图治理篇/02-✅人岗匹配与差距诊断智能体实战：基于结构化输出的四维评估与补强建议.md` | **全新新增** |
| **06、求职核心业务与状态图治理篇** | 03 | `docs/06、求职核心业务与状态图治理篇/03-✅VIP专享状态化模拟面试官实战：基于计划笔记与情景记忆的分阶段深挖追问.md` | **全新新增** |
| **06、求职核心业务与状态图治理篇** | 04 | `docs/06、求职核心业务与状态图治理篇/04-✅多租户个人投递看板与增量岗位订阅雷达：从被动查询到跨IM通道主动触达.md` | **全新新增** |
| **06、求职核心业务与状态图治理篇** | 05 | `docs/06、求职核心业务与状态图治理篇/05-✅高可靠网页采集工程：Playwright有界上下文并发池、SSRF防护与反爬优雅降级.md` | **全新新增** |
| **06、求职核心业务与状态图治理篇** | 06 | `docs/06、求职核心业务与状态图治理篇/06-✅LangGraph4J持久化检查点与飞书卡片人工断点审批实战.md` | 3 合 1 颠覆重写 |
| **07、商业化计费、安全围栏与评测通关篇** | 01 | `docs/07、商业化计费、安全护栏与评测通关篇/01-✅AI-SaaS商业计费实战：微信支付V3联动三阶段幂等Token配额账本与FinOps治理.md` | **全新新增** |
| **07、商业化计费、安全围栏与评测通关篇** | 02 | `docs/07、商业化计费、安全护栏与评测通关篇/02-✅生产级双层安全护栏：间接提示词注入防御与岗位链接零幻觉核验.md` | **全新新增** |
| **07、商业化计费、安全围栏与评测通关篇** | 03 | `docs/07、商业化计费、安全护栏与评测通关篇/03-✅全栈可观测性：基于跨线程上下文与OpenTelemetry-GenAI语义的追踪及成本归因.md` | V2 升级重写 |
| **07、商业化计费、安全围栏与评测通关篇** | 04 | `docs/07、商业化计费、安全护栏与评测通关篇/04-✅告别凭感觉调提示词：构建100题求职基准离线评测集量化驱动迭代.md` | **全新新增** |
| **07、商业化计费、安全围栏与评测通关篇** | 05 | `docs/07、商业化计费、安全护栏与评测通关篇/05-✅生产高可用复盘：MCP会话断连恢复、Webhook幂等与状态图容灾.md` | 2 合 1 重写 |
| **07、商业化计费、安全围栏与评测通关篇** | 06 | `docs/07、商业化计费、安全护栏与评测通关篇/06-✅2026大厂Java+AI高频面试深挖全解：以求职派架构演进为例.md` | 2 合 1 颠覆重写 |
| **08、番外与工程效能篇** | 01 | `docs/08、番外与工程效能篇/01-✅Next.js-15工作台与流式工具调用卡片前端实现解析.md` | 移入番外重写 |
| **08、番外与工程效能篇** | 02 | `docs/08、番外与工程效能篇/02-✅内容运营自动化：基于MCP与百炼自动生成发布校招公众号推文.md` | 2 合 1 番外 |
| **08、番外与工程效能篇** | 03 | `docs/08、番外与工程效能篇/03-✅内推广场与AI辅助全栈功能迭代实战.md` | 移入番外重写 |
| **08、番外与工程效能篇** | 04 | `docs/08、番外与工程效能篇/04-✅研发效能番外：GitHub-Actions集成AI代码审查与研发度量.md` | 2 合 1 番外 |
