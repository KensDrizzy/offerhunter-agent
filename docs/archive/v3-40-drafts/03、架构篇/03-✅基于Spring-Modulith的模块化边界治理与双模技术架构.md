---
title: ✅基于Spring-Modulith的模块化边界治理与双模技术架构
shortTitle: Modulith治理与双模技术架构
description: 深度拆解求职派V3真实技术栈选型、22模块SPI依赖倒置、Spring Modulith无环边界单测守护，以及全环境MySQL8+Liquibase同构数据层与本地轻量缓存、生产可选Redis双模演进架构。
keywords:
  - Spring Modulith
  - Spring Boot 4
  - 双模架构
  - Liquibase
  - 模块化单体
  - 技术架构设计
tag:
  - 架构
  - SpringBoot
category:
  - AI
author: 沉默王二
date: 2026-11-13
---

大家好，我是二哥呀。

软件工程里有一条残酷的熵增定律：不管立项第一天架构图画得多漂亮，只要团队里没人拿编译期规则和自动化单测把模块边界锁死，不出三个月，用户模块就会偷偷注入采集仓库，统计服务就会顺手改掉职位实体，整套代码最终退化成谁也不敢乱动的泥球。开源实战项目还常年卡在另一个两难困境里：如果一上来就强依赖外部数据库、缓存集群和搜索集群，初学者拉下代码配三天环境都跑不起来；可如果全靠内存玩具凑合，上了生产环境又根本扛不住真实并发。

在重构求职派 V3 的过程中，我顺手清理了早期历史文档里残留的“JDK 17、Spring Boot 3”甚至把表格解析库拼写成“FactExcel”的过时描述，围绕最新主干源码确立了“外层 Maven 多模块物理隔离 + 内层 Spring Modulith 架构守护 + 全环境 MySQL 8 同构与检索缓存双模扩展”的技术架构体系。今天这一篇，我们就掀开引擎盖，看看这套兼顾本地免外部搜索缓存集群快速启动与企业级严谨持久化的模块化架构是怎么搭起来的。系好安全带，我们粗粗发～

## 01、真实技术栈校准：Java-21与Spring-Boot-4生产底座选型

审视一套技术架构，第一步得把仓库根配置里的真实版本账本核对准确。求职派 V3 全线建立在新一代 Java 企业级生态之上：底层编译与运行基线采用 Java 21（充分利用不可变记录类 `record`、模式匹配与文本块提升领域模型表达力），Web 与依赖注入核心采用 Spring Boot `4.0.5`，大模型接入底座采用里程碑版本 Spring AI `2.0.0-M4`，模块化治理采用 Spring Modulith `2.0.3`，多步状态图工作流采用 LangGraph4J `1.6.0-rc4`。

在检索、采集与后台调度扩展层，系统内嵌单包 Apache Lucene `9.12.3` 实现关键词与稠密向量同库混合检索，集成 Playwright `1.52.0` 配合 Jsoup `1.18.3` 与 Hutool `5.8.38` 处理动态渲染网页抓取，使用 FastExcel `1.2.0` 解析大体积招聘表格，依托 JobRunr `8.5.1`（基于 `jobrunr-spring-boot-4-starter`）驱动持久化定时与周期任务，并采用 Auth0 `java-jwt:4.4.0` 与微信支付 `wechatpay-java:0.2.17` 支撑认证和商业交易。前端工作台则基于 React 19、Next.js 15、TailwindCSS 与 shadcn/ui 构建。

![求职派多模块工程分层视图](https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083134.png)

升级到 Spring Boot 4.0.5 与 Spring AI 2.0.0-M4 后，类路径里藏着一个极易让老手踩坑的技术细节——双版本 Jackson 序列化库共存边界。Spring Boot 4 与 Spring AI 2.0 的结构化输出转换器及 MCP 协议传输层全面迁入了 Jackson 3 命名空间（包路径为 `tools.jackson.databind.*`），而部分存量工具类与第三方支付 SDK 仍在使用经典的 Jackson 2（`com.fasterxml.jackson.databind.*`）。我们在核心层工具与批量提取器中明确划清了二者的职责边界，涉及大模型 JSON Schema 生成与 MCP 序列化时统一遵循 `tools.jackson.*` 规范，从根源上规避了运行时类型转换异常。

```mermaid
flowchart TB
    subgraph UI["前端交互与外部接入层"]
        FE["React 19 + Next.js 15 静态工作台"]
        IM["微信 ClawBot / 钉钉 / 飞书 / WebSocket"]
        MCP_C["Claude Code / Cursor 等外部 MCP 客户端"]
    end

    subgraph Runtime["Java 21 + Spring Boot 4.0.5 核心技术栈"]
        SAI["Spring AI 2.0.0-M4（多模态 / Advisor / MCP）"]
        LG["LangGraph4J 1.6.0-rc4（持久化状态图与断点审批）"]
        MOD["Spring Modulith 2.0.3（模块依赖有向无环守护）"]
        LUC["Apache Lucene 9.12.3（BM25 + HNSW 混合检索引擎）"]
        JR["JobRunr 8.5.1 + Playwright 1.52.0 + FastExcel 1.2.0"]
    end

    subgraph Data["同构数据库与双模检索缓存层"]
        DEV_DB["全环境数据底座：MySQL 8 + Liquibase 幂等变更集"]
        PROD_DB["双模弹性扩展：本地 Lucene/Guava/分段锁 YAML -> 生产可选 Redis"]
    end

    UI --> Runtime --> Data
```

【截图：根pom.xml核心依赖版本矩阵与双版本Jackson包路径对照卡；风格：skill-card；截图目标：核实Java21、SpringBoot4.0.5、SpringAI2.0、Modulith2.0.3与Lucene9.12.3真实选型；关键词：技术栈全景、SpringBoot4、版本治理】

**选新不盲目追新，摸清底层依赖库的包演进边界并选准轻量高效的组件，技术底座才能站得稳。**

## 02、外层Maven物理隔离与SPI依赖倒置契约

确定了技术选型，接下来解决第一个核心架构命题：22 个 Maven 模块之间如何做到“下层不感知上层，业务智能体不耦合后台数据库实体”？

在求职派的物理工程布局中，`core` 模块处于依赖金字塔的最底端，而 `app` 模块处于最顶端负责最终装配。这就会引出一个经典的工程矛盾：位于 `agents/` 目录下的岗位推荐智能体、人岗匹配诊断智能体以及位于 `plugins/` 目录下的混合检索插件，在运行时都需要查询正式职位库或者把诊断得分写入多租户投递看板表；而这些 JPA 实体类与数据库仓库全都定义在顶层的 `app` 模块里。如果让 `agents` 或 `plugins` 在 Maven 层面反向引入 `app`，瞬间就会酿成致命的循环依赖编译报错。

求职派采用标准的 SPI（服务提供者接口）依赖倒置模式化解了这一难题。我们在最底层的 `core` 模块中定义纯洁的领域数据契约与服务接口，并通过 Java 接口默认方法或 `@ConditionalOnMissingBean` 提供无外部依赖的兜底实现：

```java
// core/src/main/java/com/git/hui/jobclaw/core/guardrails/GuardrailConfiguration.java
@Bean
@ConditionalOnMissingBean(RateLimiterSpi.class)
public RateLimiterSpi rateLimiterSpi(GuardrailProperties properties) {
    return new GuavaSlidingWindowRateLimiter(
            properties.getMaxRequestsPerWindow(), properties.getRateLimitWindow());
}
```

同样的设计贯穿了职位检索接口、个人投递看板服务接口以及算力配额管理接口：例如 `core` 默认提供一个基于内存的配额管理器，使得任何一个单独的智能体模块在脱离 `app` 的情况下也能独立编译和跑单元测试；等到 `app` 模块启动组装整个应用时，再由标注了 `@Primary` 的关系型数据库配额管理器（底层操作配额账户表与三阶段流水表）自动接管线上流量。这种“接口下沉核心层、默认实现保单测、生产实现留装配层”的三段式手法，让 22 个子模块的依赖箭头整齐划一地指向 `core`。

```mermaid
flowchart BT
    CORE["core 模块：定义配额/职位检索/投递看板/限流 SPI 接口与内存兜底实现"]
    AGENTS["agents 与 plugins 模块：仅面向 core 中的 SPI 接口编程（零 JPA 实体耦合）"]
    APP["app 装配模块：提供 @Primary 数据库实现类并组装全量运行实例"]

    AGENTS -->|"编译期单向依赖"| CORE
    APP -->|"实现 SPI 接口并装配"| CORE
    APP -->|"聚合挂载"| AGENTS
```

【截图：core层SPI接口定义与app层Primary数据库实现类依赖反转示意图；风格：three-layer；截图目标：证明业务智能体与插件通过SPI接口干净解耦顶层Web与数据库实体；关键词：依赖倒置、SPI契约、无环编译】

**用编译期的物理模块边界挡住随手乱引包的冲动，再用依赖倒置把底层契约与上层持久化优雅拆开，扩展新插件就像插拔 U 盘一样省心。**

## 03、内层Spring-Modulith边界声明与无环架构守护单测

外层 Maven 模块管住了跨子工程的依赖，那顶层 `app` 模块内部呢？要知道 `app` 里面同时住着全局配置（`configs`）、职位与投递看板及 MCP 治理（`oc`）、多源智能采集（`gather`）、用户会员支付与配额账本（`user`）、大模型调用审计（`llm`）以及状态图断点审批（`agents`）等多个业务域。都在同一个源码树下，怎么防止开发同学写着写着在 `configs` 里反向调用 `user`，把内部搅成一锅粥？

V3 引入了 Spring Modulith `2.0.3`，在每个业务域根包下放置 `package-info.java`，通过 `@ApplicationModule` 显式声明模块名与允许访问的下游依赖白名单（`allowedDependencies`）：

```java
// app/src/main/java/com/git/hui/jobclaw/llm/package-info.java
@org.springframework.modulith.ApplicationModule(
        id = "llm",
        displayName = "大模型调用审计与计量统计模块",
        type = org.springframework.modulith.ApplicationModule.Type.OPEN,
        allowedDependencies = {"user"}
)
package com.git.hui.jobclaw.llm;
```

翻看全套包声明，一张严密的有向无环依赖图跃然纸上：`configs` 与共享抓取契约 `jobfetch` 声明 `allowedDependencies = {}`，属于零业务依赖的最底层基石；`oc` 仅允许依赖 `configs` 与 `jobfetch`；`gather` 允许依赖 `configs`、`oc` 与 `jobfetch`；`agents` 状态图模块允许协调 `configs`、`oc`、`gather` 与 `jobfetch`；`user` 允许依赖 `configs` 与 `gather`；`llm` 审计模块仅允许单向依赖 `user` 查询租户信息。任何超出白名单的跨包引用或隐式环路，都会违反架构契约。

光写声明还不算完，必须让持续集成在每次跑测试时自动执法。这里我踩过一个真实的小坑：核心层引入的 `spring-modulith-starter-core` 默认把核心校验包 `spring-modulith-core` 设为了运行时（`runtime`）作用域，导致在测试编译阶段拿不到校验类。我们在 `app/pom.xml` 中显式补齐了 `<scope>test</scope>` 的 `spring-modulith-core` 依赖，并编写了架构守护单元测试：

```java
// app/src/test/java/com/git/hui/jobclaw/ModulithStructureTest.java
@Test
void verifyModularArchitectureAndNoCyclicDependencies() {
    ApplicationModules modules = ApplicationModules.of(JobClawApplication.class);
    modules.verify();
}
```

短短两行 `ApplicationModules.of(...).verify()`，在每次执行 `./mvnw test` 时都会扫描字节码中的全部类引用关系。一旦有人破坏了单向依赖规则或者制造出包间循环依赖，单元测试当场红灯报错，把架构腐化扼杀在代码合入之前。

```mermaid
flowchart TD
    LLM["llm（调用审计与统计）"] --> USER["user（用户/微信支付/配额账本）"]
    AGENTS_M["agents（LangGraph4J 状态图与断点审批）"] --> GATHER["gather（多源职位采集）"]
    AGENTS_M --> OC["oc（正式库/投递看板/MCP 令牌）"]
    USER --> GATHER
    USER --> CFG["configs（全局字典与动态环境配置）"]
    GATHER --> OC
    GATHER --> CFG
    GATHER --> JF["jobfetch（抓取共享契约）"]
    OC --> CFG
    OC --> JF
```

【截图：模块化边界守护单测绿灯通过结果与业务模块DAG图；风格：whiteboard；截图目标：证明app内部六大业务域均受Spring-Modulith无环与依赖白名单强制校验保护；关键词：Spring-Modulith、架构守护单测、无环依赖】

**写在文档里的架构规范只能防君子，写进自动化单测里的字节码边界校验才能稳稳守住工程底线。**

## 04、全环境MySQL同构与检索缓存双模基础设施演进

搞定了代码结构的内外治理，我们再来拆解求职派在基础设施层上的“同构数据库 + 双模中间件”演进契约。早期不少实战项目为了省事在开发态挂一套嵌入式数据库并开启 ORM 自动改表，上线才切回 MySQL 跑迁移脚本，结果开发期埋下的方言分叉与变更集漏测问题全拖到了发版前夜爆发；而如果在本地强制要求安装笨重的分布式搜索集群与外部缓存集群，又会把开发者的本机内存榨干。

求职派把这两类诉求切分得清清楚楚：在关系型数据库层，`dev`、`test`、`prod` 全环境统一采用 **MySQL 8 + Liquibase** 同构演进，默认激活的 `dev` 模式与生产模式一样强制设置 Hibernate `ddl-auto: none`，配置好 `.env` 后敲一行 `./mvnw spring-boot:run -pl app` 即可自动创建目标库（`createDatabaseIfNotExist=true`）并执行全量变更集与种子字典初始化。而在检索、限流与会话层，本地默认保持零额外中间件体验：职位混合检索在进程内读写工作空间下的本地持久化 Lucene 9.12.3 索引文件，未配远程向量密钥时自动退化为结构化过滤加 BM25 词项检索；限流与去重由进程内 Guava 滑动窗口缓存承接；多租户对话历史则通过 128 槽位分段锁加临时文件原子移动安全落入本地 YAML：

```java
// core/.../agent/memory/FileSystemChatMemoryRepository.java
private final Striped<Lock> conversationLocks = Striped.lock(128);
// 会话级分段锁串联“读取 -> 合并 -> 临时文件原子移动替换”，消除并发写覆盖
```

当应用通过 `-Ptest` 或 `-Pprod` 部署至云服务器集群时，Maven 自动加载对应环境目录（`resources-env/test` 或 `prod`）下的连接池与调度参数，底层数据库共享同一份 `db.changelog-master.xml` 幂等账本；检索侧在保持同源 Lucene 混合索引的同时支持挂载阿里云百炼远程重排模型提升排序精度；限流、消息去重与配额热缓存则支持通过配置项 `jobclaw.infra.redis.enabled=true` 按需挂载外部 Redis 扩展实现。

![多环境同构数据库与工作空间文件组织](https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083233.png)

```mermaid
flowchart LR
    subgraph DB["全环境同构数据底座（dev / test / prod）"]
        MYSQL["MySQL 8 自动建库 + Hibernate none + Liquibase 增量迁移"]
    end

    subgraph Dev["本地轻量开发态（默认 dev）"]
        L_LOCAL["本地 Lucene 9 索引（无向量密钥自动退化 BM25）"]
        G_CACHE["Guava 滑动窗口限流与 128 分段锁原子文件"]
    end

    subgraph Prod["生产高可用扩展态（-Ptest / -Pprod）"]
        L_REMOTE["Lucene 9 混合索引 + 远程精排模型"]
        REDIS_OPT["按需激活外部 Redis 分布式限流与幂等扩展"]
    end

    DB --> Dev
    DB --> Prod
    Dev ==>|"Profile 资源隔离 + 运行期条件装配"| Prod
```

【截图：多环境application-dal同构配置与双模缓存扩展对比卡片；风格：checklist-card；截图目标：证明全环境统一MySQL8+Liquibase消除方言分叉，同时检索缓存层支持本地免集群与生产可选Redis平滑演进；关键词：MySQL同构、双模缓存、Maven-Profile、Liquibase演进】

**把关系型表结构全环境锁进 MySQL 8 与 Liquibase 是为了敬畏账务与数据安全，把检索与限流默认留在进程内是为了保护开发者的本地调试心流。**

## 05、对外三视图交付、多模态能力演进与双轨鉴权

站在客户端交互视角看，求职派对外暴露了三种标准交付视图，共用同一套领域服务底座。第一种是面向人类用户的可视化前端视图，`ui-react/` 下的 Next.js 15 应用经静态导出编译后打包进后端静态资源目录，部署时单个可执行 JAR 包即囊括前后端全部资产；第二种是统一以 `/api/` 为前缀的 REST 与 SSE 接口视图，支撑后台职位管理、人工断点审批以及实时推送采集进度；第三种是挂载在 `/api/mcp` 的模型上下文协议服务端视图，让外部 AI 编程助手能够跨进程安全检索求职派的精选岗位库。

在内部应用能力层，系统把早期分散的 AI 调用收拢为一套多模态自适应处理机制：面对纯文本与 CSV/Excel 表格，系统通过预估算力预算与递归二分防截断提取器稳定产出结构化草稿；面对 JavaScript 动态渲染的招聘官网，自动借出有界并发池中的无痕浏览器页面等待渲染完成后提取正文；而一旦检测到用户上传的是宣讲会实拍图或长海报截图，底层调用器会自动识别图像媒体类型并无缝切换至具备视觉理解能力的多模态模型解析岗位要素，无需用户手动干预。

![双轨认证拦截与上下文传递架构](https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png)

安全鉴权配合这三种视图实行双轨治理：常规浏览器与管理后台请求走基于 `Authorization` 头的 JWT 无状态令牌校验（默认 30 天有效期，配合自定义角色权限注解控制管理员、VIP 与普通用户边界）；而 `/api/mcp` 外部工具调用请求则走专门的 `jc_mcp_` 前缀令牌鉴权，拦截器计算传入令牌的 SHA-256 哈希值查库核验授权范围、过期时间与每分钟调用速率上限，全面告别了早期拿明文第三方标识充当访问凭证的临时做法。

```mermaid
flowchart TB
    CLIENT1["浏览器工作台与管理后台"] -->|"JWT 令牌 + 角色权限注解拦截"| WEB["Spring MVC 控制器与 SSE 推送端点"]
    CLIENT2["外部 AI 助手（Claude Code / Cursor）"] -->|"jc_mcp_ 令牌 SHA-256 查表 + 每分钟限流"| MCP["MCP Server 端点 (/api/mcp)"]
    WEB --> CAP["统一多模态与工具能力层（二分防截断提取 / 视觉模型自动切换 / Playwright 并发池）"]
    MCP --> CAP
```

【截图：单JAR静态资源交付结构与JWT及MCP双轨鉴权拦截流程图；风格：swimlane；截图目标：展示三种对外视图如何通过双轨安全鉴权共享底层多模态AI能力；关键词：三视图交付、多模态切换、双轨鉴权】

**一套领域内核向外衍生页面、接口与标准工具协议三种视图，并用双轨凭证各自守门，系统对外协作半径一下子就打开了。**

## 06、跨异步线程上下文传递与全栈可观测性设计

在同步阻塞的传统增删改查应用里，拿一个普通的 `ThreadLocal` 存当前登录用户编号就能一路用到数据库层。但在求职派这样重度异步化的智能体平台里，一条请求进门先被丢进 `@Async` 事件总线线程池，接着进入 Project Reactor 响应式流线程逐字生成，中间还可能触发后台任务调度线程，普通线程局部变量刚切一次线程就丢得干干净净，导致下游既不知道该按哪个用户的偏好选模型，也记不清这笔 Token 消耗该算在谁头上。

求职派全仓统一采用阿里开源的 `TransmittableThreadLocal`（`2.14.5`）承载请求级用户身份上下文与当前轮查询提示，并用修饰器包装异步执行线程池，确保跨线程任务派发时租户身份自动拷贝延续。在此基础上，V3 利用已引入的 Micrometer `ObservationRegistry` 建立了符合 OpenTelemetry GenAI 语义约定的全栈观测体系，在路由器、ReAct 迭代循环与工具调用处埋入标准追踪指标（涵盖模型系统名、请求模型标识、业务智能体名称、调用工具名以及输入输出 Token 用量），并对采样的提示词与响应正文做敏感凭证正则脱敏。

而在管理后台高频查看的“大模型用量监控大盘”上，早期代码曾把调用记录全表拉进 JVM 内存做循环累加，数据量稍微上万就会引发突出的内存毛刺。V3 将全局及按租户维度的统计计算统一下推至数据库层，通过构造器投影一次聚合完成：

```java
// app/.../llm/dao/repository/LlmInvocationRepository.java
@Query("""
        select new com.git.hui.jobclaw.llm.dao.repository.LlmOverviewStats(
            count(i), sum(case when i.outcome = 'SUCCESS' then 1L else 0L end),
            sum(i.durationMs), sum(i.totalTokens), sum(i.estimatedCost))
        from llm_invocation i where (:userId is null or i.jobClawUserId = :userId)
        """)
LlmOverviewStats aggregateOverview(@Param("userId") String userId);
```

这一处下推改造兼顾了全局总览（`userId` 传空）与单租户账单筛选两种场景，配合不可变统计投影记录类的紧凑构造器自动兜底空表零值，把原本复杂度随历史调用量线性膨胀的内存遍历压缩成了单行投影返回，让后台监控大盘即使累积百万级交互流水也能保持毫秒级打开速度。

```mermaid
sequenceDiagram
    participant HTTP as "接入线程（解析租户上下文存入 TTL）"
    participant ASYNC as "@Async 路由线程与 Reactor 流线程"
    participant OBS as "Micrometer ObservationRegistry (gen_ai.*)"
    participant DB as "监控存储与 SQL 聚合下推查询"

    HTTP->>ASYNC: TTL 自动跨线程传递用户身份与本轮查询提示
    ASYNC->>OBS: 记录模型标识、智能体名、工具耗时与输入输出 Token
    OBS->>DB: 脱敏持久化调用记录与单次请求明细
    DB-->>HTTP: 后台大盘通过 COUNT/SUM 构造器投影单次聚合秒开返回
```

【截图：大模型交互追踪指标面板与SQL聚合优化前后耗时对比图；风格：data-board；截图目标：证明TTL跨线程上下文传递、OpenTelemetry语义埋点与SQL聚合下推构成高效可观测底座；关键词：TransmittableThreadLocal、GenAI可观测、SQL聚合下推】

**异步架构最怕变成摸黑飞行的黑盒，靠跨线程上下文把身份串起来、靠语义埋点与数据库聚合把账算清楚，线上排障才能胸有成竹。**

## ending

拆完这一篇，求职派 V3 的技术架构骨架就已经纤毫毕现了：外有 22 个 Maven 模块与 SPI 接口划清物理楚河汉界，内有 Spring Modulith 架构单测盯死业务域单向依赖，下有全环境 MySQL 8 + Liquibase 同构底座与检索缓存双模扩展兼顾开发体验和生产稳健，上有 TTL 跨线程追踪与双轨安全鉴权保驾护航。

【耐得住时间考验的工程架构不靠堆砌昂贵的分布式全家桶，而靠每一条依赖箭头都有编译期或单测约束，每一份外部组件都能在本地轻装上阵、在生产按需扩容。】

看懂了模块边界与基础设施演进机制，本模块最后一篇重头戏，我们将深入 `db.changelog-master.xml` 的最新 7 组变更集，把支撑多租户投递、三阶段幂等配额账本、状态图持久化快照与安全令牌的核心数据库表结构逐一拆透。我们下期见。

### 如何把求职派写到简历上？

**项目名称**：JobClaw（求职派）模块化多租户智能体平台（架构治理与弹性底座）

**项目简介**：基于 Java 21、Spring Boot 4.0.5 与 Spring Modulith 构建的模块化多租户智能体平台，通过内外双层模块化治理、SPI 依赖倒置、全环境 MySQL 8 + Liquibase 同构数据层及双模检索缓存演进，兼顾本地轻量化联调与生产环境高可靠商业运行。

**核心技术栈**：Java 21、Spring Boot 4.0.5、Spring AI 2.0、Spring Modulith 2.0.3、Apache Lucene 9.12.3、MySQL 8、Liquibase、JobRunr 8.5、TransmittableThreadLocal、Micrometer。

**核心职责**：
- 规划 6 大顶层模块组共 22 个 Maven 子工程分层架构，基于 SPI 依赖倒置下沉检索、配额、看板与限流契约，解耦业务智能体与顶层持久化实体；引入 Spring Modulith 声明业务域依赖白名单并编写字节码架构守护单测，阻断跨包循环依赖。
- 推进 `dev / test / prod` 全环境关系型数据库同构治理，统一采用 MySQL 8 与 Liquibase 声明式幂等变更集消除多环境方言偏差；检索与限流层设计条件化双模方案，本地采用持久化 Lucene 索引、Guava 滑动窗口与 128 槽分段锁原子文件免除外部集群依赖，生产态按需挂载外部 Redis 扩展。
- 统一构建 Next.js 静态工作台、REST/SSE 接口与 `/api/mcp` 工具服务端三视图交付体系，落地网页端 JWT 角色鉴权与外部工具端 SHA-256 哈希令牌加每分钟滑动桶限流的双轨安全认证。
- 集成 `TransmittableThreadLocal` 解决 `@Async` 事件总线、响应式流与后台调度线程池切换导致的租户上下文丢失问题，结合 Micrometer 输出符合 OpenTelemetry GenAI 语义规范的追踪埋点与敏感信息脱敏日志。
- 重构大模型用量监控大盘统计查询，将原全表拉取至 JVM 内存遍历汇总优化为支持按租户筛选的数据库端 `COUNT/SUM` 构造器投影聚合下推查询，消除高数据量下的堆内存抖动并实现大盘毫秒级响应。
