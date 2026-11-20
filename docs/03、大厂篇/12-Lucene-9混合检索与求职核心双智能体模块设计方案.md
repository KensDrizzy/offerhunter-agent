---
title: 求职派 Lucene 9 混合检索与求职核心双 Agent模块设计方案
shortTitle: 混合检索与求职双 Agent
description: 基于求职派 JobClaw 最新源码，拆解嵌入式 Apache Lucene 9.12.3 混合检索引擎、RRF 倒数秩融合与双模 Rerank 精排，详解岗位匹配度诊断Agent、VIP 四阶段模拟面试官及多租户投递订阅推送设计。
keywords:
  - 求职派
  - JobClaw
  - Apache Lucene 9
  - 混合检索
  - RRF倒数秩融合
  - AI Agent实战
  - Spring AI
tag:
  - 实战项目
  - Agent
category:
  - 知识星球
author: 沉默王二
date: 2026-11-18
head:
  - - meta
    - name: keywords
      content: 求职派, JobClaw, Apache Lucene 9, 混合检索, BM25, HNSW, RRF, Rerank, 岗位匹配度诊断, 模拟面试Agent, JobRunr
---

大家好，我是二哥呀。

前阵子我在本地复盘求职派早期的搜岗日志时，看到一条让我哭笑不得的记录。一位球友在会话界面输入提示词，想找“上海月薪 25k 以上、做大模型 RAG 或状态图编排的 Java 岗位”，后台跑完查询后，排在首位的居然是一条刚入库不久、写着“薪资面议”的传统报表开发岗，而职位库里明明躺着两条技术标签带 `Spring AI` 与 `LangGraph4J` 的高薪岗位，却连前十都没挤进去。

顺手再翻几条求职辅导会话，类似的工程短板还会连着冒出来。候选人搜出心仪岗位后让通用模型评估简历匹配度，模型顺着讨好型语气随手打个 85 分，连“要求硕士学历”的硬门槛都漏看了，改写简历示例时还凭空编出一串虚构的压测吞吐量；等切到模拟面试环节，聊不到五轮模型就忘了自己面到哪一步，更别提把暴露出来的知识盲区留到下一场复盘。

![求职派工作台交互预览](https://cdn.paicoding.com/paicoding/5a40d7fcba0eba9eb866c63f147dbb3e.png)

这一篇我们就站在纯后端与 Agent 工程设计的视角，对照求职派（JobClaw）的最新源码，把求职业务最核心的四大后端模块一次讲透。全文覆盖嵌入式 `Apache Lucene 9.12.3` 混合检索引擎、岗位匹配度诊断 Agent、VIP 四阶段状态化模拟面试官，以及多租户九阶段投递看板与增量新岗主动推送机制。

## 01、功能需求与数据库模糊搜岗痛点

在求职派的整体架构里，网关层解决了多端消息收发，Harness解决了上下文预算与工具调度，而决定求职者留存与付费转化的业务重心，全落在“找准岗位、改好简历、练熟面试、盯紧进度”这四个连续动作上。

对标企业级检索与对话模块的设计规范，求职派求职核心域承载了四块业务能力：

- **岗位混合检索与推荐**：支持城市、薪资区间、学历、招聘类型等硬条件过滤，结合关键词权重检索与语义向量检索召回候选岗位，在零命中时自动探测相邻城市或放宽条件给出二次改写建议。
- **人岗多维差距诊断**：融合工作区持久画像与当前会话简历摘要，核验学历与年限门槛、计算技能重合度、识别项目量化指标缺口，输出 `5` 到 `98` 分的确定性评分并用占位符约束改写示例，支持无损写回个人看板。
- **VIP 状态化模拟面试**：面向付费会员开放双通道门禁，依托磁盘持久化的计划笔记按“八股问答、项目深挖、场景设计、综合复盘”四阶段单活推进，实施回答深度判定与单阶段最多 `2` 次追问，收尾时区分已提问薄弱点写入情景记忆。
- **多租户投递看板与增量订阅推送**：将个人九阶段求职进度与全局公共职位表物理隔离，联动持久化调度引擎按租户隔离触发笔面试提醒，基于自增主键单调游标扫描新上架岗位并跨 IM 通道容错送达。

这四块能力涉及的后端核心技术选型如下表所示。

| 功能模块 | 技术选型 | 工程考量 |
|---|---|---|
| 嵌入式全文与向量检索 | Apache Lucene 9.12.3（`lucene-core`） | 本地文件持久化近实时索引，免装外部搜索集群，支撑加权 BM25 与余弦 HNSW 检索 |
| 多路召回融合与重排 | RRF（`k=60`）+ 本地四维精排 / 阿里百炼 `gte-rerank` | 消除词项分与向量分量纲差异，未配云端密钥或超时自动降级本地公式精排 |
| Agent推理与工具编排 | Spring AI 2.0.0-M4 + ToolContext | 绑定 `/match` 与 `/interview` 快捷指令，跨线程传递租户标识与输出护栏链接白名单 |
| 面试阶段状态与长期记忆 | JSON 计划笔记（`ATOMIC_MOVE`）+ YAML 情景记忆 | 强制单活子任务约束防多轮对话跑偏，持久化已考察薄弱点供跨会话召回 |
| 多租户存储与变更管理 | MySQL 8 + Spring Data JPA + Liquibase | 联合唯一索引保障幂等写入，版本化脚本同构演进开发、测试与生产库表 |
| 定时提醒与主动推送 | JobRunr 8.5.1 + 多通道事件总线 | 租户前缀隔离周期订阅作业，合并偏好通道与心跳在线通道逐级降级重发 |

回看早期版本的搜岗实现，很多小伙伴做招聘或商品搜索模块时，上来习惯先用数据库的 `LIKE` 模糊查询顶一下。求职派早期也在职位数据访问层用动态条件构造器把岗位方向词拼成一组 `OR LIKE` 子句，末尾再拼个 `ORDER BY id DESC` 分页返回。

```java
// app/src/main/java/com/git/hui/jobclaw/oc/dao/repository/OcRepository.java
for (String position : req.getPositionList()) {
    subQuery.add(criteriaBuilder.like(root.get("position"), "%" + position + "%"));
}
predicates.add(criteriaBuilder.or(subQuery.toArray(new Predicate[0])));
```

这段只有四行的查询代码，放到真实求职场景里立马暴露出三处硬伤：

- **正文与标签词漏召回**：不少大厂校招岗位的标题只写“后端研发工程师”或“软件开发工程师”，关键技术要求如 `LangGraph4J`、`MCP`、`Netty` 藏在岗位职责正文或技能标签里，只扫标题列的模糊匹配会把高价值岗位全数漏掉。
- **文本薪资无法做数值区间比较**：招聘公告里的薪资格式五花八门，常见的有 `20k-35k*15`、年薪 `30w-50w`、实习日薪 `200-300/天` 以及 `面议`，纯字符串匹配算不出某条岗位是否满足候选人“月薪不低于 25k”的要求。
- **缺乏相关度打分导致排序失真**：数据库 `LIKE` 只有布尔意义上的命中与否，算不出词频饱和度与字段重要度差异，按自增主键倒序返回会让刚入库的擦边球岗位挤占前排。

要在保留“本地零外部中间件一键启动”体验的前提下治好这三处毛病，先得把数据库里的非结构化长文本提炼成可计算的字段。求职派在 Liquibase 变更集 `261113_00000001` 中扩充了正式职位表 `oc_info`，新增 `salary`（原始薪资文本）、`salary_min` 与 `salary_max`（折算月薪千元整型）、`education`（标准化最低学历）、`experience`（工作年限要求）以及 `tech_tags`（逗号分隔技术标签），并建立了 `idx_oc_info_salary(salary_min, salary_max)` 与 `idx_oc_info_edu_exp(education, experience)` 两组复合索引。

职位入库清洗时，结构化解析器会把不同计薪周期统一折算成以千元（`K`）为单位的月薪整数区间。像 `20k-35k*15` 提取出 `salary_min = 20`、`salary_max = 35`；遇到年薪 `30w-50w` 按 `w * 10 / 12` 折算为月薪 K 值；遇到实习日薪 `200-300/天` 按每月 22 个工作日（`day * 22 / 1000`）折算；标为“面议”的岗位则留空整型列，不在索引里写入虚假数值点位。

【截图：旧版SQL模糊匹配与新版嵌入式Lucene混合检索架构对比图；风格：whiteboard；截图目标：展示从单表标题模糊查询加主键倒序升级为结构化字段折算加嵌入式多路召回精排的演进过程；关键词：SQL模糊查询痛点、折算月薪整型列、嵌入式近实时索引】

## 02、嵌入式 Apache Lucene 9 混合检索引擎设计

表结构铺好之后，我们在 `plugins/job-library` 模块基于类路径已有的 `Apache Lucene 9.12.3` 核心包构建了嵌入式持久化混合检索引擎。索引文件落盘在 `${agent.workspace}/lucene/jobs` 目录下，通过文件目录接口配合检索管理器对外提供近实时（NRT）查询能力。

应用启动完成触发就绪事件后，索引同步器按每页 `200` 条的批次分页拉取已发布岗位完成初始建库；每次执行检索前会按最大已索引岗位主键游标（每批 `100` 条）追平遗漏记录；每当后台审批发布新岗位时，还会通过领域事件监听器实时写入单条文档并刷新近实时检索句柄。同时，针对线上存量岗位达数千条且接入远程向量接口的场景，批量建库阶段将文档文本按微批聚合调用向量接口并异步追平，避免在索引写锁内逐条发起同步网络请求拖慢应用启动。

### 保留技术符号的二元驼峰分词与位置增量修正

做技术岗位检索绕不开的头一道坎就是分词器选型。市面上常见的第三方分词扩展包动辄附带十几兆词典文件，遇到 `C++`、`C#`、`TypeScript` 这类中英符号混排的技术词汇还经常切碎丢符号。有一说一，为了切几个岗位标题去背一堆外部词典包的版本兼容债并不划算，我们在模块内部仅凭 `lucene-core` 编写了百余行的轻量级二元与驼峰分词器。

这套分词器针对求职技术词特征定制了三条切分规则：

- **汉字二元重叠切分**：扫描到中日韩统一表意文字时，单字独立出现则输出单字词元，连续多个汉字按步长为 `1` 的滑动窗口做二元切分，例如“后端开发”切分为“后端”、“端开”、“开发”，无需维护词典也能稳定召回复合中文岗位词。
- **保留关键编程语言符号**：扫描到 ASCII 字母或数字开头时，后续字符除了允许字母与数字外，专门放行位置大于词首（`i > start`）的 `+` 号与 `#` 号，统一转为小写词元输出。这样 `C++` 会完整保留为 `c++`，`C#` 会完整保留为 `c#`，不会像默认标准分词器那样削成孤立的字母 `c` 导致搜 `C++` 召回一堆 `C语言` 甚至 `CSS` 岗位。
- **驼峰与复合词子词展开**：当英文词元长度达到 `4` 及以上，且内部存在小写字母跳变到大写字母的驼峰边界时，分词器除了保留完整小写词元外，还会在原字符区间内额外提取出长度不小于 `2` 的小写子词。比如候选人输入 `TypeScript` 或岗位标签写着 `SpringBoot`，词元流会同步产出 `typescript`、`type`、`script` 以及 `springboot`、`spring`、`boot`，不管用户连着搜还是拆开搜都能精准对上。

刚写完这版驼峰子词展开跑单元测试时，控制台当场抛出了一个 `Lucene 9` 底层断言异常，提示首词元的位置增量必须大于零（`first position increment must be > 0 (got 0)`）。第一遍看到这个报错我也愣了一下，翻开词元流校验源码跟了一遍才理清原委。

当字段文本恰好以驼峰词开头（例如 `TypeScript高级研发`）时，完整词 `typescript` 的起止字符偏移量是 `0..10`，首个驼峰子词 `type` 的偏移量是 `0..4`。为了满足 `Lucene 9` 对词元起始偏移量单调不减的强制检查，我们需要先把全部原始词元按 `startOffset` 和 `endOffset` 升序排列。排完序后，较短的 `type`（`0..4`）排到了列表第 `0` 位；假如生成子词时把起始位置为 `0` 的子词位置增量提前写死成 `0`，排在首位的词元位置增量就成了 `0`，触发倒排索引写入器拒收。

```java
// plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/CjkBigramAnalyzer.java
} else if (isAsciiAlphaNum(ch)) {
    int start = i;
    while (i < len && (isAsciiAlphaNum(text.charAt(i))
            || ((text.charAt(i) == '+' || text.charAt(i) == '#') && i > start))) {
        i++;
    }
    String word = text.substring(start, i);
    raw.add(new SliceToken(word.toLowerCase(Locale.ROOT), start, i, 1));
    emitCamelSubTokens(word, start, raw);
}
// 统一排序并重算位置增量
raw.sort(Comparator.comparingInt(SliceToken::startOffset).thenComparingInt(SliceToken::endOffset));
int prevStart = -1;
for (SliceToken tok : raw) {
    int posInc = (tok.startOffset() == prevStart) ? 0 : 1;
    normalized.add(new SliceToken(tok.term(), tok.startOffset(), tok.endOffset(), posInc));
    prevStart = tok.startOffset();
}
```

这段排序与归一化逻辑把 `prevStart` 初始值设为 `-1`。遍历排好序的切片列表时，凡是首次出现在某个起始偏移量的词元（包括偏移量 `0` 处的首个词元 `type`），由于 `0 != -1`，位置增量统一赋为 `1`；紧跟在后面共享同一起始偏移量的同位词元（如同样从 `0` 起头的 `typescript`），位置增量才置为 `0`。说句人话，这就像合唱团排座位，同一个格子站两个人没问题，但排头第一个格子必须先占住第 1 号位置，既守住了偏移量单调不减的底层契约，又让全词与子词共享同一逻辑词位，不会在词频统计时重复加分。

【截图：二元与驼峰分词器词元流偏移量及位置增量调试卡片；风格：skill-card；截图目标：展示C++、C#符号保留及TypeScript驼峰展开后首词元位置增量修正为1的词元序列；关键词：C++与C#符号保留、TypeScript驼峰展开、位置增量归一化】

### 折算月薪区间过滤与双路并行召回

分词器就位后，混合检索模块按“布尔硬过滤预筛 + 加权稀疏词项与稠密向量并行召回”的顺序执行查询。求职搜索和通用网页搜索有个显著区别，候选人的底线条件是硬性的。用户指定找上海或杭州、月薪不低于 25k 的校招岗，语义再相近的北京社招岗或月薪 12k 岗位推过去也是帮倒忙。

前置硬过滤专门负责圈定合法文档集合：

- **发布状态与精确维度过滤**：强制限定 `state = "1"`（仅检索已上架正式岗位），对企业性质、行业、招聘类型建立不分词的精确词项过滤；城市字段在建索引时会自动剥离末尾的“市/省/区”双写词项，确保搜“上海”能命中写着“上海市”的岗位；学历维度按专科至博士映射整型等级，查询时向下兼容匹配小于等于候选人学历等级及“不限”学历的岗位，避免硕士候选人漏掉优秀的本科起投岗位。
- **整型点位月薪区间交集判定**：利用 `IntPoint` 范围查询比对候选人期望薪资区间与岗位折算月薪区间是否存在重叠。

来看月薪过滤的字段对应写法。

```java
// plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java
if (q.minSalary() != null && q.minSalary() > 0) {
    filter.add(IntPoint.newRangeQuery(F_SALARY_MAX, q.minSalary(), Integer.MAX_VALUE),
            BooleanClause.Occur.MUST);
}
if (q.maxSalary() != null && q.maxSalary() > 0) {
    filter.add(IntPoint.newRangeQuery(F_SALARY_MIN, 0, q.maxSalary()),
            BooleanClause.Occur.MUST);
}
```

注意看代码里的交叉比对关系，当用户传入最低期望月薪 `minSalary = 25` 时，查询条件约束的是岗位的薪资上限 `salaryMax >= 25`；当传入最高期望月薪 `maxSalary` 时，约束的是岗位的薪资下限 `salaryMin <= maxSalary`。道理很容易想通，如果一家大厂开的薪资范围是 `20k-35k`，下限虽然是 `20`，但上限 `35` 覆盖了候选人期望的 `25k`；要是拿 `salaryMin >= 25` 去卡，就会把大批薪资跨度宽的优质大厂岗误杀出局。

在硬过滤筛出的文档集合之上，检索引擎取 `poolSize = Math.max(50, topN * 3)` 作为单路召回池容量，并行发起两路召回。

第一路是多字段差异化加权 `BM25` 稀疏检索。我们按照求职信息密度给 8 个文本字段设定了梯度权重，岗位名称 `position` 权重最高设为 `2.5f`，公司名称 `companyName` 与标准化技术标签 `techTags` 各设为 `2.0f`，企业性质文本设为 `1.6f`，工作地点文本设为 `1.4f`，备注 `remarksText` 设为 `1.3f`，招聘对象设为 `1.2f`，长篇岗位公告 `jobAnnouncement` 设为 `1.0f`。标题或技术标签精准命中 `Spring AI` 的岗位得分靠前，正文深处写了 `LangGraph4J` 的岗位也能稳稳进池。

第二路是基于 `KnnFloatVectorField` 与余弦相似度（`VectorSimilarityFunction.COSINE`）构建的 `HNSW` 图稠密向量检索，专门捕捉字面用词不同但语义相通的岗位，例如搜“Agent状态机编排”时召回写着“负责多工具编排工作流研发”的职位。

```java
// plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/HybridJobSearchEngine.java
Query knnQuery = hardFilter != null
        ? new KnnFloatVectorQuery(F_EMBEDDING, queryVec, poolSize, hardFilter)
        : new KnnFloatVectorQuery(F_EMBEDDING, queryVec, poolSize);
TopDocs vecTopDocs = searcher.search(knnQuery, poolSize);
```

这段向量查询把前面构造好的 `hardFilter` 下推到了 `HNSW` 图遍历内部，保证返回的 `poolSize` 条近邻全部满足城市与薪资底线，避免了“先全局取前 50 名再过滤导致结果被清空”的常见缺陷。此外，引擎没有把向量维度写死成固定常数，首次写入合法非零模长向量时通过原子整型 CAS 锁定维度，重启进程时从已有索引段元数据自动恢复维度；本地开发若未配置向量模型密钥，安全封装层会静默跳过向量分支，零报错退化为“布尔硬过滤 + 多字段加权 BM25”。

【截图：布尔硬过滤与加权BM25及HNSW向量双路召回分层图；风格：three-layer；截图目标：呈现折算月薪区间预过滤层、8字段加权BM25与带过滤下推HNSW并行召回层、Top50候选池汇总层的结构；关键词：IntPoint薪资交集、8字段梯度权重、HNSW硬过滤下推】

### 倒数秩融合与双模精排及零命中自适应探测

稀疏检索和稠密向量各自捞出最多 `50` 条候选记录后，紧接着要处理得分合并问题。`BM25` 算出的分数是没有固定上界的浮点数（常见在 `2.0` 到 `18.0` 之间波动），而余弦向量检索得分落在 `[0, 1]` 区间内。把两边原始分数相加会让 `BM25` 掩盖向量信号，每次动态做最大最小归一化又容易被单条极端高分文档带偏整体分布。

求职派采用平滑常数 `k = 60` 的倒数秩融合算法（RRF），抛开原始分值高低，只依据文档在两路通道中的 1-based 排名先后累加无量纲分值。

```java
// plugins/job-library/src/main/java/com/git/hui/jobclaw/plugins/jobs/ReciprocalRankFusion.java
public static final int DEFAULT_K = 60;
// 对 BM25 与向量检索两路 1-based 名次累加倒数秩得分
entry.bm25Rank = rank;
entry.rrfScore += 1.0d / (k + rank);
// 排序决胜：总分降序 -> 单路最高名次升序 -> 岗位主键降序
fused.sort(Comparator.comparingDouble((FusionEntry e) -> e.rrfScore).reversed()
        .thenComparingInt(FusionEntry::bestRank)
        .thenComparing(Comparator.comparingLong((FusionEntry e) -> e.ocId).reversed()));
```

常数 `60` 压平了单路第 1 名（`1/61 ≈ 0.01639`）与第 3 名（`1/63 ≈ 0.01587`）之间的陡峭差距；一旦某条岗位在词项匹配和语义向量两路同时排进前五，叠加后的总分（约 `0.031+`）就能稳压只在单路排榜首的偏科记录。遇到分数并列时，依次比较单路最优名次与岗位主键，保证每次检索排序结果可复现。

RRF 初排合并后，重排接口支持“本地四维业务精排”与“阿里云百炼远程重排”双模自动切换。未配置云端重排凭据时，本地多维重排器综合四项求职业务特征打分：

- **归一化 RRF 分（权重 `0.40`）**：保留双路召回的综合排序基础。
- **核心技能与标题重合度（权重 `0.38`）**：关键词命中岗位名、技术标签或公司名记满分 `1.0`，仅命中公告正文或备注记 `0.25`。
- **岗位信息完整度（权重 `0.12`）**：明确标出薪资加 `0.45`（底薪达标再加 `0.15`），带有效投递链接加 `0.25`，含技术标签或学历加 `0.15`。
- **发布新鲜度（权重 `0.10`）**：距今 `3` 天内记 `1.0`，`14` 天内记 `0.85`，`30` 天内记 `0.70`，超 `90` 天记 `0.20`；若投递进度字段含“截止”、“结束”或“关闭”字样，总分统一乘以 `0.35` 衰减系数沉底。

线上生产环境配置好阿里百炼凭据（支持读取后台动态供应商配置或配置文件属性）后，自动装配切入远程 `gte-rerank` 交叉编码器（接口地址 `https://dashscope.aliyuncs.com/api/v1/services/rerank/text-rerank/text-rerank`），将用户查询与候选岗位拼装摘要一并送入模型深度交叉打分，并同样叠加截止岗位 `0.35` 降权系数。客户端设有 `3` 秒连接超时与 `4` 秒单次请求超时，一旦远程接口超时或返回非 200 状态码，当次请求自动回退本地四维重排器兜底。

如果求职者条件卡得过严（例如搜“苏州外企月薪 35k 以上的应届大模型岗”）导致严格过滤返回 `0` 条结果，职位库检索工具不会只回一句干巴巴的“未找到匹配职位”，而是在毫秒级内自动执行三路放宽探针：

1. **探针一（放宽薪资与学历）**：保留城市与技术关键词，置空最低月薪与学历要求测算可召回岗位数。
2. **探针二（扩展同圈相邻城市）**：内置京津沪、沪杭苏宁、深广莞珠、成渝西、武长合等 `9` 组城市群映射表，自动探测相邻城市及不限城市的可召回数量。
3. **探针三（放宽企业性质）**：临时清空国企、外企等企业类型限制探测候选存量。

探测出的真实数字会封装进 `[REWRITE_SUGGESTION]` 提示块返回给岗位推荐 Agent，推荐 Agent 按系统提示词约定自动发起最多一次参数放宽重检，并在回复里向用户交代清楚哪些是原条件命中、哪些是邻城或放宽备选。凡是工具真实召回的岗位主键与网申链接，返回前都会注册进当轮线程与工具上下文的输出护栏白名单（`jobclaw.guardrail.allowedUrls`），下游输出护栏一旦发现模型回复里夹带了未登记的外部网址就当场拦截，掐断虚假投递链接幻觉。

【截图：RRF融合加双模精排与零命中三路放宽探测泳道图；风格：swimlane；截图目标：展示双路Top50经k等于60倒数秩融合后走百炼远程精排或本地降级，以及0命中触发三路探针引导二次重检的时序；关键词：RRF无量纲融合、百炼4秒超时降级、邻接城市放宽探针】

为了客观检验这套混合检索方案相比早期 `SQL OR-LIKE` 的排序收益，我们在 `app` 模块基于 `24` 条带多维属性的种子岗位与 `30` 道黄金测试查询（覆盖同义岗位词、跨正文技能检索、月薪底线过滤、学历匹配与复合长尾意图，采用离线确定性概念向量隔离外部网络波动）跑了一轮对比评测，实测指标如下表所示。

| 评测基准方案 | Recall@5 | Recall@10 | NDCG@10 | 实测现象说明 |
|---|---|---|---|---|
| 旧版多词 `SQL OR-LIKE` 基准 | `76.11%` | `79.17%` | `75.15%` | 仅扫岗位标题漏召回正文技能岗，无数值薪资过滤，按主键倒序错排 |
| 新版 `Lucene 9` 混合检索 + RRF + 精排 | `98.33%` | `100.00%` | `98.52%` | 词项与向量互补召回，整型月薪区间精准过滤，高相关活跃岗稳居前五 |
| 离线基准净增益 | `+22.22` 个百分点 | `+20.83` 个百分点 | `+23.37` 个百分点 | 30 道测试查询全部通过确定性相关性增益断言校验 |

【截图：30题混合检索离线黄金基准评测指标对比看板；风格：data-board；截图目标：呈现24条种子岗位与30道测试查询下SQL模糊检索与Lucene9混合检索在Recall与NDCG上的实测对比；关键词：30题黄金测试集、Recall@10达100%、NDCG@10达98.52%】

## 03、岗位匹配度诊断与 VIP 状态化模拟面试双 Agent设计

帮候选人把高匹配岗位捞出来只是求职的第一棒。拿着岗位去海投之前怎么改简历，改完简历怎么模拟大厂面试官连环深挖，这正是 `agents/job-match-agent`（岗位匹配度诊断 Agent）与 `agents/mock-interview-agent`（VIP 模拟面试官）两个核心业务 Agent的主场。

在多租户环境下，这两个Agent的工具调用都依赖统一的上下文安全传递机制，将当前登录用户的 `jobClawUserId`、会话标识以及护栏白名单贯穿于拦截器管道与工具执行线程之间。

![工具上下文跨拦截器与异步线程安全传递路径](https://cdn.paicoding.com/stutymore/10-tool-context-path-20260725103305-cc2b5719.png)

### 岗位匹配度诊断的确定性评分与未知指标占位符

先看 `/match` 岗位匹配度诊断模块。如果把岗位描述和简历纯靠提示词丢给大模型打分，连续跑五次能给你打出从 `68` 分到 `88` 分五个不一样的分数，遇到候选人项目经历单薄时，模型还常自作聪明替候选人编造“将接口延迟从 200ms 压降到 35ms、支撑 5 万 QPS”这类假履历，一旦写进简历去面试，两句话就会被面试官问穿。

求职派采用“确定性工具算准四维分值、提示词与校验严控未知指标占位符、无损写回投递看板”的设计思路。用户在会话界面发送 `/match 1024`（后面可附带最新简历片段）时，匹配命令处理器先将当前会话绑定到岗位匹配度诊断 Agent；若命令不带参数则返回操作引导，一旦带有岗位编号或简历文本，处理器主动返回 `false` 放行消息进入主路由管道，复用完整的流式工具渲染与拦截器能力。

诊断工具执行时先按正则 `^[a-zA-Z0-9_-]+$` 校验租户标识并做路径归一化，阻断 `../` 跨目录读取他人隐私文件的路径穿越风险，随后合并 `${agent.workspace}/users/{userId}/` 下的四份持久画像文件（`user.md`、`identity.md`、`info.md`、`soul.md`）与当前会话临时粘贴的简历摘要，再去正式职位表读取编号 `1024` 的真实结构化字段并登记护栏链接白名单。

双边数据备齐后，诊断工具在 Java 代码层按确定性规则完成四项核算：

- **硬门槛核验**：将学历要求与候选人学历映射为 `1`（专科）至 `4`（博士）四级整数阶梯，候选人阶梯低于岗位要求即记入阻断风险；同时用正则 `([2-9]|1\d)\s*年` 识别社招年限要求，若候选人画像标有“应届/在校”且缺乏对应工作年限，当场给出错配预警。
- **带词边界保护的技能重合计算**：合并岗位 `tech_tags` 与内置 `46` 项主流技术词库提取岗位目标技能集。针对双字母的 `Go` 语言，专门采用前后向否定环视正则 `(?<![a-z0-9])go(?![a-z0-9])` 配合 `golang` 全称匹配，防止把简历里的 `MongoDB`、`Google` 误判为掌握 `Go` 语言。
- **项目语境与量化证据缺口识别**：交叉检测画像是否包含“项目经历/实习经历/主导/优化”等实战语境词，以及是否包含 `%`、`ms`、`毫秒`、`qps`、`tps`、`倍`、`万` 等可核验量化指标。若只罗列技能名词却无项目数据支撑，精准输出证据缺口提示。
- **0 到 100 区间确定性评分**：若候选人画像为空，硬门槛通过得 `25` 分、未通过得 `15` 分；非空画像按下列公式计算并裁剪到 `[5, 98]` 区间（封顶 `98` 分留出架构容灾深挖空间）。

```java
// agents/job-match-agent/src/main/java/com/git/hui/jobclaw/agents/match/JobMatchTools.java
if (profile.isBlank()) {
    return hardThreshold.passed() ? 25 : 15;
}
double skillRatio = totalJobSkills == 0 ? 0.7 : (double) matchedCount / totalJobSkills;
double baseScore = 30.0 + skillRatio * 50.0;
if (PROJECT_SECTION_PATTERN.matcher(profile).find()) { baseScore += 10.0; }
if (QUANTIFIED_METRIC_PATTERN.matcher(profile).find()) { baseScore += 10.0; }
if (!hardThreshold.passed()) { baseScore -= 28.0; }
if (evidenceGaps.size() >= 3) { baseScore -= 6.0; }
return (int) Math.max(5, Math.min(98, Math.round(baseScore)));
```

拿到这份确定性诊断结果后，为了杜绝模型在给简历改写示范时替用户“注水造假”，我们在系统提示词、工具引导文案与输出侧共同立下了**未知指标占位符约束**。凡是候选人画像与当轮输入中未提供的压测延迟、生产吞吐量、提升百分比或集群规模，严禁写成候选人已有经历；所有改写示范统一使用 `[实测 P95]`、`[实测 QPS]`、`[实测召回率提升比例]` 等方括号占位符呈现，明确标注需候选人在本地压测核实后填入真实数值；若候选人明确表示尚无实习或线上生产经验，改写方案如实保留个人实战项目定位，绝不伪造企业级生产流量背景。

诊断结束后，用户只需下达一句“把这个岗位存进看板”，匹配工具就会调用投递服务执行**无损写回**。工具层传入新算出的裁剪匹配分与 `200` 字以内的核心差距摘要，同时显式将阶段参数 `stage` 与下次提醒时间 `nextActionTime` 置为 `null`。假如这是一条首次收藏的新岗位，服务端默认初始化为 `SAVED` 阶段；假如用户此前已经把该岗位推进到了 `APPLIED`（已网申）甚至 `INTERVIEW_1`（待一面）并设好了面试闹钟，重新跑 `/match` 刷新简历诊断分时，服务端会完整保留原有的投递阶段、个人备注与已预约的提醒任务，只更新匹配分数和短板摘要，不会把用户的跟进进度倒退回初始状态。

【截图：岗位匹配度诊断确定性评分与未知指标占位符检查卡；风格：checklist-card；截图目标：展示学历年限核验、Go词边界环视、5到98分计分公式、方括号实测占位符示范以及看板无损写回规则；关键词：确定性计分公式、实测QPS占位符、看板无损更新】

### VIP 四阶段状态化模拟面试与已提问薄弱点隔离

再来看付费转化核心模块 `/interview` 状态化模拟面试官。在商业化多租户平台里，高算力消耗的多轮深挖Agent得先守住会员权限边界。

![用户认证与多级角色权限校验架构](https://cdn.paicoding.com/paicoding/587b2a3a5381864a9edeb3.png)

求职派在权限枚举中限定仅 `VIP` 与 `ADMIN` 角色可通过会员级校验，并在两个入口同步设卡：

- **快捷命令入口拦截**：用户输入 `/interview 1024` 时，面试命令处理器先查询当前用户角色，普通账号当场返回会员升级引导且不绑定会话。
- **自然语言路由入口拦截**：模拟面试 Agent 声明自身权限等级为 `VIP`，Agent注册表在按意图筛选候选 Agent 时自动剔除无权限实例，消息路由模块在最终分发前还会二次核验角色权限，防止普通用户换一句“帮我针对 1024 号岗位做模拟面试”绕过命令门禁。

跨过权限门禁后，为了解决长对话多轮问答中大模型“聊着聊着忘阶段、被候选人反问带跑偏”的通病，我们引入外部持久化的计划笔记组件，按租户隔离保存在 `${agent.workspace}/users/{userId}/plan-notebook.json`（采用租户级分段锁配合 `.tmp` 临时文件 `ATOMIC_MOVE` 原子替换防并发写坏）。

首次启动 `/interview 1024` 时，面试状态服务加载目标岗位的真实技术要求与候选人画像中的代表项目，初始化四个顺序子任务并将阶段 `0` 置为进行中（`IN_PROGRESS`）：

1. **阶段 0（八股问答）**：围绕目标岗位核心技术栈考察数据结构、并发机制与中间件运行原理。
2. **阶段 1（项目深挖）**：结合候选人简历项目追问模块边界、选型取舍、异常恢复与实测指标。
3. **阶段 2（场景设计）**：针对岗位业务场景考察容量估算、高并发读写、一致性与降级方案。
4. **阶段 3（综合复盘）**：输出四维加权评分卡并整理本场暴露的知识薄弱点。

计划笔记在底层强制执行一条**单活子任务不变量**，同一时刻最多只允许一个阶段处于 `IN_PROGRESS` 状态，违规更新会立即抛出非法状态异常；每轮 ReAct 推理发起前，计划提示中间件会自动清理上一轮旧标签，将最新四阶段状态拼成 `<plan-notebook-hint>` 系统消息挂载进上下文，让模型每轮发问都紧扣唯一活跃阶段。

单阶段内部到底什么时候深挖追问、什么时候放行过关，由面试状态服务里的回答深度评估与追问节拍器控制（单阶段追问上限常量 `MAX_FOLLOW_UPS_PER_STAGE = 2`）。

```java
// agents/mock-interview-agent/src/main/java/com/git/hui/jobclaw/agents/interview/MockInterviewStateService.java
static boolean isAnswerSufficientlyDeep(String candidateAnswer, Integer callerDepthScore) {
    if (callerDepthScore != null) {
        return callerDepthScore >= 65;
    }
    if (candidateAnswer == null || candidateAnswer.isBlank()) { return false; }
    String trimmed = candidateAnswer.trim();
    if (SHALLOW_EVASIVE_PATTERN.matcher(trimmed).matches()) { return false; }
    return trimmed.length() >= 28
            && (trimmed.length() >= 65 || DEPTH_CUE_PATTERN.matcher(trimmed).find());
}
```

当模型评估分低于 `65` 分（或规则检测到“不知道/忘了/只会用”等敷衍词、未触及锁/索引/幂等/耗时等机理信号词），且当前阶段追问次数未满 `2` 次时，状态机递增追问计数并维持当前阶段 `IN_PROGRESS`，要求模型围绕边界条件或底层原理继续追问；一旦回答达标或已满 `2` 次追问探明底线，状态机严格按“先将当前阶段置为 `DONE`、再将下一阶段置为 `IN_PROGRESS`”的先后顺序平滑切换，绝不卡死在同一道题上。

进入阶段 `3` 收尾面评时，系统按八股问答 `30%`、项目深挖 `30%`、场景设计 `25%`、逻辑表达 `15%` 的权重算出综合得分，并执行严格的**已提问薄弱点隔离写入策略**。会话面试上下文全程记录每个阶段实际抛出的问题与追问轨迹，面评清算时把考察结果划分为三类不同处置方式：

- **未提问或提前结束跳过的维度**：候选人中途提前收尾导致场景设计等后续阶段未实际作答时，单独归入面评卡的“未考察项”展示，严禁凭低分兜底猜测候选人不会或写入长期薄弱点。
- **首轮表述浅显但追问后答对的点**：在当场面评小结中如实标注“首轮回答不完整、经追问引导已补齐正确机制”，不作为长期知识盲区污染记忆库。
- **实际提问且追问后仍暴露的真实盲区**：仅提取经真实问答核实的短板，封装为 `category = "weakness"`、来源标识为 `mock-interview-oc-{ocId}` 的情景事实条目，忽略大小写去重并保留最近 `60` 条上限，复用租户分段锁与 `.tmp` 临时文件 `ATOMIC_MOVE` 原子持久化至 `${agent.workspace}/users/{userId}/episodic-memory.yaml`。

有了这层已提问核实隔离，候选人三天后再开新会话练习或咨询复习计划时，上下文预算模块从 `episodic-memory.yaml` 召回的每一条 `weakness` 都是他上一场答不上来的真痛点，不会混入半句没问过的冤假错案。

【截图：VIP模拟面试四阶段单活状态机与已提问薄弱点隔离落盘架构图；风格：whiteboard；截图目标：展示双通道VIP鉴权、plan-notebook单活推进、最多2次追问控制器及区分未考察项与真实薄弱点原子写入情景记忆的完整机制；关键词：单活子任务约束、最多两次追问、已提问薄弱点隔离】

## 04、多租户个人投递九阶段管理与增量新岗主动推送

做完了单点诊断与模拟面试，求职者在整个秋招或春招季手里往往同时跟进着二三十家企业，既怕错过某场笔试或一面时间，又怕每天漏掉新放出来的急招岗位。求职派通过独立的多租户个人投递看板与基于单调游标的增量订阅雷达，把求职辅助从“被动等用户来查”推进到了“跨通道主动提醒与推送”。

### 多租户九阶段投递看板与租户级定时调度隔离

在多租户数据库建模中，最忌讳把“全局共享资产”与“租户私有状态”混在同一张表里。求职派全局职位表 `oc_info` 里的 `delivery_progress` 字段仅用于表达企业招聘批次的公共状态（如“网申中”或“已截止”）；而每位用户收藏了哪条岗位、拿了多少诊断分、推进到了几面，存储在 Liquibase 变更集 `261113_00000002` 新建的多租户投递表 `user_job_application` 中。

```java
// app/src/main/java/com/git/hui/jobclaw/oc/dao/entity/UserJobApplicationEntity.java
@Table(name = "user_job_application",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_user_job_app_user_oc", columnNames = {"user_id", "oc_id"})
        },
        indexes = {
                @Index(name = "idx_user_job_app_user_stage", columnList = "user_id, stage, update_time"),
                @Index(name = "idx_user_job_app_next_time", columnList = "next_action_time")
        })
```

表结构上的三处约束各司其职。联合唯一键 `uk_user_job_app_user_oc(user_id, oc_id)` 在存储引擎层锁死同一用户对同一职位的幂等写入，杜绝并发点击产生重复卡片；复合索引 `(user_id, stage, update_time)` 支撑按九个标准求职漏斗阶段（`SAVED`、`TO_APPLY`、`APPLIED`、`WRITTEN_TEST`、`INTERVIEW_1`、`INTERVIEW_2`、`INTERVIEW_HR`、`OFFER`、`REJECTED`）秒级检索；所有改查接口强制从登录态提取 `user_id` 并按 `(id, user_id, state = 1)` 联合定位，从根源上堵死篡改记录主键越权读写他人进度的漏洞。

当用户设置或修改某条投递记录的下次关键行动时间 `next_action_time`（例如约好周四晚七点一面）时，投递服务自动生成格式为 `job_remind_{userId}_{ocId}_{uuid8}` 的任务名，交由持久化调度引擎 `JobRunr` 注册精准到分钟的单次提醒作业，并将任务凭据回填到 `remind_task_id` 列；若用户后续改期或软删除该条投递记录，服务端会先依据旧 `remind_task_id` 注销未触发的旧排期作业再注册新提醒，避免改期后收到过期的误报通知。

针对用户创建的周期性订阅任务（例如“每天早九点推送最新后端校招岗”），任务调度器专门引入了租户命名空间前缀隔离机制。

```java
// core/src/main/java/com/git/hui/jobclaw/core/tasks/TaskManager.java
public static String buildRecurringJobId(String jobClawUserId, String taskName) {
    String safeUser = (jobClawUserId == null || jobClawUserId.isBlank())
            ? "default" : jobClawUserId.trim();
    return safeUser + ":" + taskName;
}
```

`JobRunr` 的周期任务注册表对同一 `recurringJobId` 默认执行覆盖更新。如果不拼上 `jobClawUserId:` 前缀，张三上午刚设好名为 `"每日校招订阅"` 的定时任务，李四下午设一个同名任务就会把张三的订阅静默顶掉。加上 `userId:taskName` 命名空间隔离，并在删除周期任务时一并清理队列中处于 `SCHEDULED` 待执行状态的派生子任务，多租户并发调度才算稳当。

【截图：公共职位表与多租户九阶段投递看板表及JobRunr租户隔离架构图；风格：three-layer；截图目标：展示oc_info与user_job_application的1对N解耦、联合唯一约束及userId冒号taskName调度命名空间隔离；关键词：多租户表解耦、九阶段漏斗、JobRunr命名空间隔离】

### 单调游标增量扫描与跨 IM 通道容错推送

有了租户隔离的调度能力，增量岗位订阅雷达还要解决两个核心工程问题，怎么做到“不重推老岗位、不漏推同毫秒新岗”，以及后台脱离用户实时监督时怎么防止模型瞎编假岗位。

求职派在用户求职偏好表 `user_interest` 中设计了 `push_enabled`（推送开关，默认 `1`）与 `last_pushed_oc_id`（最近一次成功送达的职位自增主键游标，默认 `0`）两个控制列。之所以选用单调递增的自增主键 `last_pushed_oc_id` 做增量游标，而不用入库时间戳 `create_time`，是因为职位采集清洗工作流在批量审批上架时，同一毫秒内常有多条职位记录同时落库；按 `create_time > lastTime` 分页截断容易漏掉同毫秒的后半批岗位，而按 `id > cursor` 配合主键升序扫描则严格单调唯一，零漏读也零重推。

```java
// app/src/main/java/com/git/hui/jobclaw/oc/dao/repository/OcRepository.java
Specification<OcInfoEntity> spec = (root, query, criteriaBuilder) -> {
    List<Predicate> predicates = buildInterestPredicates(filter, root, criteriaBuilder);
    predicates.add(criteriaBuilder.greaterThan(root.get("id"), cursor));
    predicates.add(criteriaBuilder.equal(root.get("state"), BaseStateEnum.NORMAL_STATE.getValue()));
    return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
};
return findAll(spec, PageRequest.of(0, safeLimit, Sort.by(Sort.Order.asc("id")))).getContent();
```

每当周期订阅作业触发或新岗位上架事件广播时，订阅执行器先读取该用户的订阅偏好条件（目标城市、岗位方向、届别）与当前 `last_pushed_oc_id` 游标，拉取 `id > cursor` 的真实新增岗位。在调用大模型生成推送简报前，执行器先把查出来的真实岗位拼装成 `## 【职位库真实检索结果】` 注入提示词，并将每条岗位的编号与网申链接写入当轮输出护栏白名单；倘若本轮增量查询返回 `0` 条记录，则注入明确的零新增禁编造约束，如实告知今日暂无新增匹配岗位，杜绝后台异步任务在无数据时凭空捏造公司与死链。

简报生成完毕后，最后一公里由跨 IM 通道高可用分发器接管。求职派同时接入了微信、飞书、钉钉与网页 WebSocket 四类渠道，用户白天可能开着网页工作台，晚上关掉电脑只留手机微信在线。通知分发器用保持插入顺序的 `LinkedHashSet` 合并“用户偏好配置通道”与“渠道注册表当前心跳在线通道”，按序逐个尝试投递。

```java
// core/src/main/java/com/git/hui/jobclaw/core/tasks/TaskHandler.java
for (String channel : candidateChannels) {
    try {
        boolean delivered = channelEventPublisher.publishProactiveMessage(
                "TRSP_" + task.getId(), userId, channel, result.feedback());
        if (delivered) {
            return;
        }
    } catch (Exception e) {
        LOGGER.warn("Channel '{}' failed to notify user '{}', trying backup channel", channel, userId);
    }
}
```

排在前面的首选通道若因连接断开返回 `false` 或抛出网关超时异常，`try-catch` 会将故障隔离在单通道内部，自动顺延切换至下一个备用在线通道重发；一旦任一通道确认送达（`delivered == true`），立即停止后续通道遍历避免多端重复打扰，并原子推进该用户的 `last_pushed_oc_id` 至本批最大岗位主键（若全通道离线未送达则保留原游标等下次补推）。

【截图：单调主键游标增量扫描与跨IM通道故障降级重发泳道图；风格：swimlane；截图目标：展示读取last_pushed_oc_id按订阅条件扫描新增岗位、前置注入防编造、多通道逐级降级送达后原子推进游标的完整流程；关键词：last_pushed_oc_id单调游标、真实职位前置注入、跨IM降级重发】

把检索、诊断、面试和主动推送这四块源码顺下来，你会发现做垂类 Agent 工程拼的都是扎实的后端基本功，分词偏移量、整型区间交集、单活文件锁、联合唯一索引和单调游标，每一处细节都在替大模型兜住确定性底线。大家拉下代码在本地跑通这几个模块时，不妨试着改一改重排权重或者多跑两轮 `/match` 和 `/interview`，亲手摸过的代码到了面试桌上才最有底气 😄。

## JobClaw 如何写到简历上？

**项目名称**：JobClaw（求职派）多租户 AI Agent 求职实战平台

**项目简介**：基于 Spring Boot 4 与 Spring AI 构建的多渠道求职 Agent平台，涵盖嵌入式混合检索推荐、人岗多维差距诊断、VIP 状态化模拟面试及多租户投递与增量订阅推送。

**技术栈**：Java 21、Spring Boot 4、Spring AI 2.0、Apache Lucene 9.12.3、JobRunr、MySQL 8、Liquibase

**核心职责**：

- 基于嵌入式 `Apache Lucene 9.12.3` 构建岗位混合检索引擎，自研保留 `C++`/`C#` 符号与驼峰展开的二元分词器并修正首词元位置增量边界，实现 `IntPoint` 折算月薪区间过滤与 8 字段加权 `BM25` + `HNSW` 余弦向量双路召回。
- 引入 `k=60` 倒数秩融合（RRF）与本地四维评分/阿里百炼 `gte-rerank` 双模精排（超时自动降级），配合零命中邻城三路放宽探针；在 30 题黄金基准测试集上，`Recall@10` 达 `100.00%`，`NDCG@10` 从 `75.15%` 提升至 `98.52%`。
- 研发岗位匹配度诊断Agent（`/match`），结合双源画像防路径穿越加载、带词边界环视的技能重合计算与量化证据正则核验输出确定性评分，通过方括号未知指标占位符防简历造假，支持无损更新个人投递看板。
- 实现双通道权限拦截的 VIP 状态化模拟面试官（`/interview`），基于原子落盘的计划笔记强制四阶段单活推进与单阶段最多 2 次追问探底，区分未考察项与已提问真实短板原子写入 `episodic-memory.yaml` 支撑跨会话复盘。
- 设计带 `(user_id, oc_id)` 联合唯一约束的九阶段多租户投递看板与 `userId:taskName` 隔离的 `JobRunr` 定时提醒，基于 `last_pushed_oc_id` 单调主键游标实现增量新岗扫描、前置防幻觉注入与跨 IM 通道有序降级重发。
