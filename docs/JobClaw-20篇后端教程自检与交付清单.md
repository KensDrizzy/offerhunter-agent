# JobClaw 20 篇纯后端专栏（开篇词 / 工程篇 / 大厂篇 / 面试篇）自检与交付总单

| 篇序 | 稿件路径 | 正文中文字数 | 截图/配图项数 | check_prose / wording_rules |
|---|---|---|---|---|
| 01 | `docs/01、开篇词/01-求职派是什么.md` | 6985 | 7 | PASS (0 需要修改) |
| 02 | `docs/01、开篇词/02-求职派的学习路线.md` | 7847 | 10 | PASS (0 需要修改) |
| 03 | `docs/01、开篇词/03-求职派如何写简历.md` | 9215 | 9 | PASS (0 需要修改) |
| 04 | `docs/02、工程篇/04-获取源码和教程权限.md` | 5791 | 7 | PASS (0 需要修改) |
| 05 | `docs/02、工程篇/05-求职派的前置环境安装.md` | 6139 | 12 | PASS (0 需要修改) |
| 06 | `docs/02、工程篇/06-本地部署求职派.md` | 7201 | 13 | PASS (0 需要修改) |
| 07 | `docs/02、工程篇/07-Docker部署求职派.md` | 6649 | 9 | PASS (0 需要修改) |
| 08 | `docs/03、大厂篇/08-求职派需求分析.md` | 9053 | 11 | PASS (0 需要修改) |
| 09 | `docs/03、大厂篇/09-求职派整体设计方案.md` | 8706 | 14 | PASS (0 需要修改) |
| 10 | `docs/03、大厂篇/10-多端IM-Gateway与意图路由模块设计方案.md` | 11673 | 12 | PASS (0 需要修改) |
| 11 | `docs/03、大厂篇/11-Agent运行时内核、Prefix-Cache与流式ReAct模块设计方案.md` | 9986 | 19 | PASS (0 需要修改) |
| 12 | `docs/03、大厂篇/12-Lucene-9混合检索与求职核心双智能体模块设计方案.md` | 10222 | 12 | PASS (0 需要修改) |
| 13 | `docs/03、大厂篇/13-受控网页采集与LangGraph4J断点审批模块设计方案.md` | 10468 | 14 | PASS (0 需要修改) |
| 14 | `docs/03、大厂篇/14-商业配额计费、双向MCP、双层护栏与测评集模块设计方案.md` | 9218 | 11 | PASS (0 需要修改) |
| 15 | `docs/03、大厂篇/15-求职派库表设计.md` | 13238 | 10 | PASS (0 需要修改) |
| 16 | `docs/03、大厂篇/16-求职派接口文档.md` | 7101 | 9 | PASS (0 需要修改) |
| 17 | `docs/04、面试篇/17-架构设计与多端IM-Gateway面试题预测.md` | 12055 | 11 | PASS (0 需要修改) |
| 18 | `docs/04、面试篇/18-Agent运行时、Prefix-Cache与流式ReAct面试题预测.md` | 11495 | 14 | PASS (0 需要修改) |
| 19 | `docs/04、面试篇/19-Lucene-9混合检索与LangGraph4J状态图面试题预测.md` | 12788 | 8 | PASS (0 需要修改) |
| 20 | `docs/04、面试篇/20-商业配额计费、双层安全护栏与量化评测面试题预测.md` | 14861 | 10 | PASS (0 需要修改) |

合计 20 篇纯后端教程，总计正文中文字数 **190691** 字。

## 第 01 篇交付明细（`docs/01、开篇词/01-求职派是什么.md`）

**候选标题（5 个）**：
- 求职派 JobClaw 项目是什么，商业级多租户 AI Agent 后端实战教程
- 肝了几个月，求职派 JobClaw 多租户 AI Agent 项目正式交付
- 告别调用接口玩具 Demo，Java 21 + Spring AI 2.0 商业级多租户求职 Agent 实战
- 对标 OpenClaw，求职派多端 IM Gateway 与混合检索 Agent 平台全景解析
- 秋招春招简历王牌，求职派 JobClaw 后端架构与 20 篇实战专栏导读

**截图来源与待操作占位符清单**：
- 【截图：星球AI实战项目矩阵分工与求职派四大主场图；风格：whiteboard】
- 【截图：求职派V3后端完整架构与双主线流转全景图；风格：whiteboard】
- 【截图：四端IM-Gateway入站msgId幂等拦截与跨通道降级推送泳道图；风格：swimlane】
- 【截图：VIP四阶段状态化模拟面试推进与盲区写入情景记忆流程图；风格：three-layer】
- 【截图：100题离线基准评测套件四维指标看板；风格：data-board】
- 【截图：Lucene-9混合检索双路召回与RRF融合精排架构图；风格：three-layer】
- 【截图：跨线程GenAI可观测指标采集与SQL聚合下推性能对比图；风格：data-board】

**核心技术机制与数据事实出处清单**：
- pom.xml：6大父模块共22个Maven子工程，Java 21 + Spring Boot 4.0.5 + Spring AI 2.0.0-M4
- app/src/main/resources/db/changelog/db.changelog-master.xml：31条Liquibase变更集管理28张MySQL 8库表
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java：100题离线评测集（Recall@5 76.11% -> 98.33%）

## 第 02 篇交付明细（`docs/01、开篇词/02-求职派的学习路线.md`）

**候选标题（5 个）**：
- 求职派 JobClaw 学习路线，二十篇高密度后端实战通关指南
- 告别二倍速看视频，求职派 JobClaw 五步通关学习路线
- 怎么快速上手求职派 JobClaw，14 天突击与 21 天稳扎稳打计划表
- 求职派 JobClaw 纯后端实战怎么学，从跑通源码到吃透大厂面试题
- 二十篇干货啃透商业级多租户 Agent，求职派 JobClaw 学习指南

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/paicoding/5a40d7fcba0eba9eb866c63f147dbb3e.png（求职派工作台交互预览，复用归档实测 CDN 图）
- 【截图：本地一键启动求职派与五项核心功能实测清单卡；风格：checklist-card；截图目标：展示从配置.env启动MySQL与Liquibase到亲手体验搜岗、诊断、模拟面试与配额流水的核对步骤；关键词：MySQL8同构启动、斜杠命令体验、配额流水核对】（需生成信息图）
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629172700.png（求职派多模块分层关系，复用归档实测 CDN 图）
- 【截图：求职派6大父模块与22个Maven子工程单向依赖全景图；风格：whiteboard；截图目标：证明外围渠道、供应商、插件与业务 Agent均面向core层单向依赖且由app层统一装配；关键词：22个Maven模块、单向依赖、Spring-Modulith】（需生成信息图）
- https://cdn.paicoding.com/stutymore/10-advisor-chain-flow-20260725102641-2d1a5478.png（Spring AI Advisor 拦截管道执行流程，复用归档实测 CDN 图）
- 【截图：五大核心模块源码精读顺序与Advisor管道跟读路线图；风格：swimlane；截图目标：展示从IM网关路由、Prefix-Cache上下文管道到Lucene混合检索与双 Agent的代码追踪路径；关键词：源码跟读路线、Prefix-Caching、流式ReAct】（需生成信息图）
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083233.png（多环境同构数据库与工作空间文件组织，复用归档实测 CDN 图）
- 【截图：五大业务模块与MySQL核心库表及工作空间文件映射图；风格：three-layer；截图目标：展示代码模块、REST与MCP接口契约以及28张MySQL表与本地YAML文件的对应关系；关键词：库表映射、三阶段配额流水、持久化 Checkpoint】（需生成信息图）
- 【截图：JUnit5百题离线基准评测控制台输出与四维指标对比看板；风格：data-board；截图目标：证明30题意图、25题抽取、30题混合检索与15题安全围栏可一键复现量化指标；关键词：百题评测集、Recall与NDCG、基线对比】（需生成信息图）
- 【截图：从源码吸收到简历定稿与四大面试题库开口演练通关卡；风格：skill-card；截图目标：展示第03篇简历包装与第17至20篇四大面试题库的对应攻克重点及自测方法；关键词：简历去内部类名、四大面试题库、开口复述演练】（需生成信息图）

**核心技术机制与数据事实出处清单**：
- pom.xml：Java 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3、spring-ai-agent-utils 0.7.0、tool-search 2.0.1 及 app/core/channels/providers/plugins/agents 六大顶层模块组定义
- app/pom.xml、channels/pom.xml、providers/pom.xml、plugins/pom.xml、agents/pom.xml、core/pom.xml：全仓库共 22 个 Maven Reactor 项目、LangGraph4J 1.6.0-rc4、JobRunr 8.5.1、TransmittableThreadLocal 2.14.5、wechatpay-java 0.2.17、Guava 33.4.8-jre 及 dev/test/prod Maven Profile 配置
- docs/getting-started.md：MySQL 8 + Liquibase 全环境同构启动流程、8087 端口健康检查、50,000 每日免费 Token 配额、jc_mcp_ 令牌规范及 /help、/agents、/current、/match、/interview、/plan、/reset 斜杠命令清单
- app/src/main/resources/db/changelog/db.changelog-master.xml 与 docs/reports/2026-11-13-v3-validation.md：31 条 Liquibase 变更集、28 张库表（含 langgraph_checkpoint、draft_hitl_review、mcp_api_token 等）及 101 项 Reactor 测试通过记录
- app/src/test/java/com/git/hui/jobclaw/ModulithStructureTest.java：ApplicationModules.of(JobClawApplication.class).verify() 模块边界守护单测
- app/src/main/java/com/git/hui/jobclaw/user/dao/entity/QuotaLedgerEntity.java：quota_ledger 表 uk_quota_ledger_biz_phase (biz_id, phase) 唯一约束与预占、结算、释放、发放字段结构
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java 与 app/src/test/resources/eval/*.json：100 题离线基准评测集（30 题意图 90.00% 规则分流/100.00% 准确率、25 题二分防截断抽取、30 题混合检索 Recall@5 76.11%->98.33% / Recall@10 79.17%->100.00% / NDCG@10 75.15%->98.52%、15 题护栏 100.00% 拦截/0.00% 误伤）

## 第 03 篇交付明细（`docs/01、开篇词/03-求职派如何写简历.md`）

**候选标题（5 个）**：
- 求职派 JobClaw 项目如何写到简历上，校招社招与 AI Agent 五套实战写法
- 求职派实战项目怎么写进简历，从日常实习生到 AI Agent 研发五套模板
- 告别千人一面与虚假跑分，求职派 JobClaw 后端与 Agent 五套简历写法指南
- Java 后端与 AI Agent 简历项目写法，求职派 JobClaw 职责设计与量化指标拆解
- 手把手把求职派写进简历，五套岗位定制模板与大厂一面二面防翻车指南

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629172700.png（已有 CDN 图：求职派多模块分层关系）
- https://cdn.paicoding.com/paicoding/b2f65be7917bf744635e18bad42a4d52.png（已有 CDN 图：微信支付会员充值与订单状态流转）
- 【截图：求职派五套岗位简历写法选型矩阵看板；风格：skill-card；截图目标：展示不同求职阶段与目标岗位对应的核心模块取舍及技术重心；关键词：校招Java后端、社招商业架构、AI Agent专精】（需生成）
- 【截图：校招Java后端简历核心考点与工程模块映射图；风格：three-layer；截图目标：证明校招版简历把网关幂等、分段锁原子写、混合检索与乐观锁配额串成扎实后端证据；关键词：四端IM幂等、128分段锁、乐观锁配额】（需生成）
- 【截图：微信支付V3与三阶段乐观锁配额流水并发时序图；风格：swimlane；截图目标：展示12线程回调唯一入账与预占结算释放如何协同防范并发刷穿资损；关键词：预占冻结、唯一流水索引、乐观锁重试】（需生成）
- 【截图：六槽位Prefix-Caching上下文组装与流式ReAct拦截管道图；风格：whiteboard；截图目标：证明Agent运行时兼顾前缀缓存命中率、动态工具裁剪、流式推理与双层安全围栏；关键词：Prefix Cache、动态工具裁剪、Flux.publish流式ReAct】（需生成）
- 【截图：日常实习生精简版模块边界与高频考察点速览卡；风格：skill-card；截图目标：帮助准备时间有限的同学圈定高性价比模块组合并掌握真实排障细节；关键词：单调游标订阅、SHA-256令牌、进度保护回写】（需生成）
- 【截图：Lucene9混合检索与多词SQL基线30题评测对比看板；风格：data-board；截图目标：直观对比多词OR-LIKE基线与BM25加HNSW加RRF加精排在Recall与NDCG上的真实增益；关键词：Recall@5 98.33%、NDCG@10 98.52%、RRF倒数秩融合】（需生成）
- 【截图：求职派简历投递前四项自查与面试防穿帮核对清单；风格：checklist-card；截图目标：帮助球友在导出PDF简历前逐项核验类名脱敏、指标测试条件、场景差异化与本地实测证据；关键词：类名脱敏、测试条件透明、拒绝千人一面】（需生成）

**核心技术机制与数据事实出处清单**：
- 网关幂等去重：core/src/main/java/com/git/hui/jobclaw/core/channel/AbsChannel.java（Guava Cache 15 分钟窗口、maximumSize=50,000、putIfAbsent 拦截重复 msgId）
- 会话与情景记忆分段锁原子持久化：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/FileSystemChatMemoryRepository.java（Striped.lock(128) + .tmp 临时文件 + ATOMIC_MOVE）与 core/src/test/java/com/git/hui/jobclaw/core/agent/memory/MemoryConcurrencyAndContextBudgetTest.java（16 线程并发追加 32 条消息零丢失）
- 六槽位 Prefix Cache 上下文预算与超窗归档：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/ContextBudgetAdvisor.java（Layer 1~6 由静到动排序，摘要占动态预算 25%、情景记忆占剩余预算 30%）与 ConversationArchiveRepository.java
- 前置动态工具裁剪与流式 ReAct 引擎：core/src/main/java/com/git/hui/jobclaw/core/tools/LuceneDynamicToolAdvisor.java（候选工具 >8 时检索 Top-6 + CJK 二元组保底）与 core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java（Flux.publish 实时分流与聚合递归，最多 10 轮）
- 四阶段状态化模拟面试与真实模型流程验收：agents/mock-interview-agent/src/main/java/com/git/hui/jobclaw/agents/interview/MockInterviewAgent.java 与 docs/reports/2026-11-13-deepseek-real-flows.md（deepseek-flash 连续 31 次调用，271,630 输入 Token、29,191 输出 Token，匹配分 40 恢复至 90，看板保留 APPLIED 阶段）
- 本地持久化混合检索：plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java（Lucene 9.12.3、CJK Bigram 分词、八字段加权 BM25、IntPoint 薪资范围、KnnFloatVectorQuery HNSW 预过滤、RRF k=60 融合精排）
- 三阶段乐观锁配额流水与微信支付幂等：app/src/main/java/com/git/hui/jobclaw/user/service/JpaQuotaManager.java（PROPAGATION_REQUIRES_NEW、uk_quota_ledger_biz_phase、@Version 最多 8 次重试、RESERVE/SETTLE/RELEASE/GRANT，月卡发放 2,000,000 Token）
- 有界无痕浏览器并发池与全路径 SSRF 拦截：plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/BrowserContextPool.java（公平 Semaphore(4)、15 秒超时）与 UrlSafetyValidator.java（context.route 全请求及重定向拦截私网、云元数据与 IPv6 内嵌私网）
- 监控大盘 SQL 聚合下推与 MCP SHA-256 令牌：app/src/main/java/com/git/hui/jobclaw/llm/dao/repository/LlmInvocationRepository.java（aggregateOverview JPQL 条件聚合）与 app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenService.java（24 字节随机串、64 位 SHA-256 落库、HTTP 429 限流）
- 100 题离线基准与启动回归验证：app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java 与 docs/reports/2026-11-13-v3-validation.md（30 题意图准确率 100%/规则层 90%，25 题抽取 2 次截断二分恢复 100%，30 题检索 Recall@5 76.11%->98.33%、NDCG@10 75.15%->98.52%，15 题护栏 100% 拦截零误杀，MySQL 8.0.42 隔离库 31 条 Liquibase 记录与 28 张表）

## 第 04 篇交付明细（`docs/02、工程篇/04-获取源码和教程权限.md`）

**候选标题（5 个）**：
- 求职派源码与教程权限获取指南，22个后端模块与专栏导览
- 手把手解锁求职派JobClaw源码权限与20篇纯后端实战专栏
- 获取求职派源码和教程权限，摸清22个Maven模块与专栏地图
- 求职派工程篇开局指南，拉取V3主干源码与绑定技术派专栏权限
- 三分钟搞定求职派源码邀请审核、专栏解锁与Git同步规范

**截图来源与待操作占位符清单**：
- https://cdn.tobebetterjavaer.com/paicoding/047197ef09311d1be141530cbb5ab502.png（真实 CDN 图：知识星球首页第一个置顶帖【球友必看】入口）
- https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618084040.png（真实 CDN 图：求职派工程目录结构与模块分层展示）
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629172700.png（真实 CDN 图：求职派六大模块单向依赖分层关系）
- 【截图：求职派源码权限申请与协作者邀请确认流程；风格：swimlane；截图目标：展示从星球置顶帖填写编号与账号名、后台审核发邀请到点击确认获取克隆权限的完整步骤；关键词：置顶帖球友必看、邀请审核制、仓库读取权限】（需自行制作）
- 【截图：星球成员编号查询位置与技术派社区绑定解锁核对卡；风格：checklist-card；截图目标：展示知识星球App右上角名片查看纯数字编号、技术派授权登录与个人中心手动绑定的操作位置及状态校验；关键词：星球成员编号、技术派绑定、专栏解锁】（需自行制作）
- 【截图：求职派六大后端源码目录与20篇四大专栏分组对照导览图；风格：three-layer；截图目标：展示core、channels、providers、plugins、agents、app六层22个模块与开篇词、工程篇、大厂篇、面试篇20篇教程的一一对应学习路径；关键词：22个Maven模块、四大专栏分组、源码对照地图】（需自行制作）
- 【截图：本地特性分支隔离与Git同步及Maven和Liquibase增量更新流程图；风格：whiteboard；截图目标：展示.env敏感配置隔离、git-pull-rebase拉取、根目录mvnw-install刷新22模块与Liquibase自动补齐库表变更的标准工程习惯；关键词：分支隔离、Maven多模块安装、Liquibase增量迁移】（需自行制作）

**核心技术机制与数据事实出处清单**：
- pom.xml（第 6-31、40-47 行）：核实顶层坐标 com.git.hui.jobclaw:JobClaw:0.0.1-SNAPSHOT、JDK 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3 及 app/core/channels/providers/plugins/agents 六大顶层模块声明
- 全仓 22 个 pom.xml 清单（含根工程 1 + core 1 + app 1 + channels 聚合及 4 子模块 + providers 聚合及 3 子模块 + plugins 聚合及 3 子模块 + agents 聚合及 5 子模块）：核实六层单向依赖模块数量与子工程命名
- .mvn/wrapper/maven-wrapper.properties（第 17-19 行）：核实内置 Maven Wrapper 3.3.2 与 Apache Maven 3.9.10 发行包地址
- docs/getting-started.md（第 5-91 行）与 readme.md（第 55-130 行）：核实 cp .env.example .env、根目录执行 ./mvnw -U -DskipTests install 与 ./mvnw spring-boot:run -pl app、健康检查端点 http://localhost:8087/actuator/health 及 workspace/ 运行期目录结构
- docs/01、开篇词/01-求职派是什么.md（第 147-169、287-313 行）：核实知识星球置顶帖【球友必看】直达链接 https://t.zsxq.com/11rEo9Pdu 与 20 篇高密度纯后端专栏四分组目录映射
- .gitignore（第 35-62 行）：核实 .env、支付证书及 workspace/ 下会话与画像文件的 Git 忽略规则

## 第 05 篇交付明细（`docs/02、工程篇/05-求职派的前置环境安装.md`）

**候选标题（5 个）**：
- 求职派的前置环境安装，JDK 21、MySQL 8 与模型密钥一步配齐
- 告别中间件全家桶，手把手配齐求职派 JDK 21 与 MySQL 8 开发环境
- 求职派后端环境搭建指南，两项基础软件加一个 API Key 跑通多 Agent
- 从 JDK 21、Maven 镜像避坑到自动建库，求职派前置环境一次配齐
- 求职派本地零额外中间件环境安装与 DeepSeek、阿里百炼密钥配置实操

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/01-✅求职派本地开发环境搭建指南-20260618082052.png（归档保留：本地终端验证 JDK 21 版本输出）
- 【截图：JDK 21终端与IDEA双端校验对照卡；风格：checklist-card；截图目标：展示终端java -version输出21.0.x、JAVA_HOME路径生效以及IDEA中Project SDK与Maven Importer统一设为21的核对项；关键词：JDK 21、JAVA_HOME、Bytecode 65.0】（需按占位符生成）
- https://cdn.paicoding.com/paicoding/9fd81aab95fc4610816001b11e471a85.png（归档保留：IDEA 导入求职派 Maven 工程配置示意）
- 【截图：Maven镜像分流与Wrapper执行机制图；风格：whiteboard；截图目标：呈现./mvnw自动拉取3.9.10以及settings.xml中central走阿里云镜像、spring-milestones直连Spring官方仓库的分流路径；关键词：Maven Wrapper 3.9.10、mirrorOf central、spring-ai 2.0.0-M4】（需按占位符生成）
- https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618085109.png（归档保留：环境变量配置文件示例视图）
- https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618092718.png（归档保留：MySQL 数据库连接与建表结果查看）
- 【截图：MySQL 8零脚本自动建库与Liquibase初始化泳道图；风格：swimlane；截图目标：展示启动时向上寻根读取.env凭据、JDBC触发createDatabaseIfNotExist自动创建jobclaw库、Liquibase按序执行changelog建表与写入种子数据的完整过程；关键词：MySQL 8.0、utf8mb4、createDatabaseIfNotExist、Liquibase】（需按占位符生成）
- 【截图：求职派本地零额外中间件与生产按需扩展分层对照图；风格：three-layer；截图目标：对比业务Agent层之下，检索层采用嵌入式Lucene 9.12.3、缓存限流层采用Guava 33.4.8进程内实现、任务调度复用MySQL 8，免除本地安装ES、Redis与Kafka的运维负担；关键词：Lucene 9.12.3、Guava 33.4.8、JobRunr 8.5.1、零额外中间件】（需按占位符生成）
- 【截图：Playwright无头浏览器按需加载与镜像预装流程图；风格：data-board；截图目标：对比关闭开关跳过加载、首次抓取自动懒加载安装、通过npmmirror镜像预装Chromium三种模式的耗时与适用场景；关键词：Playwright 1.52.0、Chromium驱动、npmmirror加速】（需按占位符生成）
- https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626172134.png（归档保留：后台大模型供应商管理列表界面）
- 【截图：职位混合检索双层优雅降级流转图；风格：swimlane；截图目标：展示配置阿里百炼Key时走BM25加HNSW向量双路召回与gte-rerank远程精排，未配置或超时异常时自动无感切换为加权BM25召回与本地四维公式精排的完整分支；关键词：Embedding向量、gte-rerank、BM25降级、本地多维精排】（需按占位符生成）
- 【截图：求职派启动前五项环境自检核对卡；风格：checklist-card；截图目标：汇总JDK 21版本、./mvnw 3.9.10、settings.xml镜像排除milestone、MySQL 8.0 utf8mb4与.env密码、DeepSeek API Key五项自检通过标准；关键词：环境自检、JDK 21、MySQL 8、DeepSeek Key】（需按占位符生成）

**核心技术机制与数据事实出处清单**：
- JDK 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3、maven-compiler-plugin 3.13.0（<release>21</release> 与 -parameters）及 spring-milestones 仓库声明 -> pom.xml:13-78, 148-159
- Maven Wrapper 3.3.2 与内置 Maven 3.9.10 发行包地址 -> .mvn/wrapper/maven-wrapper.properties:17-19
- MySQL 8.0 同构数据源配置（createDatabaseIfNotExist=true、allowPublicKeyRetrieval=true、ddl-auto: none）与 Liquibase 变更集主入口 -> app/src/main/resources-env/dev/application-dal.yaml:6-23 & app/src/main/resources/db/changelog/db.changelog-master.xml:10-594
- 业务表默认字符集 utf8mb4 定义 -> app/src/main/resources/db/changelog/init_schema_250722.sql:19, 40, 60
- 本地 .env 环境变量模板（MySQL 连接项、AGENT_WORKSPACE、Playwright 开关、动态工具发现阈值 0.25 与上限 10、JobRunr 8099 端口、服务 8087 端口） -> .env.example:34-89, 121
- 嵌入式 Apache Lucene 9.12.3 混合检索（workspace/lucene/jobs/、岗位 2.5/公司 2.0/技能 2.0/正文 1.0 权重、KnnFloatVectorField、RRF k=60）及无 Embedding 自动降级 BM25 -> plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java:60-74, 175-195, 332-370
- Guava 33.4.8-jre 进程内本地缓存（默认 5 分钟过期、1000 条上限）与滑动窗口限流器（20000 用户容量上限） -> app/pom.xml:163-166, core/src/main/java/com/git/hui/jobclaw/core/cache/LocalCacheManager.java:21-27, core/src/main/java/com/git/hui/jobclaw/core/guardrails/GuavaSlidingWindowRateLimiter.java:35-38
- Playwright 1.52.0 无头浏览器并发池（默认并发 4、超时 15000ms）及缺失 Chromium 自动触发 CLI install chromium -> plugins/playwright/pom.xml:20, plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/BrowserContextPool.java:30-31, 150-165
- DeepSeek 默认模型（deepseek#deepseek-flash / deepseek-v4-pro，https://api.deepseek.com，OpenAI 兼容接入） -> app/src/main/resources/application.yml:147-148, 209-220 & providers/openai/pom.xml:36-38 & providers/openai/src/main/java/com/git/hui/jobclaw/provider/openai/OpenAiModelProvider.java:44-130
- 三类模型兼容协议（OpenAI 兼容 / Gemini `spring-ai-google-genai` / Anthropic）与百炼 gte-rerank 远程精排（连接超时 3s、请求超时 4s）及未配置自动回退本地四维精排（0.40 RRF + 0.38 技能重合 + 0.12 完整度 + 0.10 时效性，过期乘 0.35） -> providers/gemini/pom.xml, providers/gemini/src/main/java/com/git/hui/jobclaw/provider/gemini/GeminiModelProvider.java, plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/JobLibraryAutoConfiguration.java:20-31, BailianRemoteJobReranker.java:30-46, 74-116, LocalMultiDimJobReranker.java:49-56

## 第 06 篇交付明细（`docs/02、工程篇/06-本地部署求职派.md`）

**候选标题（5 个）**：
- 本地部署求职派，手把手跑通 MySQL 8 与 22 模块后端服务
- 只装 JDK 21 和 MySQL 8，十分钟在本地跑通求职派多 Agent 后端
- 求职派本地运行实战，拆解自动建库、Liquibase 迁移与 Lucene 索引初始化
- 手把手本地部署 JobClaw，从导入 22 个 Maven 模块到接入 DeepSeek 实测
- 告别复杂中间件折腾，基于 MySQL 8 与 Liquibase 一键启动求职派后端

**截图来源与待操作占位符清单**：
- 【占位符 1 / three-layer】IDEA导入求职派22个Maven模块工程结构图（需自行操作或交由 Codex 生成）
- 【占位符 2 / whiteboard】根目录dotenv加载与三环境同构数据源配置图（需自行操作或交由 Codex 生成）
- 【真实 CDN 图 1】IDEA 本地运行配置与控制台输出示意：https://cdn.paicoding.com/stutymore/01-✅求职派本地开发环境搭建指南-20260617171734.png
- 【真实 CDN 图 2】MySQL 数据库连接与建表结果查看：https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618092718.png
- 【占位符 3 / data-board】Liquibase主控清单31条变更集与28张库表分布看板（需自行操作或交由 Codex 生成）
- 【占位符 4 / swimlane】求职派启动三大初始化阶段泳道时序图（需自行操作或交由 Codex 生成）
- 【真实 CDN 图 3】本地一键启动成功后访问求职派工作台：https://cdn.paicoding.com/stutymore/01-✅求职派本地开发环境搭建指南-20260617173903.png
- 【真实 CDN 图 4】后台大模型供应商管理列表界面：https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626172134.png
- 【真实 CDN 图 5】新增或编辑大模型供应商配置弹窗：https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626201455.png
- 【占位符 5 / skill-card】后台DeepSeek密钥探测与热更新生效流程卡（需自行操作或交由 Codex 生成）
- 【真实 CDN 图 6】工作台大模型对话与业务指令交互验证：https://cdn.paicoding.com/stutymore/03-✅求职派大模型-智谱接入-20260626202907.png
- 【真实 CDN 图 7】本地开发常见控制台日志与状态核验：https://cdn.paicoding.com/stutymore/02-✅求职派本地开发说明手册-20260618093900.png
- 【占位符 6 / checklist-card】求职派本地部署验收与高频故障排查核对单（需自行操作或交由 Codex 生成）

**核心技术机制与数据事实出处清单**：
- pom.xml & 各子模块 pom.xml：根工程 + app + core + channels(5) + providers(4) + plugins(4) + agents(6) 共 22 个 Maven 模块，锁定 Java 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3
- .env.example & app/src/main/java/com/git/hui/jobclaw/components/env/DotenvEnvironmentProcessor.java：Ordered.HIGHEST_PRECEDENCE 自动向上寻根（pom.xml + mvnw）加载 .env 至 JobClawDotenv 属性源首位，内置 9 类敏感词日志脱敏
- app/src/main/resources-env/{dev,test,prod}/application-dal.yaml：三套环境统一使用 MySQL 8 + Liquibase（db.changelog-master.xml）并锁定 spring.jpa.hibernate.ddl-auto=none
- app/src/main/java/com/git/hui/jobclaw/JobClawApplication.java：启动前通过 TtlExecutors 包装 Reactor boundedElastic 线程池保障异步流式上下文传递，监听 8087 端口并支持 auto-open 自动打开首页
- app/src/main/java/com/git/hui/jobclaw/web/config/init/OcDataSourceInitializer.java：实现 BeanDefinitionRegistryPostProcessor + PriorityOrdered + EnvironmentAware，在连接池与 Liquibase 启动前校验 [a-zA-Z0-9_]+ 库名并自动执行 CREATE DATABASE IF NOT EXISTS
- app/src/main/resources/db/changelog/db.changelog-master.xml & SQL 脚本：共 31 条 changeSet（含 <preConditions onFail="MARK_RAN"> 幂等守卫与默认 50,000 每日免费 Token 配额），连同 Liquibase 元数据表（2 张）与 JobRunr 表/视图（6 张）在库内建齐 28 张表/视图
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/JobLibraryAutoConfiguration.java & HybridJobSearchEngine.java & JobIndexSynchronizer.java：在 workspace/lucene/jobs/ 初始化 Apache Lucene 9.12.3 本地持久化索引，ApplicationReadyEvent 按每页 200 条同步已发布职位，支持中英文二元分词、加权 BM25（2.5/2.0/1.0）与无 Embedding 密钥降级检索
- app/src/main/java/com/git/hui/jobclaw/web/controller/front/WxController.java & DevLoginEnvironmentTest.java：/dev/login 双重校验 runtimeEnvironment=dev 与非生产字典，支持一键签发普通用户（userId=1）与管理员（userId=2）本地会话
- app/src/main/java/com/git/hui/jobclaw/web/controller/admin/AdminGlobalEnvConfigController.java & AdminLlmProviderTestService.java：4s 建连 / 8s 请求超时发送 max_tokens=1 的 ping 探测，精细区分 2xx/401/403/404/429，保存时防 *** 掩码覆盖并通过 autoRefreshConfig(true) 热重建模型客户端
- core/cli/ListAgentsCommandHandler.java、agents/match/JobMatchCommandHandler.java、agents/interview/MockInterviewCommandHandler.java：对应 /agents、/match <岗位ID> 及带 VIP/ADMIN 角色校验的 /interview <岗位ID> 斜杠命令处理逻辑

## 第 07 篇交付明细（`docs/02、工程篇/07-Docker部署求职派.md`）

**候选标题（5 个）**：
- Docker 容器化部署求职派，搞定 Playwright 镜像与生产网关配置
- 求职派 Docker 生产环境部署教程，一套配置跑通无头浏览器与长连接网关
- 手把手用 Docker Compose 部署求职派，覆盖镜像构建、可选 Redis 与平滑回滚
- Java 21 多 Agent 项目怎么上云？求职派 Docker 容器化与生产加固实战
- 告别裸机踩坑，Docker 一键编排求职派 MySQL 8、Playwright 与 Nginx 反代

**截图来源与待操作占位符清单**：
- 【占位符 1 | 需自行操作】云服务器规格选型与宿主机目录规划清单（风格：checklist-card）
- 【CDN 图 1】双轨认证拦截与上下文传递架构：https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png
- 【占位符 2 | 需自行操作】-Pprod生产包构建隔离与双重安全门禁校验流程（风格：three-layer）
- 【占位符 3 | 需自行操作】JDK21与Playwright多阶段分层构建及SSRF阻断架构图（风格：whiteboard）
- 【占位符 4 | 需自行操作】单机进程内缓存与多实例开启Redis按需接管对比图（风格：swimlane）
- 【CDN 图 2】多环境同构数据库与工作空间文件组织：https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083233.png
- 【占位符 5 | 需自行操作】Nginx网关SSE零缓冲与WebSocket协议升级路由配置图（风格：skill-card）
- 【CDN 图 3】微信支付会员充值与订单状态流转：https://cdn.paicoding.com/paicoding/b2f65be7917bf744635e18bad42a4d52.png
- 【占位符 6 | 需自行操作】容器镜像标签平滑升级与探针失败秒级回滚流程（风格：data-board）

**核心技术机制与数据事实出处清单**：
- JDK 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4 与 resources-env/${env} 资源过滤规则：pom.xml:13-31, 128-137；app/pom.xml:237-262
- 生产环境标识 jobclaw.runtime.environment: prod 与 Liquibase 主变更日志配置：app/src/main/resources-env/prod/application-dal.yaml:1-14
- 旧版启动脚本遗留 JAVA_HOME=/usr/lib/jvm/java-17 与 -Xmx1g 参数：launch.sh:3-5, 39-41
- 本地开发直登接口 /api/wx/dev/login 的 runtimeEnvironment 与 commonDictService.prodEnv() 双重拦截门禁、扫码 SSE 端点 /api/wx/subscribe、支付回调端点 /api/wx/payNotify：app/src/main/java/com/git/hui/jobclaw/web/controller/front/WxController.java:52-92, 114-123, 214-219；app/src/main/java/com/git/hui/jobclaw/configs/service/CommonDictService.java:153-159
- MCP 开放端点 /api/mcp、/api/sse 配置及生产禁用明文标识开关 jobclaw.mcp.allow-legacy-wxid=false、jc_mcp_ 前缀 SHA-256 令牌核验与默认 60 次/分限流：app/src/main/resources/application.yml:22-38；app/src/main/java/com/git/hui/jobclaw/web/hook/interceptor/PermissionCheckInterceptor.java:45-46, 148-167；app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenService.java:34, 80-167
- Playwright 1.52.0 版本、默认最大并发上下文数 4、单页超时 15000ms 及 SSRF 路由守卫拦截回环/私网/169.254.0.0/16 云元数据网段：plugins/playwright/pom.xml:20, 43-47；plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/PlaywrightAutoConfiguration.java:20-28；BrowserContextPool.java:30-31, 111-116；UrlSafetyValidator.java:27-30, 117-185
- 单机默认进程内滑动窗口限流条件装配 @ConditionalOnMissingBean(RateLimiterSpi.class)：core/src/main/java/com/git/hui/jobclaw/core/guardrails/GuardrailConfiguration.java:15-22
- 持久化 workspace 目录下的 Apache Lucene 职位混合检索索引路径 workspace/lucene/jobs 与多租户三层画像/归档路径隔离：plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/JobLibraryAutoConfiguration.java:35-41；core/src/main/java/com/git/hui/jobclaw/core/tools/ToolAccessPolicy.java:104-116；core/src/main/java/com/git/hui/jobclaw/core/agent/memory/archive/ConversationArchiveRepository.java:36, 55-57
- STOMP over WebSocket 端点 /ws 注册与微信支付 V3 RSAAutoCertificateConfig 验签及 SELECT FOR UPDATE 订单状态幂等发放算力配额：channels/jobclaw-websocket/src/main/java/com/git/hui/jobclaw/channels/websocket/WsStompConfiguration.java:44-49；app/src/main/java/com/git/hui/jobclaw/user/service/pay/wx/AbsWxPayIntegration.java:98-120；app/src/main/java/com/git/hui/jobclaw/user/service/RechargeService.java:337-398

## 第 08 篇交付明细（`docs/03、大厂篇/08-求职派需求分析.md`）

**候选标题（5 个）**：
- 求职派需求分析，从用户痛点推导多租户 Agent 业务边界与工程指标
- 写给后端与 Agent 工程师的求职派 PRD 级需求拆解
- 为什么套壳玩具扛不住大厂追问，求职派需求分析与业务边界全景
- 从静态校招看板到商业级多租户 Agent，求职派需求与工程指标推导
- 做公网多租户求职 Agent 前先算清五笔账，求职派需求分析实战

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629172700.png（求职派多模块分层关系）
- https://cdn.paicoding.com/paicoding/587b2a3a5381864a9d506286da9edeb3.png（用户扫码认证与三级权限架构）
- https://cdn.paicoding.com/stutymore/01-✅求职派业务架构设计-逐步拆解-20260703194930.png（异步采集任务池双保险调度机制）
- https://cdn.paicoding.com/paicoding/b2f65be7917bf744635e18bad42a4d52.png（微信支付会员充值与订单状态流转）
- https://cdn.paicoding.com/stutymore/01-✅求职派业务架构设计-逐步拆解-20260703195236.png（全局业务字典集中维护枚举与定价）
- 【截图：星球AI项目边界划分与求职派四大核心领地架构图；风格：whiteboard；截图目标：证明求职派与PaiCLI、派聪明、派简历职责互补且专注公网多租户商业场景；关键词：项目边界、多租户SaaS、常驻网关】（需自行绘制或截图）
- 【截图：Claude Code配置求职派MCP令牌实时查询校招岗位实测图；风格：swimlane；截图目标：证明外部IDE与第三方Agent可通过零明文SHA-256令牌安全调用求职派职位库；关键词：MCP服务端、SHA-256令牌、滑动限流】（需自行操作截图）
- 【截图：旧版SQL模糊检索与Lucene9混合检索离线评测指标对比看板；风格：data-board；截图目标：证明混合检索在Recall@5、Recall@10与NDCG@10上大幅领先传统关键词检索且杜绝虚假死链；关键词：Lucene混合检索、RRF融合、输出护栏防幻觉】（需自行绘制看板）
- 【截图：多租户配额账户三桶余额与RESERVE-SETTLE-RELEASE流水表实测记录；风格：three-layer；截图目标：证明三阶段配额管控能抵御并发超扣与微信支付重复回调；关键词：算力配额、乐观锁、三阶段幂等】（需自行操作截图）
- 【截图：求职派六大后端业务域功能与权限映射全景卡片；风格：skill-card；截图目标：清晰呈现六大业务域的入口、三级权限边界与底层存储映射关系；关键词：功能矩阵、权限门禁、数据载体】（需自行绘制卡片）
- 【截图：求职派非功能性安全防线与幂等容错检查清单卡片；风格：checklist-card；截图目标：汇总展示性能限额、SSRF与双层护栏安全红线及四重幂等高可用指标；关键词：SSRF防护、双层护栏、四重幂等】（需自行绘制卡片）

**核心技术机制与数据事实出处清单**：
- core/src/main/java/com/git/hui/jobclaw/core/router/intent/PresetAgentIntro.java（预设业务 Agent、VIP 模拟面试标识与系统命令枚举）
- core/src/main/java/com/git/hui/jobclaw/core/apis/context/UserRoleEnum.java（NORMAL=1、VIP=2、ADMIN=3、ALL=0 角色定义）
- app/src/main/java/com/git/hui/jobclaw/constants/gather/GatherTargetTypeEnum.java（HTML 文本、纯文本、HTTP 链接、Excel、CSV、图片六类采集源定义）
- app/src/main/java/com/git/hui/jobclaw/constants/oc/CompanyTypeEnum.java 与 RecruitmentTypeEnum.java（央国企/外企/民企等公司类型及社招/春招/秋招/实习招聘批次枚举）
- app/src/main/java/com/git/hui/jobclaw/constants/user/RechargeLevelEnum.java 与 LoginConstants.java（月卡 31 天、季卡 93 天、年卡 366 天、终身 9999 天及 SSE 登录 15 分钟超时）
- app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenService.java 与 OcMcpService.java（jc_mcp_ 前缀、SHA-256 零明文落库、默认 oc:read 权限域、60 次/分限流、90 天有效期与最多返回 20 条）
- app/src/main/java/com/git/hui/jobclaw/agents/impl/DraftWasherAgent.java 与 AdminHitlReviewController.java（80 分自动发布置信度阈值与 /api/admin/hitl 断点审批接口）
- app/src/main/java/com/git/hui/jobclaw/oc/service/UserJobApplicationService.java 与 UserInterestEntity.java（9 阶段多租户投递看板与 last_pushed_oc_id 增量推送游标）
- app/src/main/java/com/git/hui/jobclaw/user/service/JpaQuotaManager.java 与 core/src/main/java/com/git/hui/jobclaw/core/quota/QuotaProperties.java（默认每日 50000 免费 Token、RESERVE/SETTLE/RELEASE/GRANT 阶段与最多 8 次乐观锁重试）
- plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/BrowserContextPool.java 与 UrlSafetyValidator.java（并发上限 4、15000ms 超时与全路径 SSRF 校验）
- core/src/main/java/com/git/hui/jobclaw/core/guardrails/GuardrailProperties.java 与 app/src/main/resources/application.yml（每分钟 30 次限流、32000 字符上限、单文件 8MB/总请求 10MB、JWT 30 天有效期）
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java 与 docs/reports/2026-11-13-v3-validation.md（31 条 Liquibase 变更集、28 张库表与百题离线评测数据）

## 第 09 篇交付明细（`docs/03、大厂篇/09-求职派整体设计方案.md`）

**候选标题（5 个）**：
- 求职派整体设计方案，OpenClaw 式多租户Agent架构全景拆解
- 拆解求职派整体设计方案，22 个 Maven 模块、Modulith 守护与双主干数据流
- 手搓商业级多租户 AI Agent，求职派三层后端架构与模块化治理全解
- Spring Boot 4 加 Spring Modulith，求职派多 Agent后端整体设计方案
- 告别套壳玩具，求职派多租户 Agent 运行时与离线断点审批架构拆解

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170238.png（保留归档真实配图：消息通道适配与中枢分发）
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png（保留归档真实配图：双轨认证拦截与上下文传递架构）
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170555.png（保留归档真实配图：三级复合意图分类流程）
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629171643.png（保留归档真实配图：三级模型调用器能力分层）
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083233.png（保留归档真实配图：多环境同构数据库与工作空间文件组织）
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083134.png（保留归档真实配图：求职派多模块工程分层视图）
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629171900.png（保留归档真实配图：双向事件总线解耦机制）
- 【截图：求职派三层后端业务架构全景图；风格：three-layer；截图目标：展示接入触达层、核心逻辑层与数据基础设施层的模块划分及职责边界；关键词：三层业务架构、多租户运行时、混合检索与同构存储】（需自行生成）
- 【截图：同构MySQL8与双模检索缓存基础设施配置对照卡；风格：checklist-card；截图目标：证明全环境统一MySQL8加Liquibase保障账务安全且本地免外部搜索缓存集群即可启动；关键词：MySQL8同构、Lucene9混合索引、128槽分段锁】（需自行生成）
- 【截图：22个Maven工程单向依赖树与core层SPI接口反转示意图；风格：skill-card；截图目标：证明四大扩展模块群仅单向依赖core并通过SPI契约解耦app层JPA数据库实体；关键词：22个Maven工程、SPI依赖反转、ConditionalOnMissingBean】（需自行生成）
- 【截图：Spring-Modulith六大业务域DAG依赖图与架构单测通过结果；风格：whiteboard；截图目标：证明主应用内部六大业务域均通过字节码无环校验与依赖白名单强制守护；关键词：Spring-Modulith、无环依赖校验、allowedDependencies】（需自行生成）
- 【截图：Spring-Boot-4下Jackson3与Jackson2双序列化栈职责隔离对照表；风格：data-board；截图目标：展示tools.jackson与com.fasterxml.jackson在AI协议层与存量支付XML适配层的严格分界；关键词：Jackson3、Spring-Boot-4、序列化边界隔离】（需自行生成）
- 【截图：在线多租户Agent交互推理全流程泳道时序图；风格：swimlane；截图目标：串联展示从四端幂等接入、五步短路路由、五段式流式ReAct管道到三阶段配额结算的完整运行次序；关键词：在线交互数据流、流式ReAct、配额预占结算】（需自行生成）
- 【截图：LangGraph4J离线招聘采集与持久化断点人工审批流程图；风格：swimlane；截图目标：证明低置信度职位草稿可在门禁前落库挂起释放线程并在管理员修订后跨重启原地恢复发布；关键词：LangGraph4J状态机、持久化Checkpoint、断点人工审批】（需自行生成）

**核心技术机制与数据事实出处清单**：
- pom.xml#L14-L47：根聚合工程锁定 Java 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3 及 6 大子模块组声明。
- app/pom.xml#L18-L262：LangGraph4J 1.6.0-rc4、FastExcel 1.2.0、Hutool 5.8.38、Jsoup 1.18.3、Guava 33.4.8-jre、java-jwt 4.4.0、wechatpay-java 0.2.17、spring-modulith-core(test) 及 dev/test/prod 三套 Maven Profile。
- core/pom.xml#L18-L99：JobRunr 8.5.1 (jobrunr-spring-boot-4-starter)、TransmittableThreadLocal 2.14.5 与 tool-searcher-lucene 2.0.1（内嵌 Apache Lucene 9.12.3）。
- 全仓 22 个 pom.xml：1 根聚合 + core(1) + app(1) + channels(1父+4子) + providers(1父+3子) + plugins(1父+3子) + agents(1父+5子) = 22 个 Maven 工程。
- core/src/main/java/com/git/hui/jobclaw/core/channel/AbsChannel.java：四端通道基类按 channelName:userId:msgId 拼接唯一键，基于本地缓存（15 分钟过期、上限 50000 条）执行 putIfAbsent 原子去重并刷新心跳凭证。
- core/src/main/java/com/git/hui/jobclaw/core/router/MsgRouter.java#L120-L270：异步路由挂载 TTL 租户上下文与 GenAI 追踪 Span，执行快捷命令、私聊三层画像引导、6 小时会话锁定、三级复合意图分类（30 题黄金评测 90.00% 规则分流率、100.00% 准确率）及终点强制角色权限核验。
- core/src/main/java/com/git/hui/jobclaw/core/agent/memory/ContextBudgetAdvisor.java 与 GuardrailAdvisor：五段式拦截管道优先级（输入护栏 HIGHEST_PRECEDENCE+100、上下文组装 Order=10、动态工具裁剪 Order=50 超 8 个筛 Top-6、输出护栏 Order=80 URL 白名单 100% 拦截虚构链接、内层流式 Agent Loop挂载 Order 10/20/30 三大中间件）。
- core/src/main/java/com/git/hui/jobclaw/core/quota/QuotaConfiguration.java 与 GuardrailConfiguration.java：core 层基于 @ConditionalOnMissingBean 提供内存配额与本地滑动窗口限流兜底实现，app 层注入 MySQL 持久化实现完成 SPI 依赖反转。
- app/src/main/java/com/git/hui/jobclaw/*/package-info.java 与 app/src/test/java/com/git/hui/jobclaw/ModulithStructureTest.java：声明 configs、oc、gather、agents、user、llm 六大业务域 allowedDependencies 白名单并通过 ApplicationModules.of(...).verify() 执行字节码无环校验。
- providers/anthropic/src/main/java/com/git/hui/jobclaw/provider/anthropic/AnthropicClaudeCodeBackend.java#L8-L11：使用 Jackson 3 (tools.jackson.databind.*) 改写大模型协议请求体并注入 cache_control 系统前缀数组。
- app/src/main/java/com/git/hui/jobclaw/agents/AgentExecutor.java#L109-L227, L378-L420 与 DraftWasherAgent.java#L42：LangGraph4J 状态图编排分类、采集、清洗（自动发布置信度阈值 80 分）、interruptBefore(hitl_review_gate) 数据库快照挂起及 updateState + GraphInput.resume() 跨重启断点恢复发布。

## 第 10 篇交付明细（`docs/03、大厂篇/10-多端IM-Gateway与意图路由模块设计方案.md`）

**候选标题（5 个）**：
- 求职派多端 IM Gateway 与三级混合意图路由模块设计方案
- 四端异构 IM 防腐网关与三级混合意图路由后端架构拆解
- 从 Webhook 原子去重到 90% 规则分流，求职派多端网关与路由设计方案
- 微信钉钉飞书与 WebSocket 统一接入，求职派多租户 Agent 网关实战
- 防重推双倍扣费与旁路越权，Java 21 多 Agent网关及意图路由工程实践

**截图来源与待操作占位符清单**：
- ![消息通道适配与中枢分发](https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170238.png)（真实 CDN 图，展示消息通道适配与中枢分发）
- ![双向事件总线解耦机制](https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629171900.png)（真实 CDN 图，展示双向事件总线解耦机制）
- ![三级复合意图分类流程](https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170555.png)（真实 CDN 图，展示三级复合意图分类流程）
- 【截图：四端异构IM协议差异与网关核心痛点对照看板；风格：data-board；截图目标：对比微信长轮询、钉钉AI卡片、飞书CardKit与网页STOMP在连接方式、流式协议、回调时限与附件处理上的工程差异；关键词：异构协议对比、回调重推风险、多轮防串台】（占位符，待替换）
- 【截图：双层通道模板基类与双向事件总线防腐架构图；风格：three-layer；截图目标：展示四端SDK子模块、两级通道抽象基类、通道事件总线与核心消息路由器之间的单向依赖关系；关键词：防腐层契约、双层模板方法、异步事件解耦】（占位符，待替换）
- 【截图：飞书CardKit2.0分区流式刷新与STOMP全帧门禁时序图；风格：swimlane；截图目标：展示飞书70毫秒单调序列号四分区卡片更新以及网页端CONNECT验签加SUBSCRIBE白名单拦截的完整交互；关键词：CardKit2.0折叠面板、单调序列号seq、STOMP队列白名单】（占位符，待替换）
- 【截图：渠道开关条件停用与ObjectProvider结构化状态响应检查卡；风格：checklist-card；截图目标：呈现渠道enabled设为false时SDK与Binder零资源驻留且bindings查询接口稳定返回enabled为false结构化报文的机制；关键词：条件装配停用、ObjectProvider探测、密钥脱敏返回】（占位符，待替换）
- 【截图：Webhook原子幂等拦截与JobRunr跨通道主动降级白板图；风格：whiteboard；截图目标：演示入站方向三段式复合键putIfAbsent挡住重推风暴、出站方向网页离线时自动回退至飞书通道送达并终止循环的双向治理机制；关键词：15分钟原子防重、偏好渠道优先、故障隔离回退】（占位符，待替换）
- 【截图：三级混合意图路由漏斗与多行命令解析评测看板；风格：data-board；截图目标：展示L0多行参数DOTALL提取、L1加权词表0.7与0.9双阈值拦截90%流量以及L2候选裁剪防注入在30题评测集下100%准确率的实测表现；关键词：DOTALL多行保留、90%规则拦截率、系统动作黑名单】（占位符，待替换）
- 【截图：双重RBAC角色门禁与6小时YAML会话绑定状态流转卡片；风格：skill-card；截图目标：展示注册表受限探测加执行收口强拦截的双重门禁，以及五段式会话键配合6小时惰性过期YAML维护多轮对话连续性的机制；关键词：双重权限核验、五段式会话键、6小时惰性TTL】（占位符，待替换）
- 【截图：四档机器人访问范围准入与虚拟租户隔离矩阵；风格：data-board；截图目标：展示OWNER归属校验、LOGIN绑定校验、VIP角色核验以及PUBLIC访客自动合成D-与F-前缀隔离租户的四档准入规则；关键词：四档访问范围、虚拟租户隔离、前置准入拦截】（占位符，待替换）
- 【截图：异步事件双路异常兜底与TTL上下文回收泳道图；风格：swimlane；截图目标：展示同步catch与响应式onErrorResume统一补发出站引导防卡片假死，以及finally与doFinally强制清空租户线程变量的执行路径；关键词：配额异常兜底、防卡片假死、TTL线程清理】（占位符，待替换）

**核心技术机制与数据事实出处清单**：
- 通道防腐契约与 15 分钟 / 50,000 容量 putIfAbsent 原子幂等去重、心跳持久化至 global_env_config 表：core/src/main/java/com/git/hui/jobclaw/core/channel/AbsChannel.java、ChannelRegistry.java、ChannelConfig.java
- 二级流式通道基类与活跃 AI 卡片状态管理：core/src/main/java/com/git/hui/jobclaw/core/channel/AbsStreamChannel.java
- 微信 ClawBot 35 秒 HTTP 长轮询、-14 断连状态切换、5 分钟心跳节流、条件装配与结构化禁用态查询（GET /api/wechat/clawbot/bindings）：channels/wechat-clawbot/src/main/java/com/git/hui/jobclaw/channels/WeChatClawBotChannel.java、WeixinSdk.java、WeChatClawBotBinder.java、WeChatClawBotQueryController.java
- 钉钉虚拟线程 Stream 长连接、AI 互动卡片流式更新与 SessionWebhook 降级、绑定状态查询（GET /api/dingding/bindings）：channels/dingding/src/main/java/com/git/hui/jobclaw/channels/DingDingBotChannel.java、DingDingSdk.java、DingDingBotQueryController.java
- 飞书虚拟线程长连接、CardKit 2.0 四分区可折叠流式卡片（print_frequency_ms=70）与单调递增序列号 seq、绑定状态查询（GET /api/feishu/bindings）：channels/feishu/src/main/java/com/git/hui/jobclaw/channels/FeiShuBotChannel.java、FeiShuBotQueryController.java
- 网页端 STOMP CONNECT/SUBSCRIBE/SEND 全控制帧 HMAC256 鉴权与队列正则白名单、保序发布及 8MB 附件上传 MIME 探测：channels/jobclaw-websocket/src/main/java/com/git/hui/jobclaw/channels/websocket/WsAuthChannelInterceptor.java、WsStompConfiguration.java、WsChannelController.java、WebSocketChannel.java
- 四类通道领域事件与后台定时任务 LinkedHashSet 跨通道主动推送自动降级：core/src/main/java/com/git/hui/jobclaw/core/bus/event/MessageResponseEvent.java、core/src/main/java/com/git/hui/jobclaw/core/tasks/TaskHandler.java
- 系统命令前置调度、多行参数保留（split limit=2 与 Pattern.DOTALL）、L0/L1（0.9 与 0.7 阈值）/L2 三级混合意图识别及 30 题黄金评测集（90.00% 规则拦截率、100.00% 准确率）：core/src/main/java/com/git/hui/jobclaw/core/router/MsgRouter.java、CompositeIntentClassifier.java、KeywordIntentClassifier.java、LLMIntentClassifier.java、agents/mock-interview-agent/src/main/java/com/git/hui/jobclaw/agents/interview/MockInterviewAgent.java、app/src/test/resources/eval/
- Agent注册表受限探测与路由执行双重 RBAC 权限门禁、五段式复合会话主键、6 小时惰性过期 YAML 会话绑定、异常链 10 层追溯补发出站消息与 TransmittableThreadLocal 清理：core/src/main/java/com/git/hui/jobclaw/core/router/intent/impl/IntentBasedAgentRouter.java、FileSystemSessionAgentBinder.java、core/src/main/java/com/git/hui/jobclaw/core/agent/models/UserConversationInfo.java、MsgRouter.java

## 第 11 篇交付明细（`docs/03、大厂篇/11-Agent运行时内核、Prefix-Cache与流式ReAct模块设计方案.md`）

**候选标题（5 个）**：
- Agent Harness、Prefix Cache 与流式 ReAct 模块设计方案
- 手撕 Java 生产级 Agent Harness，Prefix Cache 六槽位裁剪与流式 ReAct 实战
- 公网长会话 Token 砍掉八成，求职派 Agent Harness与流式 ReAct 架构拆解
- 基于 Spring Boot 4 与 Spring AI 2.0 构建多租户 Agent Harness设计方案
- 从分级熔断网关到 Flux 单流多播，深度拆解 JobClaw Agent Harness

**截图来源与待操作占位符清单**：
- CDN 复用：https://cdn.paicoding.com/stutymore/10-advisor-chain-flow-20260725102641-2d1a5478.png（Spring AI 七阶 Advisor 同心圆拦截流程）
- CDN 复用：https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713100148.png（多模型供应商物理隔离接入架构）
- CDN 复用：https://cdn.paicoding.com/stutymore/11-SpringAI-image-vs-vision-20260726085558-b8c9e71d.png（文生图与多模态视觉理解通道对比）
- CDN 复用：https://cdn.paicoding.com/stutymore/12-SpringAI-auto-model-detection-20260727140358-a7b7d439.png（1MB 纯文本内联与图片自动切视觉模型流程）
- CDN 复用：https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713103832.png（后台配置不同厂商模型参数与计费等级）
- CDN 复用：https://cdn.paicoding.com/stutymore/02-✅02.提示词的使用-20260704155716.png（系统提示词与角色分层加载示意）
- CDN 复用：https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711081251.png（滑动窗口三级过滤截断流程）
- CDN 复用：https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083757.png（早期对话异步归档与百字滚动摘要提炼）
- CDN 复用：https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711082124.png（字符二元组去重与时间衰减情景记忆检索）
- CDN 复用：https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083704.png（Guava 128 分段锁 + ATOMIC_MOVE + 快照游标增量追平）
- CDN 复用：https://cdn.paicoding.com/stutymore/jobclaw-function-call-02-tool-schema-20260911154037-4ae98b09.png（工具注解到 JSON Schema 映射机制）
- CDN 复用：https://cdn.paicoding.com/stutymore/10-react-loop-layering-20260725103109-e140855b.png（ReAct 首轮走拦截链与续轮直连分层架构）
- CDN 复用：https://cdn.paicoding.com/stutymore/06-✅06.工具调用FunctionCall-20260714084740.png（流式工具调用调试日志与结果预览）
- 新增占位符 1（data-board）：公网长对话四大痛点与Harness应对矩阵（需制图替换）
- 新增占位符 2（swimlane）：免费与 VIP 分级模型路由及连续失败熔断状态流转图（需制图替换）
- 新增占位符 3（three-layer）：面向服务端 Prefix Cache 的六槽位上下文组装与预算分配图（需制图替换）
- 新增占位符 4（whiteboard）：新用户三阶段渐进画像采集与老用户每 10 条异步增量更新流程（需制图替换）
- 新增占位符 5（checklist-card）：多租户工具权限门禁与双模 Lucene 动态裁剪漏斗图（需制图替换）
- 新增占位符 6（swimlane）：流式 ReAct 单流多播与六阶中间件 CAS 终态结算时序图（需制图替换）

**核心技术机制与数据事实出处清单**：
- providers/gemini/pom.xml & GeminiModelProvider.java（Spring Boot 4.0.5 + Spring AI 2.0.0-M4 下引入纯模型包 spring-ai-google-genai 手工装配，按 TEXT/VISION 分发并支持自定义 Base URL）
- core/src/main/java/com/git/hui/jobclaw/core/providers/ModelProviders.java（7 种 ModelType 枚举、默认子路径映射、CURRENT_MODEL_CACHE 容量 5000 / 5 分钟过期）
- core/src/main/java/com/git/hui/jobclaw/core/agent/llm/SimpleLlmCaller.java、BizAgentLlmCaller.java、UserPreferenceBasedLlmCaller.java（三级调用器继承体系、1MB 纯文本附件内联走 TEXT 模型、七阶 Advisor 真实 Order 排布、剥离工作区提示词防 DSML 协议污染）
- core/src/main/java/com/git/hui/jobclaw/core/providers/TieredModelRouter.java（VIP/NORMAL 分级选型、连续失败 failureThreshold=3 触发 60 秒熔断、向上 8 层 BizException 豁免计数、流式故障转移刷新计费缓存）
- core/src/main/java/com/git/hui/jobclaw/core/agent/memory/ContextBudgetAdvisor.java（Order=10，前 3 层静态前缀对齐 Prefix Cache，Layer 4 摘要限动态预算 25%，Layer 5 情景记忆限剩余预算 30%，最新用户提示词刚性保底）
- core/src/main/java/com/git/hui/jobclaw/core/agent/memory/FileSystemChatMemoryRepository.java、SmartWindowChatMemory.java、SessionSummarizer.java、FileSystemEpisodicMemory.java（Guava Striped.lock(128/64)、.tmp.{UUID} + ATOMIC_MOVE、snapshotSize 增量追平、8000 Token / 20 条滑动窗口、100 字滚动摘要、2-gram Jaccard>0.7 去重与 7天1.2x/30天1.1x/偏好决策1.3x 召回 Top 10）
- agents/identity-collector-agent/src/main/java/com/git/hui/jobclaw/agents/identity/（soul.md 15 轮、user.md AI 20 轮 / 规则 8 题、info.md 异步合成、每 10 条消息读取近 50 条且单条上限 4000 字符增量更新并拦截 DSML/<tool_call）
- core/src/main/java/com/git/hui/jobclaw/core/tools/LuceneDynamicToolAdvisor.java & ToolAccessPolicy.java（Order=50 双模前置裁剪规避双循环冲突、12 个高危工具名黑名单、normalize+toRealPath 防软链逃逸、超 8 个工具按 Lucene 0.25f + 字符二元组兜底筛 Top 6）
- core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java & ReActMiddleware.java & LlmRspCell.java（Order=100、maxIterations=10、首轮走链续轮直连、Flux.publish 单流多播 + boundedElastic 卸载阻塞工具、500/120 字符四态预览包、Order 10/20/30 三大中间件与 AtomicBoolean CAS 防流取消漏扣）
- docs/reports/2026-11-13-deepseek-real-flows.md（deepseek-flash 实测 31 次模型调用全成功，271,630 输入 Token / 29,191 输出 Token，冻结余额归 0，修复 DSML 污染后同岗匹配分由 40 恢复至 90，全仓 108 个单测通过）

## 第 12 篇交付明细（`docs/03、大厂篇/12-Lucene-9混合检索与求职核心双智能体模块设计方案.md`）

**候选标题（5 个）**：
- 不用外部ES集群！基于嵌入式Lucene 9手搓混合检索与双Agent，NDCG飙到98.52%
- 告别SQL模糊搜岗，我用Lucene 9加RRF融合重写了求职派推荐与双 Agent内核
- 求职派核心模块拆解，Lucene 9混合检索、岗位匹配度诊断与VIP状态化面试官实战
- 从搜岗NDCG 98.52%到四阶段追问面试官，这套Java多租户Agent源码真有东西
- 不装重型中间件，单靠Lucene 9.12与JobRunr跑通混合检索、模拟面试与增量推送

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/paicoding/5a40d7fcba0eba9eb866c63f147dbb3e.png（求职派工作台交互预览）
- https://cdn.paicoding.com/stutymore/10-tool-context-path-20260725103305-cc2b5719.png（工具上下文跨拦截器与异步线程安全传递路径）
- https://cdn.paicoding.com/paicoding/587b2a3a5381864a9edeb3.png（用户认证与多级角色权限校验架构）
- 【截图：旧版SQL模糊匹配与新版嵌入式Lucene混合检索架构对比图；风格：whiteboard；截图目标：展示从单表标题模糊查询加主键倒序升级为结构化字段折算加嵌入式多路召回精排的演进过程；关键词：SQL模糊查询痛点、折算月薪整型列、嵌入式近实时索引】
- 【截图：二元与驼峰分词器词元流偏移量及位置增量调试卡片；风格：skill-card；截图目标：展示C++、C#符号保留及TypeScript驼峰展开后首词元位置增量修正为1的词元序列；关键词：C++与C#符号保留、TypeScript驼峰展开、位置增量归一化】
- 【截图：布尔硬过滤与加权BM25及HNSW向量双路召回分层图；风格：three-layer；截图目标：呈现折算月薪区间预过滤层、8字段加权BM25与带过滤下推HNSW并行召回层、Top50候选池汇总层的结构；关键词：IntPoint薪资交集、8字段梯度权重、HNSW硬过滤下推】
- 【截图：RRF融合加双模精排与零命中三路放宽探测泳道图；风格：swimlane；截图目标：展示双路Top50经k等于60倒数秩融合后走百炼远程精排或本地降级，以及0命中触发三路探针引导二次重检的时序；关键词：RRF无量纲融合、百炼4秒超时降级、邻接城市放宽探针】
- 【截图：30题混合检索离线黄金基准评测指标对比看板；风格：data-board；截图目标：呈现24条种子岗位与30道测试查询下SQL模糊检索与Lucene9混合检索在Recall与NDCG上的实测对比；关键词：30题黄金测试集、Recall@10达100%、NDCG@10达98.52%】
- 【截图：岗位匹配度诊断确定性评分与未知指标占位符检查卡；风格：checklist-card；截图目标：展示学历年限核验、Go词边界环视、5到98分计分公式、方括号实测占位符示范以及看板无损写回规则；关键词：确定性计分公式、实测QPS占位符、看板无损更新】
- 【截图：VIP模拟面试四阶段单活状态机与已提问薄弱点隔离落盘架构图；风格：whiteboard；截图目标：展示双通道VIP鉴权、plan-notebook单活推进、最多2次追问控制器及区分未考察项与真实薄弱点原子写入情景记忆的完整机制；关键词：单活子任务约束、最多两次追问、已提问薄弱点隔离】
- 【截图：公共职位表与多租户九阶段投递看板表及JobRunr租户隔离架构图；风格：three-layer；截图目标：展示oc_info与user_job_application的1对N解耦、联合唯一约束及userId冒号taskName调度命名空间隔离；关键词：多租户表解耦、九阶段漏斗、JobRunr命名空间隔离】
- 【截图：单调主键游标增量扫描与跨IM通道故障降级重发泳道图；风格：swimlane；截图目标：展示读取last_pushed_oc_id按订阅条件扫描新增岗位、前置注入防编造、多通道逐级降级送达后原子推进游标的完整流程；关键词：last_pushed_oc_id单调游标、真实职位前置注入、跨IM降级重发】

**核心技术机制与数据事实出处清单**：
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/CjkBigramAnalyzer.java:102-175（CJK 二元切分、保留 C++/C# 词内 + 与 # 号、TypeScript 长度>=4驼峰子词展开、prevStart=-1 首词元位置增量修正）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java:69-74, 378-501, 566-605（workspace/lucene/jobs 近实时索引、IntPoint 折算月薪区间交集过滤、8 字段 BM25 权重 2.5/2.0/2.0/1.6/1.4/1.3/1.2/1.0、KnnFloatVectorField COSINE HNSW 检索与硬过滤下推、无密钥静默降级）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/ReciprocalRankFusion.java:17, 39-100（RRF 平滑常数 DEFAULT_K=60 公式与三级确定性平局决胜规则）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/LocalMultiDimJobReranker.java:42-62 & BailianRemoteJobReranker.java:30-46, 74-86（本地 0.40/0.38/0.12/0.10 四维重排与截止岗位 0.35 衰减；百炼 gte-rerank 接口地址与 3s/4s 超时回退）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/JobLibraryTool.java:201-249, 310-380 & JobIndexSynchronizer.java:24-129（护栏白名单登记、9 组邻接城市三路零命中放宽探针、启动 200 条分页建库与 100 条增量及实时事件同步）
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java:492-637 & app/src/test/resources/eval/hybrid_search_golden_30.json（24 条种子岗位与 30 题黄金测试集实测：SQL OR-LIKE Recall@5=76.11%、Recall@10=79.17%、NDCG@10=75.15% 提升至 98.33%、100.00%、98.52%）
- agents/job-match-agent/src/main/java/com/git/hui/jobclaw/agents/match/JobMatchCommandHandler.java:35-56, JobMatchTools.java:189-392 & job-match-agent-prompt.md:15（/match 会话绑定放行、双源画像防穿越加载、学历 1-4 阶梯与 Go 词边界环视、5-98 确定性计分、[实测 P95]/[实测 QPS] 占位符约束、stage=null 无损写回看板）
- agents/mock-interview-agent/src/main/java/com/git/hui/jobclaw/agents/interview/MockInterviewCommandHandler.java:49-54, MockInterviewStateService.java:37-46, 168-299, InterviewWeaknessMemoryRecorder.java:37-90 & plugins/plan-notebook/src/main/java/com/git/hui/jobclaw/plugins/plannotebook/PlanNotebook.java:74-159（VIP 双通道拦截、plan-notebook.json 单活子任务约束与 ATOMIC_MOVE、深度阈值 65 分与单阶段最多 2 次追问、30/30/25/15 四维评分卡与 episodic-memory.yaml 上限 60 条写入）
- app/src/main/resources/db/changelog/db.changelog-master.xml:237-336 & app/src/main/java/com/git/hui/jobclaw/oc/service/UserJobApplicationService.java:37-97, 168-182（变更集 261113_00000001 与 261113_00000002、uk_user_job_app_user_oc 联合唯一约束、九阶段漏斗管理与定时提醒注册）
- core/src/main/java/com/git/hui/jobclaw/core/tasks/TaskManager.java:66-116, TaskHandler.java:80-242 & app/src/main/java/com/git/hui/jobclaw/oc/dao/repository/OcRepository.java:162-177（userId:taskName 周期任务命名空间隔离、id > cursor 单调主键游标升序查询、真实职位库前置注入防编造、LinkedHashSet 多 IM 通道逐级异常隔离降级重发）

## 第 13 篇交付明细（`docs/03、大厂篇/13-受控网页采集与LangGraph4J断点审批模块设计方案.md`）

**候选标题（5 个）**：
- 求职派受控网页采集与 LangGraph4J 断点审批模块设计方案
- 从防 SSRF 无痕浏览器池到 LangGraph4J 持久化断点审批，求职派采集模块设计方案
- Spring Boot 4 实战，Playwright 并发池、二分防截断提取与 LangGraph4J 人工审批设计
- 零漏岗零脏数据，求职派受控网页抓取与状态图断点恢复后端实战
- 拆解求职派供给流水线，双层 SSRF 防护、sourceId 核对与持久化 HITL 审批方案

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/03-✅03.结构化返回-20260708214410.png（已保留真实CDN图：Spring AI BeanOutputConverter 结构化输出工作原理）
- https://cdn.paicoding.com/stutymore/llm-truncation-overview-20260911205657-2ef063d0.png（已保留真实CDN图：大模型超长批次返回触发输出截断示意）
- https://cdn.paicoding.com/stutymore/jobclaw-output-truncation-yuque-04-20260911205520-55882cac.png（已保留真实CDN图：语雀长表格采集遭遇返回截断的真实日志现场）
- https://cdn.paicoding.com/stutymore/06-✅解决大模型返回截断的问题-20260913201008.png（已保留真实CDN图：结构化提取分批重试与数据入库验证）
- https://cdn.paicoding.com/stutymore/03-✅03.结构化返回-20260708220840.png（已保留真实CDN图：结构化提取转换为强类型列表后的业务消费展示）
- 【截图：职位采集清洗全流程架构与四道防线总览图；风格：whiteboard；截图目标：展示从SHA-256信源去重、Playwright受控抓取、二分防截断提取到LangGraph4J置信度分流与断点审批的完整后端架构；关键词：SHA-256信源去重、受控无痕浏览器池、二分防截断抽取、持久化断点审批】
- 【截图：Playwright单进程常驻与有界无痕上下文并发池生命周期图；风格：three-layer；截图目标：展示单Chromium进程复用、4许可公平信号量限流、15秒超时控制及try-with-resources幂等销毁防内存泄漏机制；关键词：公平Semaphore限流、无痕BrowserContext隔离、15秒超时自动销毁】
- 【截图：双层全路径SSRF防御与30x跳转实时阻断泳道图；风格：swimlane；截图目标：展示导航前DNS全网卡字节核验阻断私网与169.254.169.254云元数据，叠加route钩子实时中断302内网重定向的全过程；关键词：全网卡DNS字节校验、169.254.169.254封堵、route请求级阻断】
- 【截图：反爬403与429状态码及短页面验证码特征合规降级看板；风格：checklist-card；截图目标：呈现HTTP状态码识别、2000字短页面防误伤特征检测、CRAWL_DEGRADED协议头结构与用户粘贴文本接力策略；关键词：403与429降级、2000字防误伤、CRAWL_DEGRADED契约】
- 【截图：sourceId集合核对与finishReason截断递归二分重试状态流转图；风格：swimlane；截图目标：演示6条批次触发length截断后自动二分为3加3子批、逐条核对sourceId并区分网络异常熔断的自愈过程；关键词：sourceId集合核对、finishReason=length、递归二分重试、传输异常熔断】
- 【截图：LangGraph4J类型安全对象流Base64序列化与MySQLCheckpoint表结构图；风格：three-layer；截图目标：展示7类业务实体序列化注册、Base64二进制转文本落盘及thread_id加released加seq_no复合索引定位机制；关键词：ObjectStreamStateSerializer、Base64持久化、单调递增seq_no】
- 【截图：草稿清洗字典纠偏与80分置信度分流决策看板；风格：data-board；截图目标：呈现100分制各项字段权重、缺失投递链接强制75分封顶规则及auto_publish与hitl_review双路径分流条件；关键词：百分制置信度、无链接75分封顶、80分自动上架阈值】
- 【截图：interruptBefore挂起写待审单与GraphInput.resume跨进程唤醒入库时序图；风格：swimlane；截图目标：展示清洗低于80分触发前置中断落盘MySQL、释放工作线程、管理员补齐链接调用updateState与resume恢复入库并刷新Lucene索引的全过程；关键词：interruptBefore非阻塞挂起、updateState覆写、GraphInput.resume恢复、Lucene近实时刷新】
- 【截图：后台HITL待审工单在线补齐链接与一键批准操作面板；风格：skill-card；截图目标：呈现待审工单风险原因提示、缺失网申链接在线编辑框、批准与驳回操作按钮及关联Checkpoint释放状态；关键词：HITL待审单、在线修订草稿、Checkpoint归档释放】

**核心技术机制与数据事实出处清单**：
- Playwright 版本 1.52.0 与自动装配项（agent.tools.playwright.enabled / max-concurrency=4 / timeout-ms=15000）：plugins/playwright/pom.xml#L20、plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/PlaywrightAutoConfiguration.java#L11-L39
- 有界无痕浏览器上下文并发池（DEFAULT_MAX_CONCURRENCY=4、DEFAULT_TIMEOUT_MS=15000L、公平 Semaphore、PooledBrowserSession 幂等 AutoCloseable 回收）：plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/BrowserContextPool.java#L30-L257
- 双层全路径 SSRF 防护（http/https 协议白名单、保留主机名拦截、DNS 全量 InetAddress 字节审查覆盖 127.0.0.0/8、三大私网、169.254.0.0/16、100.64.0.0/10、IPv6 映射/NAT64，以及 context.route('**/*') 实时 abort）：plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/UrlSafetyValidator.java#L27-L242、plugins/playwright/src/test/java/com/git/hui/jobclaw/plugins/playwright/PlaywrightSecurityAndPoolTest.java#L59-L214
- 反爬合规零绕过与结构化降级契约（403/429、13 个验证特征词结合 <=2000 字短页面防误判、MAX_TEXT_LENGTH=10000、[CRAWL_DEGRADED] 输出头）：plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/CrawlDegradedResult.java#L22-L97、PlaywrightBrowserTool.java#L27-L112
- 采集信源 URL 片段归一化、SHA-256 内容哈希复用与执行统计更新：app/src/main/java/com/git/hui/jobclaw/gather/service/GatherSourceService.java#L60-L181、#L308-L334 及 app/src/main/resources/db/changelog/db.changelog-master.xml#L133-L135（260627_00000005）
- Spring Boot 4.0.5 与 Spring AI 2.0.0-M4 下双代际 Jackson 包路径隔离（tools.jackson.* vs com.fasterxml.jackson.*）：pom.xml#L20-L24、providers/anthropic/src/main/java/com/git/hui/jobclaw/provider/anthropic/AnthropicClaudeCodeBackend.java#L8-L11、app/src/main/java/com/git/hui/jobclaw/gather/model/GatherOcDraftBo.java#L11-L56
- CSV 跨行引号保留、HTML 表格逐行与 rowspan 边界切分：app/src/main/java/com/git/hui/jobclaw/gather/service/GatherSourceRecords.java#L19-L80
- 批量结构化提取契约（Limits 默认 8192/6/12000/128、65% 输出预算估算、STRICT_DUPLICATE_DETECTION + FAIL_ON_TRAILING_TOKENS、sourceId 集合全等核对、finishReason=length 递归二分拆批、transportFailed 熔断）：core/src/main/java/com/git/hui/jobclaw/core/agent/extraction/StructuredBatchExtractor.java#L31-L218、ExtractionReport.java#L6-L45
- LangGraph4J 1.6.0-rc4 类型安全状态序列化（ObjectStreamStateSerializer 注册 7 类实体）与 Base64 MySQL Checkpoint持久化（langgraph_checkpoint 表 @Lob state_json、seq_no、released）：app/pom.xml#L18、app/src/main/java/com/git/hui/jobclaw/agents/OcAgentState.java#L70-L80、JpaCheckpointSaver.java#L58-L149、LangGraphCheckpointEntity.java#L25-L62、db.changelog-master.xml#L453-L497（261113_00000005）
- 草稿清洗 100 分制置信度评估（字典纠偏、80 分自动发布阈值、缺失有效投递链接强制 75 分封顶）：app/src/main/java/com/git/hui/jobclaw/agents/impl/DraftWasherAgent.java#L42-L232
- CompileConfig.interruptBefore('hitl_review_gate') 非阻塞挂起、draft_hitl_review 待审单、AdminHitlReviewController 三组接口、updateState + GraphInput.resume() 跨进程恢复及 moveToOc -> onJobPublished 联动刷新 Lucene 索引：app/src/main/java/com/git/hui/jobclaw/agents/AgentExecutor.java#L109-L250、#L378-L421、AdminHitlReviewController.java#L27-L82、GatherService.java#L300-L341、db.changelog-master.xml#L500-L548（261113_00000006）
- 离线评测 eval02（25 组样本、>=2 次截断二分恢复、100% 恢复率与 F1）与端到端集成测试 integration05：app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java#L420-L489、#L750-L843

## 第 14 篇交付明细（`docs/03、大厂篇/14-商业配额计费、双向MCP、双层护栏与测评集模块设计方案.md`）

**候选标题（5 个）**：
- 求职派商业配额计费、双向 MCP、双层护栏与测评集模块设计方案
- 从乐观锁配额流水到百题评测门禁，拆解求职派四大生产级后端模块
- 高并发零超扣与零幻觉核验，求职派计费、MCP、护栏与评测架构实战
- 多租户 AI Agent 怎么控成本防越狱？求职派配额、MCP 与双层护栏设计方案
- 告别凭感觉改提示词，求职派商业配额、双向 MCP 与 100 题基准测评全解析

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/07-mcp-dual-role-20260714164706-cbe79f26.png（求职派作为 MCP Server 与 MCP Client 的双向角色架构）
- https://cdn.paicoding.com/stutymore/08-mcp-threadlocal-vs-ttl-20260717072243-8d5fc728.png（MCP 异步执行场景下 ThreadLocal 丢失与 TTL 跨线程保持对比）
- https://cdn.paicoding.com/stutymore/07-mcp-session-recovery-20260714165041-73e807d1.png（MCP SSE 会话持久化与服务重启无感恢复流程）
- https://cdn.paicoding.com/stutymore/13-SpringAI-mcp-fallback-20260728141858-b4f0ec64.png（异步 MCP 工具注册与本地工具自动降级兜底流程）
- 【截图：求职派商业化计费与安全评测整体后端架构图；风格：whiteboard；截图目标：展示多渠道与外部MCP请求经双层安全围栏、三阶段配额切面、OpenTelemetry追踪切面进入模型推理及百题评测门禁的完整拓扑；关键词：三阶段配额、双向MCP、双层护栏】
- 【截图：三级额度桶跨天惰性重置与三阶段乐观锁预占时序图；风格：swimlane；截图目标：证明16线程并发预占下通过Version乐观锁新事务退避重试实现10万额度精确放行5次零超扣；关键词：三桶阶梯扣减、Version乐观锁、16线程零超扣】
- 【截图：微信支付V3并发回调唯一索引幂等发放压测看板；风格：data-board；截图目标：证明微信异步回调与主动查单12线程并发撞车时依托biz_id与phase唯一索引仅入账1次200万词元；关键词：微信支付V3回调、uk_quota_ledger_biz_phase、12线程幂等入账】
- 【截图：jc_mcp_高熵令牌SHA-256零明文鉴权与HTTP-429限流流程图；风格：three-layer；截图目标：展示SecureRandom签发192位熵令牌单次返回明文、仅落盘SHA-256哈希及拦截器401吊销与429分钟限流完整防线；关键词：jc_mcp_前缀、SHA-256零明文、HTTP-429限流】
- 【截图：输入输出双层安全围栏标签防逃逸与流式跨分片白名单核验图；风格：checklist-card；截图目标：展示入站untrusted_content闭合标签转义防注入与出站findSafeFlushIndex流式缓冲核验真实URL白名单的完整机制；关键词：untrusted_content隔离、流式跨分片缓冲、URL白名单零幻觉】
- 【截图：跨四类线程池TTL与OpenTelemetry-GenAI三层追踪火焰图；风格：three-layer；截图目标：展示跨异步路由池与Reactor弹性池的gen_ai.agent.route、gen_ai.chat.reasoning、gen_ai.tool.execute三层观测树及JPQL聚合下推看板；关键词：TransmittableThreadLocal、gen_ai语义树、JPQL聚合下推】
- 【截图：求职派100题黄金基准离线评测集实测报表看板；风格：data-board；截图目标：展示4套黄金样本100道题在意图分流90%、截断二分恢复、Recall@5从76.11%升至98.33%及护栏100%拦截0%误杀的控制台成绩单；关键词：100题黄金评测集、Recall@5提升至98.33%、JUnit门禁】

**核心技术机制与数据事实出处清单**：
- core/src/main/java/com/git/hui/jobclaw/core/quota/QuotaManager.java（reserve/settle/release/queryBalance 三阶段配额契约）
- core/src/main/java/com/git/hui/jobclaw/core/quota/QuotaGuardMiddleware.java（@Order(10) 推理生命周期预占默认 2000 Token、逐轮累加、多退少补结算与异常释放，配额耗尽状态码 100_429_001）
- app/src/main/java/com/git/hui/jobclaw/user/service/JpaQuotaManager.java（默认每日 50,000 免费额度跨天惰性重置、三桶扣减优先级、@Version 乐观锁 + PROPAGATION_REQUIRES_NEW 最多 8 次线性退避 5ms*(attempt+1) 重试、月卡 19.99 元发放 2,000,000 词元）
- app/src/main/java/com/git/hui/jobclaw/user/service/RechargeService.java & app/src/main/resources/db/changelog/db.changelog-master.xml（changeSet 261113_00000003/00000004：user_quota_account 与 quota_ledger 表及 uk_quota_ledger_biz_phase(biz_id, phase) 唯一索引保障 RECHARGE_ 单号 GRANT 幂等）
- app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenService.java & OcMcpService.java & PermissionCheckInterceptor.java（SecureRandom 24 字节 192 位熵 jc_mcp_ 前缀令牌、uk_mcp_token_sha256 零明文落库、默认 60 次/分限流返回 HTTP 429、吊销返回 401、单次最多返回 20 条职位、TTL 跨线程传递）
- app/src/main/java/com/git/hui/jobclaw/gather/service/GatherAiAgent.java & core/src/main/java/com/git/hui/jobclaw/core/tools/ToolAccessPolicy.java（AGENT_MCP_CLIENT_ENABLED 默认关闭自动降级本地 CrawlerTools，公网会话拦截动态添加 MCP 进程工具）
- core/src/main/java/com/git/hui/jobclaw/core/guardrails/InputGuardrailAdvisor.java & GuavaSlidingWindowRateLimiter.java（HIGHEST_PRECEDENCE+100、单用户 30 次/分滑动窗口限流 100_429_002、9 组注入正则拦截 100_403_002、<untrusted_content> 闭合标签转义与 32,000 字符截断）
- core/src/main/java/com/git/hui/jobclaw/core/guardrails/OutputGuardrailAdvisor.java & GuardrailContext.java（Order=80、TTL + ToolContext 双通道真实召回 URL 白名单、findSafeFlushIndex 流式跨分片缓冲核验与 sk-*** 密钥脱敏）
- core/src/main/java/com/git/hui/jobclaw/core/monitor/GenAiTracingSupport.java & LlmMonitorMiddleware.java & app/src/main/java/com/git/hui/jobclaw/llm/dao/repository/LlmInvocationRepository.java（Reactor boundedElastic TTL 装饰器、gen_ai.agent.route/chat.reasoning/tool.execute 三层 Span、BigDecimal 8 位小数成本核算、四类隐私脱敏与失败 100%/成功 1% 采样、JPQL 构造器投影聚合下推）
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java & app/src/test/resources/eval/*.json（4 套共 100 题离线基准评测：30 题意图路由准确率 100%/规则层 90%，25 题抽取触发 2 次截断二分重试 100% 恢复，30 题混合检索 Recall@5 从 76.11% 升至 98.33%/Recall@10 100%/NDCG@10 98.52%，15 组护栏对抗 100% 拦截/0% 误杀，以及 12 线程回调仅入账 1 次与 16 线程预占零超扣实测）

## 第 15 篇交付明细（`docs/03、大厂篇/15-求职派库表设计.md`）

**候选标题（5 个）**：
- 求职派库表设计，多租户配额流水与状态图持久化核心表拆解
- 14 张核心表讲透求职派，多租户商业配额与 Agent 状态图库表设计
- 从幂等配额流水到单调序号快照，求职派 MySQL 8 库表与索引设计实战
- 求职派后端核心库表拆解，四层职位溯源、九阶段投递看板与零明文令牌表
- 大厂级多租户 Agent 怎么建表，求职派五大业务域 SQL 与索引取舍全解

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/paicoding/e8b36b8d928ab390d802af117774c7f0.png（存量 CDN 图，用户核心身份表结构）
- https://cdn.paicoding.com/paicoding/b2588c8ff0d977fa0d06a3e8648c57f9.png（存量 CDN 图，用户会员充值交易单表结构）
- https://cdn.paicoding.com/paicoding/8d49adc3b64b219633f49892d6c4a0a5.png（存量 CDN 图，供给侧采集源、任务、草稿与正式职位演进图）
- https://cdn.paicoding.com/paicoding/e2dd35f59b5d341a7d21cc5bb194dd83.png（存量 CDN 图，全局动态配置字典表结构）
- 【截图：db.changelog-master.xml变更集目录与preConditions幂等守卫规则卡；风格：checklist-card；截图目标：证明全环境MySQL8同构演进、幂等前置校验与零物理外键设计准则；关键词：MySQL8同构、Liquibase幂等、零物理外键】（需自行操作）
- 【截图：user_quota_account多桶乐观锁与quota_ledger四阶段唯一键防重交互图；风格：swimlane；截图目标：证明跨日惰性重置、乐观锁重试与(biz_id,phase)唯一约束防止超扣和重复入账；关键词：多桶配额账户、乐观锁版本号、幂等配额流水】（需自行操作）
- 【截图：供给侧四表溯源关系与oc_info数值化薪资联合索引过滤对比看板；风格：data-board；截图目标：证明从gather_source到oc_info的溯源设计及salary_min/salary_max拆分对100%召回率的支撑；关键词：四层采集溯源、薪资数值列、联合索引过滤】（需自行操作）
- 【截图：user_job_application联合索引看板查询与user_interest单调游标扫描图；风格：three-layer；截图目标：展示共享职位表与多租户私有投递空间的物理隔离及免历史表关联的增量游标推送机制；关键词：多租户投递表、最左前缀索引、单调递增游标】（需自行操作）
- 【截图：langgraph_checkpoint单调seq_no快照表与draft_hitl_review标量工单读写分离架构图；风格：whiteboard；截图目标：证明同毫秒节点跳转排序消歧设计与大文本上下文同高频后台审批表解耦的工程考量；关键词：持久化Checkpoint、单调序号seq_no、人工断点审批工单】（需自行操作）
- 【截图：mcp_api_token零明文SHA-256校验与三层GenAI调用审计ER关系图；风格：skill-card；截图目标：展示jc_mcp_令牌哈希存储防拖库机制与llm_invocation、llm_request、llm_tool_call三级成本故障追踪表结构；关键词：SHA-256哈希令牌、三级调用审计、SQL聚合统计】（需自行操作）

**核心技术机制与数据事实出处清单**：
- app/src/main/resources/db/changelog/db.changelog-master.xml（ChangeSet 260618_00000001~261113_00000007，核对 preConditions onFail=MARK_RAN 幂等守卫、oc_info 扩展列、user_interest 游标列、user_job_application、user_quota_account、quota_ledger、langgraph_checkpoint、draft_hitl_review、mcp_api_token 表结构与索引）
- app/src/main/resources/db/changelog/init_schema_250722.sql、update_schema_250815.sql、update_schema_250820.sql、update_schema_250822.sql、update_schema_260627.sql、gather_source_260627.sql、llm_monitor_260615.sql（核对 user_info、user_recharge、gather_source、gather_task、draft_oc、oc_info、common_dict、llm_invocation、llm_request 存量建表定义与增量扩列）
- app/src/main/java/com/git/hui/jobclaw/user/dao/entity/UserQuotaAccountEntity.java、QuotaLedgerEntity.java 与 user/service/JpaQuotaManager.java（核对每日默认 50000 免费 Token、daily_reset_date 跨天惰性刷新、@Version 乐观锁最高 8 次重试、RESERVE/SETTLE/RELEASE/GRANT 四阶段与 uk_quota_ledger_biz_phase 唯一约束）
- app/src/main/java/com/git/hui/jobclaw/oc/dao/entity/OcInfoEntity.java、OcDraftEntity.java、UserJobApplicationEntity.java（核对 salary_min/salary_max 整型列、idx_oc_info_edu_exp 与 idx_oc_info_salary 复合索引、九阶段投递状态与 uk_user_job_app_user_oc 唯一约束）
- app/src/main/java/com/git/hui/jobclaw/agents/checkpoint/LangGraphCheckpointEntity.java、JpaCheckpointSaver.java 与 agents/hitl/DraftHitlReviewEntity.java（核对 Base64 序列化状态载荷、seq_no 单调序号、released 软归档标记、confidence_score < 80 拦截阈值与标量审批工单索引）
- app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenEntity.java、McpApiTokenService.java（核对 jc_mcp_ 前缀、24 字节随机熵、14 位掩码前缀、SHA-256 64 位十六进制摘要、默认 60 次/分限流与 90 天有效期）
- app/src/main/java/com/git/hui/jobclaw/llm/dao/entity/LlmInvocationEntity.java、LlmRequestEntity.java、LlmInvocationRepository.java 与 LlmUsageService.java（核对 DECIMAL(20,8) 成本精度与 aggregateOverview SQL 下推聚合查询）
- docs/JobClaw-V3商业化升级与教程重构蓝图.md 与 docs/archive/v3-40-drafts/03、架构篇/04-✅求职派核心数据库与多租户账本表结构设计.md（核对 100 题离线基准 Recall@10 从 79.17% 提升至 100.00%、12 线程支付重放与 16 线程并发压测指标及 4 张真实 Paicoding CDN 配图）

## 第 16 篇交付明细（`docs/03、大厂篇/16-求职派接口文档.md`）

**候选标题（5 个）**：
- 求职派接口文档，REST契约、STOMP流式帧与MCP协议手册
- 第16篇 求职派全量后端接口契约、STOMP流式帧与MCP协议手册
- 告别单调CRUD，求职派双轨鉴权REST、STOMP四路流与MCP协议设计
- 求职派后端通信契约全景，配额结算、断点审批与双工流式协议
- 从JWT双轨鉴权到JSON-RPC工具暴露，求职派企业级接口文档

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png（真实CDN配图：双轨认证拦截与上下文传递架构）
- https://cdn.paicoding.com/stutymore/07-mcp-dual-role-20260714164706-cbe79f26.png（真实CDN配图：求职派作为MCP Server与MCP Client的双向角色架构）
- https://cdn.paicoding.com/stutymore/08-mcp-threadlocal-vs-ttl-20260717072243-8d5fc728.png（真实CDN配图：MCP异步执行场景下ThreadLocal丢失与TTL跨线程保持对比）
- 【截图：求职派全局双轨鉴权与统一响应信封结构图；风格：three-layer；截图目标：展示常规REST与WebSocket走JWT令牌校验、外部MCP端点走SHA-256哈希令牌核验及统一JSON信封返回结构；关键词：双轨鉴权、JWT令牌、SHA-256哈希核验】（需由配图流程生成）
- 【截图：会员算力发放与三阶段配额流水状态流转图；风格：swimlane；截图目标：展示扫码支付回调发放周期额度、推理前RESERVE预占冻结、流式结束SETTLE按序实扣与异常RELEASE释放的完整时序；关键词：三阶段配额结算、乐观锁重试、优先扣减免费额度】（需由配图流程生成）
- 【截图：混合职位检索角色分级截断与多租户投递看板流转图；风格：data-board；截图目标：展示未登录5条、免费用户9条与VIP全量分页的权限梯度以及9个投递阶段联动定时跟进提醒的契约结构；关键词：角色分级截断、Lucene混合检索、九阶段投递看板】（需由配图流程生成）
- 【截图：四端IM渠道探测隔离与热更新绑定交互图；风格：checklist-card；截图目标：展示查询接口常驻返回enabled状态避免未启用报404、密钥掩码脱敏回显以及钉钉飞书微信ClawBot绑定解绑流程；关键词：渠道状态结构化返回、密钥脱敏保留、iLink扫码绑定】（需由配图流程生成）
- 【截图：LangGraph4J离线采集断点挂起与修订恢复时序图；风格：swimlane；截图目标：展示清洗置信度低于80分挂起写入待审单、管理员调用approve先行更新草稿并注入状态图恢复发布的交互过程；关键词：interruptBefore挂起、置信度阈值80、状态图原地恢复】（需由配图流程生成）
- 【截图：STOMP四路专属下行队列与MCP无状态JSON-RPC调用图；风格：whiteboard；截图目标：展示WebSocket按stream、done、error分流思考与工具增量帧以及外部Agent携带jc_mcp_令牌调用职位检索工具的报文结构；关键词：STOMP四路队列、流式增量帧、JSON-RPC协议契约】（需由配图流程生成）

**核心技术机制与数据事实出处清单**：
- core/src/main/java/com/git/hui/jobclaw/core/apis/ResVo.java:13-57 & PageListVo.java:15-56（统一四字段响应信封 code=0/msg="ok"/online/data 与分页结构 locked 截断位）
- app/src/main/java/com/git/hui/jobclaw/web/hook/filter/ReqRecordFilter.java:42-221 & PermissionCheckInterceptor.java:37-182（X-OC-TOKEN / oc-session JWT 鉴权与 /api/mcp Bearer jc_mcp_ SHA-256 哈希核验及 60次/分滑动桶限流）
- app/src/main/java/com/git/hui/jobclaw/web/controller/front/WxController.java:74-220 & UserController.java:79-163 & RechargeController.java:43-83（本地直登、15分钟SSE扫码订阅、用户信息与四档会员算力包发放）
- app/src/main/java/com/git/hui/jobclaw/web/controller/front/UserQuotaController.java:31-42 & JpaQuotaManager.java:33-466（默认50,000免费日额度、单次2,000预占、8次乐观锁重试与RESERVE/SETTLE/RELEASE/GRANT流水）
- app/src/main/java/com/git/hui/jobclaw/web/controller/front/UserMcpTokenController.java:41-63 & McpApiTokenService.java:31-213（24字节SecureRandom 55位 jc_mcp_ 令牌、前14位掩码、64位SHA-256零明文落库）
- app/src/main/java/com/git/hui/jobclaw/web/controller/front/OcController.java:33-60 & UserJobApplicationController.java:55-95 & UserJobApplicationService.java:35-220（未登录5条/普通9条/VIP全量分页截断、9个投递阶段与 job_remind_ 定时提醒）
- channels/dingding/.../DingDingBotQueryController.java & DingDingBotBinder.java, channels/feishu/.../FeiShuBotQueryController.java & FeiShuBotBinder.java, channels/wechat-clawbot/.../WeChatClawBotQueryController.java & WeChatClawBotBinder.java（ObjectProvider 常驻状态探测、密钥掩码回显与 iLink 二维码轮询绑定）
- app/src/main/java/com/git/hui/jobclaw/web/controller/admin/AdminGlobalEnvConfigController.java:74-158 & AdminLlmProviderTestService.java:46-83（4s连接/8s读取超时、max_tokens=1 探针与 success/warning/error 三态分级）
- app/src/main/java/com/git/hui/jobclaw/web/controller/admin/AdminOfferGatherController.java:74-183 & AdminHitlReviewController.java:56-82 & AgentExecutor.java:177-250 & AdminLlmMonitorController.java:22-35（置信度80阈值、interruptBefore("hitl_review_gate") 挂起与 updateState+resume 恢复及 SQL 下推监控聚合）
- channels/jobclaw-websocket/.../WsStompConfiguration.java:17-57 & WsAuthChannelInterceptor.java:35-88 & WsChannelController.java:39-95 & WebSocketChannel.java:163-222 & app/src/main/java/com/git/hui/jobclaw/oc/mcp/OcMcpService.java:22-58（ws://{host}:8087/ws STOMP 1.2 四路保序队列、8MB附件先行上传与无状态 POST /api/mcp JSON-RPC 2.0 契约）

## 第 17 篇交付明细（`docs/04、面试篇/17-架构设计与多端IM-Gateway面试题预测.md`）

**候选标题（5 个）**：
- 求职派架构设计与多端 IM Gateway 面试题预测，十一道高密度后端连环追问
- 面大厂 Agent 后端岗怎么聊架构与网关，求职派十一道高频面试真题全解
- 从 22 模块 SPI 解耦到四端 IM 异步网关，求职派架构设计面试连环拷问
- 求职派 JobClaw 架构与多渠道网关面试指南，幂等路由与权限门禁实战拆解
- 带着多租户 Agent 项目去面试，求职派整体架构与 IM Gateway 十一问

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629172700.png (求职派多模块分层关系)
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083134.png (求职派多模块工程分层视图)
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170238.png (消息通道适配与中枢分发)
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629171900.png (双向事件总线解耦机制)
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629170555.png (三级复合意图分类流程)
- 【截图：Spring Boot 4双版本Jackson序列化包隔离边界图；风格：three-layer；截图目标：展示Jackson 3与Jackson 2在Spring AI结构化输出、MCP协议及存量IM SDK间的职责划分；关键词：Jackson 3命名空间、结构化转换、序列化边界】（需自行绘制替换）
- 【截图：STOMP over WebSocket全双工流式推送与主动中断时序图；风格：swimlane；截图目标：展示流式分片推送、主动停止生成信号取消上游推理流及断线续传序号补齐过程；关键词：全双工WebSocket、Disposable流取消、断线序号续传】（需自行绘制替换）
- 【截图：第三方IM平台Webhook重推异步确认与msgId原子幂等拦截图；风格：checklist-card；截图目标：展示网关毫秒级异步ACK防超时重推与复合幂等键防双倍扣费的双重拦截流程；关键词：异步快速ACK、复合msgId去重、防重复扣费】（需自行绘制替换）
- 【截图：后台定时任务多端IM心跳回调注册与主备通道自动降级图；风格：swimlane；截图目标：展示对话触发心跳回调登记、首选通道投递探活及失败后顺延切换备选IM通道的过程；关键词：心跳路由表、通道探活、多端自动降级】（需自行绘制替换）
- 【截图：6小时会话Agent黏性绑定与高置信话题切换状态流转图；风格：whiteboard；截图目标：展示多轮追问保持当前Agent、斜杠命令重置切换及自然语言新意图抢占迁移的状态机；关键词：6小时TTL绑定、多轮状态保持、高置信抢占切换】（需自行绘制替换）
- 【截图：多租户自然语言意图路由与执行终审双重RBAC权限门禁图；风格：three-layer；截图目标：展示服务端真实角色解析、候选Agent权限过滤防绑定及执行前二次终审拦截机制；关键词：双重权限门禁、防自然语言诱导、VIP权益隔离】（需自行绘制替换）

**核心技术机制与数据事实出处清单**：
- pom.xml, core/pom.xml, app/pom.xml: Java 21、Spring Boot 4.0.5、Spring AI 2.0.0-M4、Spring Modulith 2.0.3、LangGraph4J 1.6.0-rc4、JobRunr 8.5.1、TTL 2.14.5 及全仓 6 大父模块共 22 个 Maven 工程坐标与双版本 Jackson 依赖边界
- app/src/test/java/com/git/hui/jobclaw/ModulithStructureTest.java: ApplicationModules.of(JobClawApplication.class).verify() 守护 configs、oc、gather、user、llm、agents 六大应用模块无环与私有包隔离
- core/src/main/java/com/git/hui/jobclaw/core/channel/Channel.java, AbsChannel.java, AbsStreamChannel.java, ChannelRegistry.java: 两级通道抽象模板、channelName:userId:msgId 复合幂等缓存（15 分钟 TTL、50,000 上限）、ActiveAiCardCache 流式卡片状态与心跳回调注册表
- channels/{wechat-clawbot,dingding,feishu,jobclaw-websocket}: 微信长轮询与 contextToken、钉钉与飞书虚拟线程并发拉起出站长连接及互动卡片、STOMP over WebSocket 握手帧 X-OC-TOKEN 鉴权与 preservePublishOrder 保序队列
- core/src/main/java/com/git/hui/jobclaw/core/bus/DefaultChannelEventPublisher.java & core/tasks/TaskHandler.java: MessageReceivedEvent / MessageResponseEvent 双向异步事件解耦与 LinkedHashSet 首选加可用通道顺序降级通知机制
- core/src/main/java/com/git/hui/jobclaw/core/router/MsgRouter.java, CompositeIntentClassifier.java, KeywordIntentClassifier.java, SystemCommandDispatcher.java: L0 斜杠命令、L1 加权关键词规则（0.7/0.9 阈值）、L2 大模型兜底三级路由及 30 题黄金集 100.00% 准确率与 90.00%（27/30）规则层零成本分流实测数据
- core/src/main/java/com/git/hui/jobclaw/core/router/intent/impl/FileSystemSessionAgentBinder.java, DefaultAgentRegistry.java, IntentBasedAgentRouter.java & core/apis/permission/AgentPermission.java: 6 小时会话 Agent 绑定 YAML 持久化、AgentPermission.VIP 角色门禁、候选过滤防绑定与 routeToAgent 二次终审双重 RBAC 拦截

## 第 18 篇交付明细（`docs/04、面试篇/18-Agent运行时、Prefix-Cache与流式ReAct面试题预测.md`）

**候选标题（5 个）**：
- 求职派AgentHarness、Prefix Cache与流式ReAct高频面试10连问
- 大厂Java+AI面试深挖，从Prefix Cache到响应式流式ReAct全解
- 面完字节和阿里的Agent后端岗，这10道运行时与上下文考题被问麻了
- 不背空洞概念，顺着求职派源码拆透Agent上下文工程与流式ReAct面试题
- Java后端转AI Agent怎么扛住连环追问，10道Harness硬核面经全解

**截图来源与待操作占位符清单**：
- https://cdn.paicoding.com/stutymore/00-✅求职派OpenClaw式多Agent架构总览-20260629171643.png（三级模型调用能力分层）
- https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713100148.png（多模型供应商接入与路由架构）
- 【截图：免费与VIP分级路由及连续失败熔断切换流程；风格：swimlane】（需自行操作/由Codex替换）
- 【截图：Prefix Cache前缀命中与动态头部引发缓存失效对比；风格：data-board】（需自行操作/由Codex替换）
- 【截图：六槽位固定顺序上下文组装与动态Token预算分配结构；风格：three-layer】（需自行操作/由Codex替换）
- https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711081251.png（滑动窗口词元估算与历史裁剪流程）
- https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083757.png（后台异步归档与滚动摘要压缩流程）
- https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711082124.png（情景记忆分词检索与加权排序流程）
- 【截图：Soul与Identity及Info三层用户画像渐进采集状态流转；风格：skill-card】（需自行操作/由Codex替换）
- https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083704.png（分段锁与临时文件原子替换流程）
- https://cdn.paicoding.com/stutymore/jobclaw-function-call-02-tool-schema-20260911154037-4ae98b09.png（工具注解到JSON Schema的映射结构）
- 【截图：前置Lucene加中文二元组工具裁剪与单重ReAct解耦架构；风格：whiteboard】（需自行操作/由Codex替换）
- 【截图：Reactor流publish双分支实时吐字与弹性池工具递归流程；风格：swimlane】（需自行操作/由Codex替换）
- https://cdn.paicoding.com/stutymore/10-react-loop-layering-20260725103109-e140855b.png（首轮走拦截管道与续轮调用模型的分层结构）

**核心技术机制与数据事实出处清单**：
- 三级大模型调用封装与单轮无工具剥离工作区提示词：core/src/main/java/com/git/hui/jobclaw/core/agent/llm/SimpleLlmCaller.java、BizAgentLlmCaller.java、UserPreferenceBasedLlmCaller.java（含 <1MB 文本附件内联正文免误触视觉模型逻辑）
- 免费/VIP 分级默认模型选择、多模态端点路径分发与连续失败计数熔断（默认阈值 3 次、隔离恢复期 60 秒、排除 BizException）：core/src/main/java/com/git/hui/jobclaw/core/providers/TieredModelRouter.java、TieredModelProperties.java、ModelProviders.java
- 六槽位固定顺序上下文组装（Order=10）、稳定前缀区保护 Prefix Cache、当轮输入保底预留及 25%/30% 动态预算池裁剪：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/ContextBudgetAdvisor.java
- 读取侧短确认寒暄语过滤（<=5 字符且仅过滤 UserMessage 保留 AssistantMessage）、窗口阈值截断（默认 8000 Tokens / 保底 10 条 / 上限 20 条）与异步先归档后摘要及 snapshotSize 锁内增量合并：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/SmartWindowChatMemory.java、archive/SessionSummarizer.java、FileSystemChatMemoryRepository.java
- 跨会话情景记忆（上限 50 条、满 6 条异步抽取、同类别字符二元组 Jaccard > 0.7 写时去重、中英文分词重合度 + 7天x1.2 / 30天x1.1 + preference/decision 类 x1.3 排序及 TransmittableThreadLocal 当轮查询传递）：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/episodic/FileSystemEpisodicMemory.java、FileSystemChatMemoryRepository.java
- Soul / Identity / Info 三层画像职责拆分、首次三阶段初始化状态机（第三阶段 Info 异步返回 false 不阻塞）与每满 10 条私聊消息异步增量合并更新：agents/identity-collector-agent/src/main/java/com/git/hui/jobclaw/agents/identity/IdentityAgent.java、init/UnifiedIdentityInitializer.java、user/UserIdentityManager.java、soul/UserAgentSoulManager.java、info/UserAgentInfoManager.java
- Guava Striped.lock(128) 会话文件分段锁与同父目录 UUID 临时文件 ATOMIC_MOVE 原子替换：core/src/main/java/com/git/hui/jobclaw/core/agent/memory/FileSystemChatMemoryRepository.java
- 前置动态工具裁剪（Order=50、安全策略过滤、超 8 个工具触发 Lucene Top-6 检索 + 中文二元组词法重合兜底）及规避社区 ToolSearchToolCallAdvisor 继承 ToolCallAdvisor 引发的双重循环冲突：core/src/main/java/com/git/hui/jobclaw/core/tools/LuceneDynamicToolAdvisor.java、DynamicToolDiscoveryConfiguration.java、ToolAccessPolicy.java
- 自研响应式流式 Agent Loop（Order=100、最大迭代 10 轮、首轮走拦截管道与续轮直连 ChatModel、Flux.publish + ChatClientMessageAggregator 实时吐字与工具参数聚合、boundedElastic 异步递归拼接、doOnError/doOnCancel + AtomicBoolean 幂等配额释放）：core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java

## 第 19 篇交付明细（`docs/04、面试篇/19-Lucene-9混合检索与LangGraph4J状态图面试题预测.md`）

**候选标题（5 个）**：
- 求职派Lucene 9混合检索与LangGraph4J状态图12道高频面试题深挖
- 手撕大厂AI后端面试，求职派混合检索与LangGraph4J状态图12连问全解
- 从RRF无量纲融合到状态图跨重启恢复，求职派12道硬核面试题预测
- 对标大厂Java加AI应用岗，Lucene 9混合检索与受控采集12道连环追问
- 简历写了混合检索与Agent工作流怕被深挖？这12道求职派面试题先吃透

**截图来源与待操作占位符清单**：
- 【占位符 1】嵌入式持久化Lucene9混合检索与外部重型集群选型对比（风格：data-board；需自行生成）
- 【占位符 2】Lucene9双路召回与RRF倒数秩融合及双模精排流水线（风格：three-layer；需自行生成）
- 【占位符 3】VIP模拟面试四阶段计划状态机推进与真实考察薄弱项记忆记录泳道图（风格：swimlane；需自行生成）
- 【占位符 4】受控网页采集网络层全流量SSRF阻断与防DNS重绑定防线（风格：checklist-card；需自行生成）
- 【占位符 5】LangGraph4J前置断点非阻塞挂起与跨重启强类型恢复泳道图（风格：swimlane；需自行生成）
- 【真实 CDN 图 1】大模型超长批次返回触发输出截断示意：https://cdn.paicoding.com/stutymore/llm-truncation-overview-20260911205657-2ef063d0.png
- 【真实 CDN 图 2】结构化提取分批重试与数据入库验证：https://cdn.paicoding.com/stutymore/06-✅解决大模型返回截断的问题-20260913201008.png
- 【真实 CDN 图 3】供给侧采集源、任务、草稿与正式职位演进图：https://cdn.paicoding.com/paicoding/8d49adc3b64b219633f49892d6c4a0a5.png

**核心技术机制与数据事实出处清单**：
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java（Apache Lucene 9.12.3 持久化目录 workspace/lucene/jobs、SearcherManager 近实时刷新、IntPoint 月薪区间与 StringField 预过滤注入 KnnFloatVectorQuery、BM25 字段权重 2.5/2.0/1.6/1.4/1.0、候选池 50 及无向量密钥降级）
- app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java（30 题黄金检索评测集对比旧版 OcRepository.recommend 多词 OR-LIKE：Recall@5 从 76.11% 升至 98.33% [+22.22pp]、Recall@10 从 79.17% 升至 100.00% [+20.83pp]、NDCG@10 从 75.15% 升至 98.52% [+23.37pp]；25 题抽取集触发 2 次截断二分重试达成 100.00% sourceId 恢复率）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/CjkBigramAnalyzer.java（CJK 重叠二元滑动切分、c++/c# 符号保留及驼峰子词 posInc=0 同位展开）
- plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/ReciprocalRankFusion.java、LocalMultiDimJobReranker.java、BailianRemoteJobReranker.java、JobLibraryTool.java（RRF k=60 融合公式、百炼 gte-rerank 连接 3s/请求 4s 超时回退本地 0.40/0.38/0.12/0.10 四维精排、零命中 4 路探针与 9 大城市圈扩展改写提示）
- agents/job-match-agent/src/main/java/com/git/hui/jobclaw/agents/match/JobMatchTools.java 与 app/src/main/java/com/git/hui/jobclaw/oc/service/UserJobApplicationService.java（三层画像加载、45 类技能词边界匹配、符号化简历优化占位符、uk_user_job_app_user_oc 唯一约束及 stage=null 保护既有九阶段投递进度）
- agents/mock-interview-agent/src/main/java/com/git/hui/jobclaw/agents/interview/MockInterviewAgent.java、MockInterviewStateService.java、InterviewWeaknessMemoryRecorder.java 与 plugins/plan-notebook/src/main/java/com/git/hui/jobclaw/plugins/plannotebook/PlanNotebook.java（VIP 双重权限校验、四阶段单一 IN_PROGRESS 状态机约束、每阶段最多 2 次追问、episodic-memory.yaml 薄弱项记录）
- core/src/main/java/com/git/hui/jobclaw/core/tasks/TaskManager.java、TaskHandler.java 与 app/src/main/resources/db/changelog/db.changelog-master.xml（JobRunr 8.5.1 userId:taskName 命名空间隔离、user_interest.last_pushed_oc_id 单调游标与多 IM 通道回退）
- plugins/playwright/src/main/java/com/git/hui/jobclaw/plugins/playwright/BrowserContextPool.java、UrlSafetyValidator.java、CrawlDegradedResult.java（Playwright 1.52.0 默认 4 许可公平信号量、15s 超时、独立无痕上下文 try-with-resources 回收、403/429/验证码 <=2000 字挑战识别降级、169.254.169.254 与 100.100.100.200 等全网段封禁及 context.route('**/*') 拦截 302 跳转）
- core/src/main/java/com/git/hui/jobclaw/core/agent/extraction/StructuredBatchExtractor.java（单批上限 6 条、65% 输出预算预留、finishReason=length/max_tokens 截断识别、严格 JSON 校验、sourceId 双向集合核对、二分拆批递归重试及 128 次全局请求上限熔断）
- app/src/main/java/com/git/hui/jobclaw/agents/AgentExecutor.java、impl/DraftWasherAgent.java、checkpoint/JpaCheckpointSaver.java 与 AdminHitlReviewController.java（LangGraph4J 1.6.0-rc4、80 分自动放行阈值与无有效链接 75 分封顶、interruptBefore('hitl_review_gate') 非阻塞挂起、OcAgentState.serializer() 强类型字节流转 Base64 落库、updateState + GraphInput.resume() 跨重启恢复）

## 第 20 篇交付明细（`docs/04、面试篇/20-商业配额计费、双层安全护栏与量化评测面试题预测.md`）

**候选标题（5 个）**：
- 求职派商业配额计费、双层安全围栏与量化评测面试题预测
- 面大厂 Java Agent 岗被连追 12 问，从三阶段防超扣聊到 100 题量化评测
- Token 三阶段防超扣、MCP 零明文鉴权与双层护栏，12 道 Agent 生产面试题全解
- 简历写 Recall@5 涨到 98.33% 怎么自证，求职派商业计费与安全评测 12 连问
- 告别玩具级 Agent 面试，求职派配额计费、防注入护栏与离线评测硬核复盘

**截图来源与待操作占位符清单**：
- 【截图：多租户三桶配额账户结构与扣减顺序图；风格：three-layer；截图目标：展示每日免费额度、VIP周期包与永久加油包按有效期从短到长依次核销的规则；关键词：三桶配额模型、有效期优先、尾差兜底】（需自行绘制或截图）
- 【截图：长耗时流式推理下悲观锁耗尽连接池与事后直扣并发超支对比图；风格：data-board；截图目标：对比长事务锁、事前直扣、事后直扣在并发吞吐与资损控制上的缺陷；关键词：慢IO连接池耗尽、TOCTOU并发穿透、预扣与实结分离】（需自行绘制或截图）
- 【截图：TCC三阶段配额流水状态流转与乐观锁防超扣泳道图；风格：swimlane；截图目标：展示独立短事务预占冻结、流结束后多退少补实结、异常全额释放及唯一索引防重流程；关键词：预占冻结、乐观锁重试、唯一索引幂等】（需自行绘制或截图）
- https://cdn.paicoding.com/paicoding/b2f65be7917bf744635e18bad42a4d52.png（微信支付会员充值与订单状态流转，复用归档实测图）
- https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png（双轨认证拦截与上下文传递架构，复用归档实测图）
- 【截图：MCP服务端无状态端点与SSE握手报文落库自动重放恢复图；风格：swimlane；截图目标：展示服务端滚动重启后从数据库读取历史initialize与initialized报文静默重建会话的过程；关键词：Streamable-HTTP、握手报文重放、客户端退避重连】（需自行绘制或截图）
- 【截图：前置安全围栏闭合标签实体转义与不可信边界隔离清单；风格：checklist-card；截图目标：展示高危正则拦截、伪造闭合标签实体转义、不可信XML包裹与系统隔离规则前置的纵深防线；关键词：间接提示词注入、闭合标签防逃逸、工具返回隔离】（需自行绘制或截图）
- 【截图：流式跨分片URL安全边界缓冲与当轮召回白名单核验机制图；风格：skill-card；截图目标：展示流式输出缓冲区探测半截URL前缀与结束定界符、拼接完整后再比对当轮检索白名单的过程；关键词：召回白名单、流式边界缓冲、零额外Token核验】（需自行绘制或截图）
- https://cdn.paicoding.com/stutymore/10-tool-context-path-20260725103305-cc2b5719.png（跨拦截器链与异步线程的安全传递路径，复用归档实测图）
- 【截图：求职派100题黄金基准离线评测集结构与检索指标对比看板；风格：data-board；截图目标：展示30题意图路由、25题防截断提取、30题混合检索对比V2多词模糊查询及15组安全围栏实测指标；关键词：100题黄金样本、多词OR-LIKE基线、离线与线上评测边界】（需自行绘制或截图）

**核心技术机制与数据事实出处清单**：
- 三桶配额账户模型（默认免费 50,000 Token、VIP 月/季/年/终身档位 2M/7M/30M/100M、乐观锁 @Version、惰性重置 daily_reset_date）与三阶段幂等流水（RESERVE / SETTLE / RELEASE / GRANT、唯一键 uk_quota_ledger_biz_phase、最多 8 次退避重试、16 线程防超扣压测）：app/src/main/java/com/git/hui/jobclaw/user/dao/entity/UserQuotaAccountEntity.java、QuotaLedgerEntity.java、JpaQuotaManager.java 及 core/src/main/java/com/git/hui/jobclaw/core/quota/QuotaGuardMiddleware.java
- 微信支付 V3 异步回调与主动查单并发防护（selectByIdForUpdate 行锁校验旧状态 + RECHARGE_{id} 唯一 GRANT 流水 12 线程并发压测）：app/src/main/java/com/git/hui/jobclaw/user/service/RechargeService.java（第 257-436 行）与 app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java（第 847-897 行）
- MCP 访问令牌签发与鉴权（jc_mcp_ 前缀、24 字节 SecureRandom、64 位 SHA-256 唯一索引 uk_mcp_token_sha256、14 位掩码前缀、每分钟限流返回 HTTP 429、状态吊销返回 401）及 SSE 会话持久化重放：app/src/main/java/com/git/hui/jobclaw/oc/mcp/token/McpApiTokenService.java、McpApiTokenEntity.java、PermissionCheckInterceptor.java、McpSessionService.java
- 前置与后置双层安全围栏（Order=HIGHEST_PRECEDENCE+100 限流与中英文越狱正则、</untrusted_content> 闭合标签实体转义与系统隔离准则前置；Order=80 当轮召回 URL 白名单核验、括号配对剥离尾随标点与 findSafeFlushIndex 流式跨分块边界缓冲）：core/src/main/java/com/git/hui/jobclaw/core/guardrails/InputGuardrailAdvisor.java、OutputGuardrailAdvisor.java、GuardrailContext.java
- 跨异步线程上下文传递与 OpenTelemetry GenAI 观测（TransmittableThreadLocal、JobClawApplication 启动前 Schedulers.addExecutorServiceDecorator 包装 boundedElastic、gen_ai.agent.route / gen_ai.chat.reasoning / gen_ai.tool.execute 三层父子 Span 与高低基数标签分离）及监控 SQL 聚合下推：app/src/main/java/com/git/hui/jobclaw/JobClawApplication.java、core/src/main/java/com/git/hui/jobclaw/core/monitor/GenAiTracingSupport.java、GenAiTracingMiddleware.java、app/src/main/java/com/git/hui/jobclaw/llm/dao/repository/LlmInvocationRepository.java
- 100 题求职黄金基准离线评测集与实测数据（30 题意图路由准确率 100.00%、规则层命中率 90.00%；25 题抽取触发 2 次截断二分重试 100.00% 恢复；30 题混合检索对比 V2 多词 OR-LIKE 基线 Recall@5 从 76.11% 升至 98.33%、Recall@10 从 79.17% 升至 100.00%、NDCG@10 从 75.15% 升至 98.52%；15 组护栏 100.00% 拦截与 0.00% 误杀）：app/src/test/java/com/git/hui/jobclaw/eval/JobClawOfflineEvalSuiteTest.java 及 app/src/test/resources/eval/*.json
