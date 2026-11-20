---
title: Agent Harness、Prefix Cache 与流式 ReAct 模块设计方案
shortTitle: Agent Harness设计方案
description: 深度拆解求职派（JobClaw）Agent Harness设计方案，涵盖多供应商百炼纯 SDK 适配、三级模型调用与分级熔断网关、面向服务端 Prefix Cache 的六槽位预算裁剪、三层画像分段锁原子持久化、Lucene 动态工具沙箱与响应式流式 Agent Loop。
keywords:
  - AgentHarness
  - Prefix Cache
  - 流式 Agent Loop
  - Spring AI 2.0
  - 动态工具裁剪
tag:
  - 实战项目
  - Agent
category:
  - 知识星球
author: 沉默王二
date: 2026-11-18
---

大家好，我是二哥呀。

前面几篇我们把求职派的多渠道接入网关、异步事件总线和意图路由摸了一遍，来自微信、钉钉、飞书和 Web 工作台的消息已经能稳稳分发到具体的业务 Agent 手里。消息进门只是万里长征头一步，一旦把 Agent 放到公网给成百上千名求职者并发使用，账单数字和线程监控面板马上就会教你做人。

我自己刚把求职派挂到测试服跑多轮模拟面试那阵子，对着后台监控日志倒吸了一口凉气。一位求职者改一份简历加一轮四阶段模拟面试，来回拉扯二十多轮，如果每轮都把完整历史对话、二十多个工具的 JSON Schema 还有随时变动的检索片段一股脑塞进请求，单次会话轻轻松松烧掉二三十万输入 Token；碰上晚高峰第三方模型接口偶发超时，或者 Playwright 抓取网页卡在同步 IO 上，整个响应式流还会跟着挂起。

公网生产级 Agent 运行时拼的是精细算账和故障兜底。这一篇我们就对标企业级技术方案的拆解深度，深入 `core`、`providers` 与画像采集模块源码，把求职派的 Agent Harness从模型接入、分级熔断、Prefix Cache 六槽位上下文裁剪、三层画像持久化，一路讲到前置动态工具沙箱与自研响应式流式 Agent Loop。

## 01、Harness的功能需求与公网长对话成本痛点

动手看源码之前，我们先站在系统架构师的视角，算清楚公网多租户场景下 Agent 运行时面临的四笔硬账，这也是整个内核模块设计的出发点。

### 公网多轮对话的四大工程痛点

在本地写 Demo 时，调通一次 `ChatClient` 流式输出只需要十几行代码，可一旦进入多轮长会话与多工具协作场景，四个棘手问题会同时冒出来：

- **前缀缓存频繁失效推高费用**：大模型的 HTTP 接口本身不保存状态，每轮对话都得重发上下文。主流云厂商（如 DeepSeek、OpenAI、百炼、Anthropic）普遍支持服务端前缀缓存（Prefix Cache），只要本次请求开头的字节序列和上一轮一致，就能复用已计算的 KV Cache，输入单价通常会打一到两折。如果把每轮都在变的情景记忆或摘要塞到系统提示词前部，从变动字节往后的所有固定规则和角色设定全部无法命中缓存，每轮都要重新执行 Prefill 计算。
- **全量工具 Schema 挤占窗口预算**：求职派挂载了职位混合检索、浏览器自动化、清单管理、计划笔记本、网页正文提取等二十多个工具插件。如果每次请求都把全量工具的 JSON Schema 原样发给模型，光工具定义就要白白吃掉三四千 Token，而且同类工具一多，模型选错工具或填错参数的概率也会显著上升。
- **阻塞式工具拖垮响应式线程**：流式对话底层运行在 Reactor 与 Netty 事件循环线程之上，而执行数据库查询、文件读写或无头浏览器渲染属于典型的同步阻塞操作。如果在流式回调里原地调用工具，几个慢请求就能把 Netty 工作线程占满，导致其他在线用户的打字机推送卡死。
- **单一供应商限流与协议泄漏**：公网环境经常遇到某家模型接口触发每分钟速率限制（429）或网关抖动（502），缺少分级自动切换会让付费 VIP 用户跟着报错；同时部分推理模型在未挂载工具但提示词提及“读取工作区文件”时，会输出私有的工具调用文本标记，污染入库数据。

【截图：公网长对话四大痛点与Harness应对矩阵；风格：data-board；截图目标：直观对比未优化裸调大模型与接入求职派Harness前后的单轮 Token 消耗、缓存命中率及线程阻塞差异；关键词：Prefix Cache、Schema 裁剪、弹性线程池卸载】

### 核心功能需求与技术选型

围绕这四笔账，求职派将 Agent Harness下沉到 `core` 与 `providers` 模块，向上为身份采集、岗位匹配度诊断、模拟面试、职位清洗等所有业务 Agent 提供统一的模型调用、记忆托管与多步推理能力。核心子模块的技术选型整理如下表。

| 内核子模块 | 技术选型与核心组件 | 解决的核心问题 |
| --- | --- | --- |
| 多供应商模型接入 | Spring AI `2.0.0-M4` + 百炼原生 SDK `1.1.2.2` | 物理隔离 OpenAI 兼容、百炼、Anthropic 三类协议，规避 Spring Boot 4 自动装配冲突 |
| 分级路由与容灾网关 | 自研健康度包装模型 + 连续失败计数熔断器 | 区分普通用户与 VIP 自动分配模型，连续失败 `3` 次熔断 `60` 秒并无缝切换备用节点 |
| 上下文预算与缓存复用 | 六槽位固定前缀组装器 + 滑动窗口归档摘要 | 锁定前 3 层静态前缀命中服务端 Prefix Cache，后 3 层按比例动态裁剪防超窗 |
| 长期记忆与画像存储 | 字符二元组相似度召回 + Guava `128` 分段锁 + `ATOMIC_MOVE` | 零向量库依赖实现查询感知情景记忆，保证高并发下 YAML 与 Markdown 落盘不损坏 |
| 动态工具发现与沙箱 | 内存 Lucene 检索器 + 词法重合兜底 + 真实路径核验 | 超 `8` 个候选工具自动筛出 Top `6` Schema，拦截越权命令与操作系统软链接逃逸 |
| 响应式流式推理循环 | Reactor `Flux.publish` 单流多播 + `boundedElastic` 调度 | 边推送增量文本边聚合工具调用，卸载阻塞工具执行，通过六阶钩子精准结算配额 |

### 七阶拦截器管道的同心圆执行顺序

为了让安全校验、记忆加载、预算裁剪、工具筛选和 Agent Loop互不耦合，求职派基于 Spring AI 2.0 的 `CallAdvisor` 与 `StreamAdvisor` 双接口，拼装了一条按 `Order` 数值严格排序的七阶同心圆拦截管道。`Order` 数值越小，位置越靠外圈，请求进入时越先执行，响应返回时越晚收尾。

![](https://cdn.paicoding.com/stutymore/10-advisor-chain-flow-20260725102641-2d1a5478.png)

整条管道从外到内的真实优先级排布如下：

1. **输入安全围栏（`Order = -2147483548`）**：守在最外层，第一时间拦截提示词注入攻击与违规敏感输入，命中即短路返回，不消耗下游半个 Token。
2. **会话记忆挂载拦截器（`Order = -2147482648`）**：从本地文件系统加载当前会话的滚动摘要、查询相关情景记忆与滑动窗口历史消息，并在本轮结束后把新增问答写回磁盘。
3. **请求调试日志拦截器（`Order = 0`）**：按配置的日志级别输出请求与响应摘要，方便本地联调定位问题。
4. **六槽位上下文预算拦截器（`Order = 10`）**：将安全规则、角色指令、用户画像固定在前三层，对会话摘要、情景记忆和历史对话执行精细的词元预算裁剪。
5. **动态工具裁剪拦截器（`Order = 50`）**：先执行多租户工具黑名单过滤，再根据用户本轮提示词从候选池中检索出最相关的 Top `6` 工具 Schema。
6. **输出安全围栏（`Order = 80`）**：校验模型生成内容中的外部链接白名单，并对手机号、身份证、密钥等敏感隐私信息执行流式掩码脱敏。
7. **自研流式 ReAct 拦截器（`Order = 100`）**：贴近底层模型客户端，接管最多 `10` 轮的“推理、调用工具、观察结果、再推理”多步循环，并驱动配额、追踪与监控三类生命周期中间件。

说句人话，这套七阶管道就像机场安检加登机廊桥，违禁品在航站楼大门口（输入护栏）就拦下了，超重的行李在值机柜台（上下文预算与工具裁剪）提前减负，最后坐上摆渡车进机舱（Agent Loop调用模型）的全是干净且合规的精简载荷。

## 02、多供应商接入、三级模型调用层与分级熔断网关

理清了整体拦截顺序，我们先看最底层的模型供应与调用封装。求职派没有把业务代码绑死在某一家大模型厂商上，在 `providers` 目录下拆分出 `openai`、`gemini`、`anthropic` 三个物理隔离的 Maven 子模块，并在 `core` 模块通过供应商注册中心统一纳管。

![](https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713100148.png)

### 三类兼容协议隔离与多模态分发路径

在接入 OpenAI 兼容、Gemini、Anthropic 三类协议时，求职派主工程基座采用的是 **Spring Boot 4.0.5** 与 **Spring AI 2.0.0-M4**。以 `providers/gemini` 模块为例，为了避免引入重型 Starter 导致未配置默认 Key 时触发自动装配冲突，模块只引入纯净的底层模型包 `org.springframework.ai:spring-ai-google-genai`，由自定义自动配置类 `GeminiProviderConfiguration` 手工装配 `GeminiModelProvider`（`apiStyle = "gemini"`），自己掌控 `Client`、`HttpOptions`（支持自定义 Base URL 代理网关）、`ToolCallingManager` 与可观测性注册表的注入。

与此同时，求职派将模型能力细分为 `TEXT`、`VISION`、`IMAGE`、`VIDEO`、`EMBEDDING`、`ASR`、`TTS` 七种枚举。很多后端同学刚开始接多模态时容易把“文生图”和“看图说话”混为一谈，在后台填错接口路径导致报 404。

![](https://cdn.paicoding.com/stutymore/11-SpringAI-image-vs-vision-20260726085558-b8c9e71d.png)

翻开 `GeminiModelProvider` 的源码可以看到，不同模态按照各自底层的接口契约严格分发。

```java
// providers/gemini/src/main/java/com/git/hui/jobclaw/provider/gemini/GeminiModelProvider.java
@Override
public Model<?, ?> model(ModelConfig.ModelInfo info) {
    return switch (info.getType()) {
        case TEXT, VISION -> buildChatModel(info);
        default -> throw new IllegalArgumentException("Unsupported model type: " + info.getType());
    };
}

private ChatModel buildChatModel(ModelConfig.ModelInfo info) {
    Client.Builder clientBuilder = Client.builder().vertexAI(false);
    if (StringUtils.hasText(info.getApiKey())) {
        clientBuilder.apiKey(info.getApiKey().trim());
    }
    if (StringUtils.hasText(info.getBaseUrl())) {
        clientBuilder.httpOptions(HttpOptions.builder().baseUrl(info.getBaseUrl().trim()).build());
    }
    return GoogleGenAiChatModel.builder()
            .genAiClient(clientBuilder.build())
            .defaultOptions(GoogleGenAiChatOptions.builder().model(info.getModelName()).build())
            .toolCallingManager(toolCallingManager.getIfAvailable(() -> ToolCallingManager.builder().build()))
            .observationRegistry(observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP))
            .build();
}
```

供应商注册中心在解析请求路径时也会按模态自动补全默认子路径，文本与多模态视觉理解共用对话补全路径（如 `/v1/chat/completions`），向量化请求发往 `/v1/embeddings`，图像生成发往 `/v1/images/generations`，语音合成与识别分别走 `/v1/audio/speech` 和 `/v1/audio/transcriptions`。

针对求职者在会话界面上传简历草稿、日志片段或招聘海报的高频场景，调用层还做了一步替用户省钱的分流处理。

![](https://cdn.paicoding.com/stutymore/12-SpringAI-auto-model-detection-20260727140358-a7b7d439.png)

当附件后缀属于 `.txt`、`.md`、`.csv`、`.json`、`.log` 且文件体积不超过 `1 M`（`1024 * 1024` 字节）时，后端以 UTF-8 读取文本内容，包裹上 `<attachment>` 标签拼进用户消息正文，媒体列表保持为空，继续路由给单价便宜的 `TEXT` 模型处理；只有检测到真实图片或二进制海报封装了 `Media` 对象时，才自动切换为 `VISION` 视觉模型。

### 三级模型调用封装与无工具提取防 DSML 协议污染

底层的 `ChatModel` 实例准备就绪后，业务代码并不会四处散落原生的 `ChatClient` 构建逻辑。求职派设计了职责递进的三级模型调用封装，让不同复杂度的任务各就各位：

- **第一级单轮无状态调用器**：专为意图分类、滚动会话摘要、情景记忆提炼、简历画像增量抽取等后台内部任务设计。它不挂载历史会话记忆，也不开放任何外部工具，只保留输入输出安全围栏与用于计费监控的 ReAct 拦截壳，确保内部异步任务消耗的每一分钱同样纳入配额统计与调用追踪。
- **第二级专职业务 Agent 调用器**：面向岗位推荐、模拟面试官、身份采集等垂直领域 Agent。它按“用户 ID + 模态类型”缓存客户端实例，挂载完整的七阶拦截管道，并注入对应业务 Agent 专属的工具集与灵魂设定。
- **第三级个人顾问调用器**：面向通用自由问答场景，客户端缓存粒度细化到“用户 ID + 接入渠道 + 模态”，注入完整的四级用户画像，同时强制剥离 Shell 执行、宿主机文件读写与动态新增 MCP 等高危工具，保障多租户共享宿主机的安全。

在第一级单轮无状态调用器的设计上，我们曾经历过一次印象深刻的线上排障。早期版本在构建所有调用器的系统提示词时，默认拼上了一段全局工作区引导文本，里面写着“请通过任务工具检索工作区目录下的上下文文件”。结果在执行老用户简历画像异步提取时，由于单轮调用器根本没有挂载任何工具，DeepSeek 模型为了强行遵从系统提示词，在正文里吐出了私有的工具调用协议文本 `<｜DSML｜calls><｜DSML｜invoke name="TaskTool">`，把用户原本完善的 `user.md` 履历覆盖成了一串乱码，导致同一岗位的匹配得分从正常的 `90` 分骤降到 `40` 分。

定位到根因后，我们在单轮无状态调用器中剥离了工作区文件引导提示词，并显式关闭框架内置工具自动执行开关（`internalToolExecutionEnabled(false)`），同时在画像写入前加上了严格的协议污染校验。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/llm/SimpleLlmCaller.java
protected ChatClient getClient(UserConversationInfo user, Prompt prompt) {
    ModelConfig.ModelType model = ModelConfig.ModelType.TEXT;
    if (prompt != null && prompt.getUserMessages().stream().anyMatch(m -> !CollectionUtils.isEmpty(m.getMedia()))) {
        model = ModelConfig.ModelType.VISION;
    }
    String userId = user != null ? user.jobClawUserId() : ModelProviders.DEFAULT_PREFERENCE;
    var chatModel = (ChatModel) modelProviders.getModel(userId, model);

    // AIDEV-NOTE: AI-GENERATED 单轮提取未挂载工具，不能注入要求读文件的工作区指令。
    ReActAdvisor.Builder reactBuilder = ReActAdvisor.builder().chatModel(chatModel);
    if (customMiddlewares != null && !customMiddlewares.isEmpty()) {
        reactBuilder.middlewares(customMiddlewares);
    }
    reactBuilder.autoInjectMiddleware();

    List<Advisor> advisors = new ArrayList<>(4);
    if (resolveInputGuardrailAdvisor() != null) advisors.add(resolveInputGuardrailAdvisor());
    if (resolveOutputGuardrailAdvisor() != null) advisors.add(resolveOutputGuardrailAdvisor());
    advisors.add(reactBuilder.build());

    return ChatClient.builder(chatModel)
            .defaultOptions(ToolCallingChatOptions.builder()
                    .internalToolExecutionEnabled(false)
                    .toolContext(buildUserToolContext(user))
                    .build())
            .defaultAdvisors(advisors)
            .build();
}
```

修复上线后，我们用 `deepseek-flash` 跑完“画像采集、岗位匹配度诊断、看板写回、四阶段模拟面试、情景记忆落盘”完整验收用例，监控表内记录的 `31` 次模型请求全部成功，累计处理 `271,630` 输入 Token 与 `29,191` 输出 Token，再未出现一次协议标记泄漏。

### 免费与 VIP 分级模型分配及连续失败熔断切换

面向公网商业化运营时，普通注册用户与付费 VIP 会员的推理质量及成本预算需要拉开梯度，而且绝不能因为某一家上游 API 偶发抽风就把报错甩给用户。求职派在供应商注册中心内嵌了分级模型熔断网关，专门负责默认模型分配与故障自动切换。

![](https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713103832.png)

当工作台用户没有手动指定偏好模型时，分级网关会查询当前用户的会员等级并按规则挑选主选模型：

- **VIP 会员与管理员**：优先路由到后台配置的旗舰模型（如深度推理满血版模型），若未单独指定，则从全局已启用目录中挑选计费类型为付费且输入单价最高的高阶模型，保障复杂简历诊断与高压追问的推理深度。
- **普通免费用户**：优先路由到配置的免费或轻量快速模型（如 `DeepSeek-V4.1-Flash`），若无免费通道，则按百万 Token 输入单价升序选择成本最低的经济型模型，守住平台毛利底线。

选定主模型后，网关并不会把裸模型实例返回给上层，而是套上一层带健康度追踪的容灾代理模型，内部维护“主选模型、配置备用模型列表、全局同模态兼容模型”三级去重候选队列。每个模型节点各自持有一个线程安全的健康统计槽位，记录连续失败次数与熔断截止时间戳。

【截图：免费与 VIP 分级模型路由及连续失败熔断状态流转图；风格：swimlane；截图目标：展示请求按会员等级分流至主模型、遇网络超时累计 3 次打开 60 秒熔断窗口、自动降级备用模型并同步刷新计费缓存的完整过程；关键词：VIP 分流、连续 3 次熔断、首包前流式切换】

这套熔断切换机制在工程实现上有三个关键细节值得细品：

- **业务异常豁免熔断计数**：如果下游抛出的是配额不足或安全围栏拦截等业务异常，说明上游大模型网关本身是健康的。容灾代理会沿着异常调用栈向上追溯最多 `8` 层 `getCause()`，一旦识别为业务异常，立即原样向上抛出，不累加节点失败次数，避免几名欠费用户把全局共享的模型通道误触发熔断。
- **半开自动探测与冷却恢复**：当某个节点因网络超时或 5xx 错误连续失败达到 `3` 次（`failureThreshold = 3`），该节点立即进入 `60` 秒（`openDuration = 60s`）熔断期，后续新请求自动将它排到候选队尾，优先走健康备用节点。冷却满 `60` 秒后，节点自动恢复候选资格接受真实流量探测，一旦调用成功便将连续失败计数清零。
- **流式首包前故障切换与计费同步**：在响应式流式输出场景下，通过 `Flux.defer` 配合 `onErrorResume` 捕获上游异常。如果在首个有效文本块发出前就遭遇连接拒绝或限流报错，代理自动递归切换到候选列表里的下一个健康模型，并同步刷新当前用户的活跃模型缓存，确保下游配额守卫中间件按照备用模型的真实单价扣费；若主模型已经向前端吐出一半文字后才发生断流，则立即终止当前流并触发配额释放，避免备用模型重头生成造成前端气泡出现半截旧文拼整段新文的错乱体验。

```java
// core/src/main/java/com/git/hui/jobclaw/core/providers/TieredModelRouter.java
private Flux<ChatResponse> streamFromIndex(Prompt prompt, List<String> ordered, int index) {
    String selection = ordered.get(index);
    AtomicBoolean tokenEmitted = new AtomicBoolean(false);
    return Flux.defer(() -> {
        ChatModel target = resolveTarget(selection);
        return target.stream(prompt)
                .doOnNext(resp -> tokenEmitted.set(true))
                .doOnComplete(() -> recordSuccess(selection));
    }).onErrorResume(err -> {
        if (tokenEmitted.get() || isBusinessException(err) || index + 1 >= ordered.size()) {
            recordFailure(selection, err);
            return Flux.error(err);
        }
        recordFailure(selection, err);
        log.warn("[TieredModelRouter] Stream model '{}' failed ({}), failing over to '{}'",
                selection, err.getMessage(), ordered.get(index + 1));
        return streamFromIndex(prompt, ordered, index + 1);
    });
}
```

## 03、面向 Prefix Cache 的六槽位预算裁剪与三层画像持久化

搞定了模型供应与高可用切换，接下来就是替平台和用户省钱的重头戏，也就是上下文工程（Context Engineering）。很多刚做 Agent 的同学容易走入两个极端，要么不做任何裁剪导致长对话报 400 超窗错误，要么每轮都把动态检索出来的记忆片段插在系统提示词最顶上，亲手废掉了云厂商的 Prefix Cache。

### 固定六槽位组装顺序与服务端 Prefix Cache 命中机制

先用两句话把服务端 Prefix Cache 的脾气摸透。大模型推理服务在收到消息数组时，会从第 `0` 个字节开始向后做精确前缀哈希匹配；只要遇到哪怕一个标点符号的改动，从改动位置往后的所有内容都无法复用历史 KV Cache，必须重新走一遍高成本的 Prefill 矩阵运算。

![](https://cdn.paicoding.com/stutymore/02-✅02.提示词的使用-20260704155716.png)

顺着这个物理规律，求职派在排位 `Order = 10` 的六槽位上下文预算拦截器中，严格按照“内容变化频率从低到高”的顺序拼装整份请求载荷，把上下文划分为泾渭分明的六个固定槽位：

- **槽位 1 全局静态安全规则（`Layer1:StaticRules`）**：包含防提示词注入声明、隐私保护红线与输出格式纪律，应用启动后跨所有轮次恒定不变，稳坐最顶端。
- **槽位 2 业务角色指令（`Layer2:RoleInstructions`）**：当前业务 Agent 的职责边界与工作流规范（取自各模块独立的 `prompts/*.md` 模板），在同一会话绑定期间保持不变。
- **槽位 3 租户三层用户画像（`Layer3:UserProfile`）**：按固定顺序拼接的全局规范与当前求职者的沟通偏好、渠道名片及核心履历，在单次会话周期内几乎保持静态。
- **槽位 4 滚动会话摘要（`Layer4:SessionSummary`）**：早期滑出窗口的对话浓缩记录，每满 `10` 条消息才异步刷新一次，变化频率中等，限额占用剩余动态预算的 `25%`。
- **槽位 5 查询感知情景记忆（`Layer5:EpisodicMemory`）**：根据用户当轮输入提示词实时召回的历史跨会话事实，每轮都会变化，限额占用扣减摘要后剩余动态预算的 `30%`。
- **槽位 6 滑动窗口近期对话与当轮输入**：最近几轮原始的 `user` 与 `assistant` 交替消息，吃掉最后剩下的全部动态预算，且最新一条用户提示词享有刚性保底额度，绝不允许被截断丢弃。

【截图：面向服务端 Prefix Cache 的六槽位上下文组装与预算分配图；风格：three-layer；截图目标：清晰展示前 3 个静态槽位字节锁定命中服务端 KV Cache、后 3 个动态槽位按 25% 与 30% 阶梯限额裁剪的边界关系；关键词：稳定前缀区、动态预算池、刚性保底】

我们结合预算拦截器的核心源码，看一眼这套比例阶梯是怎么算账的。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/memory/ContextBudgetAdvisor.java
String stablePrefix = String.join("\n\n", systemSections);
int usedTokens = estimateTokens(stablePrefix);

// 最新一条用户输入保底预留预算，确保当轮指令永不裁丢
int latestUserTokens = latestUserMessage != null ? estimateTokens(latestUserMessage.getText()) : 0;
int dynamicBudget = Math.max(0, totalBudget - usedTokens - latestUserTokens);

// Layer 4：会话摘要（控制在动态预算 25% 以内，保底 64 Token）
String boundedSummary = trimTextToTokenBudget(sessionSummary, Math.max(64, dynamicBudget / 4));
if (!isBlank(boundedSummary)) {
    int sumTokens = estimateTokens(boundedSummary);
    if (sumTokens <= dynamicBudget) {
        systemSections.add("<!-- Layer4:SessionSummary -->\n" + boundedSummary.trim());
        dynamicBudget -= sumTokens;
    }
}

// Layer 5：查询相关情景记忆（控制在剩余动态预算 30% 以内，保底 64 Token）
String boundedEpisodic = trimTextToTokenBudget(episodicContext, Math.max(64, (dynamicBudget * 3) / 10));
if (!isBlank(boundedEpisodic)) {
    int epTokens = estimateTokens(boundedEpisodic);
    if (epTokens <= dynamicBudget) {
        systemSections.add("<!-- Layer5:EpisodicMemory -->\n" + boundedEpisodic.trim());
        dynamicBudget -= epTokens;
    }
}

// Layer 6：滑动窗口历史对话，从最新轮次往旧轮次倒序收录
List<Message> trimmedTurns = trimConversationWindow(conversationTurns, dynamicBudget + latestUserTokens);
```

把前三个槽位焊死在 `SystemMessage` 最前部之后，哪怕槽位 5 的情景记忆每轮都在变，前三个槽位组成的数千 Token 稳定前缀在云厂商推理集群里照样能连续命中 Prefix Cache。按线上多轮模拟面试实测，单这一项排布优化就能把多轮会话前部固定提示词的输入计费压低八成左右，首字响应延迟（TTFT）也跟着缩减了一大截。

### 滑动窗口归档摘要与二元分词叠加时间衰减的情景记忆

光有组装槽位还不够，槽位 4 的会话摘要、槽位 5 的情景记忆和槽位 6 的滑动窗口历史是怎么生产出来的？这就落到了求职派的多层记忆体系上。

在短期会话窗口这一层，滑动窗口记忆组件读取本地会话历史时执行三级过滤保护。先剔除用户在会话界面随手回复的“好的”“收到”“嗯”“ok”等纯寒暄确认语（仅过滤命中确认词表的用户侧短消息，保留模型回答与诸如“美团后端”这类高信息密度短提示词），防止无效口水话挤占窗口；再按保守估算公式将总长度控制在默认 `8000` Token 以内（至少保底保留最近 `10` 条消息）；最后卡住 `20` 条消息的条数上限。

![](https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711081251.png)

当单次会话累积消息数超过 `20` 条，并且达到更新步频（默认 `10` 的整数倍）时，后台线程自动触发滚动摘要提炼。那些即将滑出近期窗口的早期对话不会被粗暴丢弃，而是先原样归档保存到 `workspace/archives/{userId}/{channel}/` 目录备查，再截取最多 `30` 条消息交给单轮无状态调用器，浓缩成 `100` 字以内的增量滚动摘要写入 `summary-{channel}-{conversationId}.yaml`，下次请求自动装入槽位 4。

![](https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083757.png)

跨会话的情景记忆（Episodic Memory）则专门记录求职者在日常对话里透露的细碎事实与短期决策，比如“下周三下午面字节跳动生活服务一面”“倾向找杭州或上海的远程友好岗”。为了保持求职派本地“JDK 21 + MySQL 8”零额外向量中间件的清爽体验，情景记忆组件保存在 `workspace/users/{userId}/episodic-memory.yaml` 中（每位用户上限 `50` 条，会话满 `6` 条消息异步触发提炼），采用纯内存词法特征完成去重与查询召回。

![](https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711082124.png)

这套轻量情景记忆在读写两端各有一套巧思：

- **写时字符二元组去重**：新提炼的事实准备入库前，会在相同类别（`category`）下将新旧文本切分为相邻字符二元组（2-gram，即把“期望薪资”切分为“期望”“望薪”“薪资”），计算两者的 Jaccard 重合比例（交集大小除以并集大小）。只要相似度超过 `0.7`，就判定为重复表达并当场跳过，防止同一偏好反复刷屏。
- **读时技术词保留与双重加权排序**：检索时通过 `TransmittableThreadLocal` 拿到用户当轮输入的真实提示词，提取中文重叠二元组以及长度不少于 `2` 的英文技术词元（专门保留 `+#._-` 符号，确保 `C++`、`C#`、`Spring-AI` 不被普通分词器切碎）。过滤掉零分无关项后，在关键词命中基础分之上叠加两层乘数，7 天内新记忆乘 `1.2` 倍、30 天内乘 `1.1` 倍实现时间新鲜度衰减，属于个人偏好（`preference`）或关键决策（`decision`）的高价值类别再乘 `1.3` 倍，最终按总分降序截取前 `10` 条送入槽位 5。

### 三层用户画像渐进采集与分段锁原子持久化

相比随时间衰减的情景记忆，求职者的核心竞争力与性格偏好需要一套更稳固的结构化档案，这就是填在槽位 3 里的三层动态用户画像。画像采集模块在 `workspace/users/{userId}/` 租户专属目录下维护三份职责清晰的 Markdown 文档，并搭配全局只读的 `workspace/AGENT.md` 按固定顺序拼装：

- **灵魂契约层（`soul.md`）**：定义求职者期望 AI 顾问展现的沟通风格与情绪边界，比如喜欢一针见血指出简历硬伤，还是倾向温和鼓励式引导。
- **渠道名片层（`info.md`）**：汇总求职者的称呼、当前求职阶段、接入渠道标识与基础联络元信息。
- **核心履历层（`user.md`）**：结构化整理教育背景、工作年限、主力技术栈（如 Java 21、Spring Boot、高并发中间件）、代表性项目经历及目标城市薪资区间，作为后续岗位匹配度诊断打分与模拟面试出题的一手依据。

【截图：新用户三阶段渐进画像采集与老用户每 10 条异步增量更新流程；风格：whiteboard；截图目标：展示新用户从灵魂采集、双模履历采集到异步生成渠道名片的状态机流转，以及老用户满 10 条对话异步抽取合并且校验防污染的完整架构；关键词：三层画像、双模采集、增量更新】

如果新用户刚加微信或打开网页，上来就甩出一张二十个必填项的长表单，十有八九转身就关页面了。求职派设计了一个不招人烦的三阶段渐进引导状态机，先通过最多 `15` 轮自然寒暄摸清沟通偏好生成 `soul.md`；接着进入履历采集阶段，后台支持一键切换 **AI 对话引导模式**（最多 `20` 轮追问补齐履历空白）与 **零 Token 规则问卷模式**（预设 `8` 道标准问题，不消耗一分钱模型额度即可快速建档）；一旦履历落盘，立即拉起后台线程异步合成 `info.md` 并当场放行用户的业务请求，做到建档收尾零等待。流式对话期间，采集器还会通过尾部缓冲窗口将内部用于状态切换的完成标记剥离干净，保证求职者在会话界面看到的只有自然流畅的顾问回复。

对于已经建好档的老用户，求职偏好和项目数字往往会在后续改简历、聊 Offer 的过程中悄然变化。每当会话累计消息达到 `10` 的整数倍时，后台提取器会截取最近 `50` 条对话（单条消息保留上限设为 `4000` 字符，确保用户整段粘贴的长篇简历不会被拦腰截断），结合旧版 `user.md` 执行增量合并。写入前提取器会执行严格的结构校验，一旦发现模型输出缺失 Markdown 二级标题，或者混入了 `DSML`、`<tool_call` 等异常协议片段，立即丢弃本次提取结果并保留原档案不动。

既然会话历史、滚动摘要、情景记忆和三层画像全都落盘在本地工作空间的文件系统上，多线程并发读写与进程意外断电就是绕不开的工程考题。试想用户在飞书连续发两条消息，同时后台异步摘要线程刚好算完准备写回同一个会话文件，如果采用无锁覆盖写，后落盘的线程就会把用户刚发的新消息吞掉；万一写到一半宿主机断电，还会留下半截损坏的 YAML 或 Markdown 文件。

![](https://cdn.paicoding.com/stutymore/04-✅04.聊天上下文-20260711083704.png)

求职派在文件系统存储层通过 **Guava `128` 分片锁 + 同目录临时文件 `ATOMIC_MOVE` 原子替换 + 快照游标增量追平** 三板斧，把本地文件读写做到了数据库级别的可靠性。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/memory/FileSystemChatMemoryRepository.java
private void triggerAsyncPostProcessors(String conversationId, Path file,
                                        UserConversationInfo conversation, List<Message> snapshot) {
    int snapshotSize = snapshot.size();
    if (sessionSummarizer != null) {
        sessionSummarizer.autoAsyncSummarize(conversation, snapshot, compressedRecent -> {
            Lock lock = lockFor(file);
            lock.lock();
            try {
                // 若异步摘要生成期间磁盘又追加了新消息，将增量区间无损拼接到压缩窗口末尾
                List<Message> latestOnDisk = loadAllMessagesLocked(file, conversationId);
                List<Message> merged = new ArrayList<>(compressedRecent);
                if (latestOnDisk.size() > snapshotSize) {
                    merged.addAll(latestOnDisk.subList(snapshotSize, latestOnDisk.size()));
                }
                writeConversationLocked(file, conversationId, merged);
            } finally {
                lock.unlock();
            }
        });
    }
}

private static void writeAtomically(Path file, String content, String conversationId) {
    Path tempFile = file.resolveSibling(file.getFileName() + ".tmp." + UUID.randomUUID());
    try {
        Files.writeString(tempFile, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        try {
            Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tempFile, file, StandardCopyOption.REPLACE_EXISTING);
        }
    } catch (IOException e) {
        try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
        throw new RuntimeException("Failed to save conversation: " + conversationId, e);
    }
}
```

这套持久化方案把高并发下的三个死角堵得严严实实：

- **细粒度分段锁消除全局排队**：采用 `Striped.lock(128)` 按文件规范化绝对路径哈希取锁，不同求职者、不同渠道的会话读写分散在 `128` 把独立锁上并行推进，只有操作同一个文件的并发线程才会串行排队。
- **临时文件原子移动防断电损坏**：每次落盘先完整写入同目录下的 `.tmp.{UUID}` 临时文件，写完再调用操作系统级 `ATOMIC_MOVE` 原子重命名替换正式文件；任何时刻读取线程看到的要么是完整的旧文件，要么是完整的新文件，绝不会读到写了一半的残缺内容。
- **快照游标合并防异步覆盖**：投递异步摘要任务前先记下当时的消息列表长度 `snapshotSize`；等几秒钟后大模型摘要返回、回调线程重新拿到文件锁时，先重读磁盘上的最新全量消息，一旦发现条数大于 `snapshotSize`，就把这期间用户新发的增量消息原封不动追加到压缩后的窗口末尾，根除异步写覆盖近期对话的隐患。

## 04、双模动态工具裁剪沙箱与响应式流式 ReAct 引擎

上下文和记忆裁剪停当后，请求顺着拦截器管道来到了 `Order = 50` 的工具层与 `Order = 100` 的流式推理引擎层。这两层决定了 Agent 能不能安全、低成本且丝滑地调用外部世界的能力。

### 前置双模 Lucene 动态工具裁剪与多租户权限沙箱

随着求职派插件库不断丰富，各个 `plugins` 模块通过统一的自动发现包装契约向 Spring 容器注册工具，候选工具总数很快就突破了二十个。前面算成本账时提过，把二十多个工具的完整参数描述全塞进每次请求，既费钱又容易干扰模型判断。

![](https://cdn.paicoding.com/stutymore/jobclaw-function-call-02-tool-schema-20260911154037-4ae98b09.png)

Spring AI 社区扩展库虽然提供了一个现成的工具搜索拦截器，但我们在集成测试时发现它有一个致命的水土不服。社区那个拦截器继承自内置的同步工具调用基类，内部自带一套阻塞式的工具执行死循环，而且根本没有实现响应式 `StreamAdvisor` 接口。如果把它和我们自研的流式 ReAct 引擎同时挂到管道里，两个循环会争抢工具执行权，还会把原本顺畅的 SSE / WebSocket 流式推送半途截断报错。

看穿这层冲突后，我们只借用了底层的内存检索器组件（设定最低得分阈值 `0.25f`），自己动手写了一个同时实现同步 `CallAdvisor` 与流式 `StreamAdvisor` 的纯前置动态工具裁剪拦截器。它只干一件事，在请求到达 Agent Loop之前把无关和越权的工具 Schema 剔掉，绝不插手工具的实际执行。

```java
// core/src/main/java/com/git/hui/jobclaw/core/tools/LuceneDynamicToolAdvisor.java
public ChatClientRequest pruneToolsIfNeeded(ChatClientRequest request) {
    ChatOptions options = request.prompt().getOptions();
    if (!(options instanceof ToolCallingChatOptions tcOptions)) return request;
    List<ToolCallback> rawCallbacks = tcOptions.getToolCallbacks();
    if (rawCallbacks == null || rawCallbacks.isEmpty()) return request;

    // 先执行多租户角色与高危工具黑名单过滤
    List<ToolCallback> candidates = toolAccessPolicy != null
            ? toolAccessPolicy.filterCallbacks(rawCallbacks, toolAccessPolicy.resolveCurrentRole())
            : new ArrayList<>(rawCallbacks);

    int threshold = properties.candidateThreshold() != null ? properties.candidateThreshold() : 8;
    int maxResults = properties.maxResults() != null ? properties.maxResults() : 6;
    if (!Boolean.TRUE.equals(properties.enabled()) || toolSearcher == null || candidates.size() <= threshold) {
        return candidates.size() == rawCallbacks.size()
                ? request : rebuildRequestWithTools(request, tcOptions, candidates);
    }

    String userQuery = extractLatestUserQuery(request.prompt().getInstructions());
    String sessionId = ensureIndexed(byNameMap(candidates));
    List<ToolCallback> selected = searchViaLucene(sessionId, userQuery, maxResults, candidates);

    // 中文短查询在默认分词器下命中不足时，用字符二元组词法重合度补齐至 Top-6
    if (selected.size() < Math.min(maxResults, candidates.size())) {
        for (ToolCallback cb : rankByLexicalOverlap(candidates, userQuery)) {
            if (!selected.contains(cb)) {
                selected.add(cb);
                if (selected.size() >= maxResults) break;
            }
        }
    }
    return rebuildRequestWithTools(request, tcOptions, selected);
}
```

这段前置裁剪逻辑暗藏两道严密的工程防线。第一道防线是 **多租户纵深工具沙箱**。工具权限策略组件在对象装配与回调列表两端双重设卡，面向公网租户默认封禁 `bash`、`executeshell`、`read`、`write`、`edit`、`addstdiomcpserver` 等 `12` 个宿主机高危工具名；凡是涉及租户工作空间文件读写的工具，统一经过路径沙箱核验，先拦截包含 `..`、`/`、`\` 的非法用户标识并调用 `normalize()` 断言逻辑路径落在 `workspace/users/{userId}` 之内，再沿已存在的父目录向上回溯调用 `toRealPath()` 解析操作系统真实物理路径，防止有人利用软链接（Symlink）逃逸读取宿主机上的 `.env` 密钥或其他租户的简历。

【截图：多租户工具权限门禁与双模 Lucene 动态裁剪漏斗图；风格：checklist-card；截图目标：展示 20+ 原始工具依次经过 12 项高危黑名单剔除、真实物理路径防软链逃逸核验、内存 Lucene 检索与中文二元组兜底，最终仅保留 Top 6 工具 Schema 送入大模型的漏斗效果；关键词：12 项黑名单、toRealPath 防逃逸、Top 6 裁剪】

第二道防线是 **内存 Lucene 混合词法兜底**。当安全过滤后的候选工具数超过 `8` 个（`candidateThreshold = 8`）时，拦截器按工具名集合生成唯一签名懒加载构建内存索引；由于 Lucene 默认标准分词器对四五个字的中文短提示词（如“查阿里后端岗”）偶发召回偏少，一旦检索结果不足 `6` 个，立即启用中文字符二元组与英文词重合度打分补齐至 Top `6`（`maxResults = 6`）。经此一裁，单轮请求携带的工具 Schema 词元开销稳稳砍掉 `70%` 以上，又避开了双循环争抢执行权的冲突。

### 基于单流多播的响应式流式 Agent Loop与生命周期钩子

经过前面六道拦截器的层层安检与瘦身，精简后的 `ChatClientRequest` 终于抵达排位 `Order = 100` 的自研流式 ReAct 拦截器。

为什么求职派要关掉 Spring AI 默认的工具自动执行循环，花力气自研一套同步与响应式双模 ReAct 引擎？在真实业务里跑过一轮就能体会到三个刚需，其一是多步循环时不能重复触发外层记忆拦截器把中间态的 `tool_calls` 和冗长网页正文反复刷进会话 YAML 文件；其二是流式状态下求职者盯着屏幕等反馈，每一步“正在调用什么工具、拿到了什么结果摘要”都得实时推送到前端界面，不能黑盒卡顿十几秒才蹦出最终答案；其三是必须在每一轮模型推理前后、每一次工具调用前后埋入统一的生命周期钩子，才能算出毫厘不差的 Token 账单。

![](https://cdn.paicoding.com/stutymore/10-react-loop-layering-20260725103109-e140855b.png)

求职派的自研 ReAct 引擎采用 **“首轮走链、续轮直连”** 的分层结构，默认最大循环轮次设为 `10` 轮（`maxIterations = 10`）。第 `0` 轮请求调用 `chain.nextStream(request)` 走完外层护栏、记忆挂载、六槽位预算裁剪与动态工具筛选；一旦模型返回 `tool_calls` 需要进入第 `1` 到第 `9` 轮续推时，引擎改为调用底层 `ChatModel` 直连流式接口（保持 `internalToolExecutionEnabled(false)`），既复用了第 `0` 轮已经组装好的稳定前缀与精选工具集，又避免了重入外层记忆拦截器造成历史消息重复落盘。

整套引擎最硬核的部分在于响应式流式分支如何做到“一边不卡顿地往外推字，一边在流结束瞬间拿到完整工具调用参数去调用阻塞工具”。下面来看核心流式编排源码。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java
private Flux<ChatClientResponse> streamWithReAct(
        ChatClientRequest request, StreamAdvisorChain chain, List<Message> messages,
        int iteration, String chatId, AtomicBoolean terminated) {
    Flux<ChatClientResponse> responseFlux = (iteration == 0)
            ? chain.nextStream(request)
            : callModelDirectStream(messages, request, chatId);
    AtomicReference<ChatClientResponse> aggregatedRef = new AtomicReference<>();
    GuardrailContext.WhitelistHolder guardrailHolder = GuardrailContext.currentOrInit();

    return responseFlux.publish(shared -> {
        ChatClientMessageAggregator aggregator = new ChatClientMessageAggregator();
        Flux<ChatClientResponse> streamingBranch = aggregator.aggregateChatClientResponse(
                shared, aggregatedRef::set);
        Flux<ChatClientResponse> recursionBranch = Flux.defer(() -> {
            GuardrailContext.bind(guardrailHolder);
            return handleAggregatedResponse(
                    aggregatedRef.get(), request, chain, messages, iteration, chatId, terminated);
        }).subscribeOn(Schedulers.boundedElastic());
        return streamingBranch.concatWith(recursionBranch);
    });
}
```

这段不到二十五行的响应式代码，用三个精巧的算子配合解开了流式工具调用的死结：

- **`Flux.publish` 单流多播防重复请求**：如果对同一个冷流（Cold Flux）既订阅推给前端、又订阅聚合工具参数，底层会向大模型发起两次 HTTP 请求扣双倍的钱。通过 `responseFlux.publish(shared -> ...)` 将上游单次模型流转为热共享流，`streamingBranch` 分支利用消息聚合器把每个增量碎片零延迟推向客户端，同时在流结束瞬间将拼装完整的响应对象塞进 `AtomicReference` 引用槽。
- **`Schedulers.boundedElastic()` 弹性线程池卸载阻塞 IO**：通过 `concatWith` 紧跟在主流身后的 `recursionBranch` 分支，用 `Flux.defer` 延迟读取刚刚攒好的完整响应。一旦发现模型发起了工具调用，整段工具执行逻辑全部通过 `.subscribeOn(Schedulers.boundedElastic())` 卸载到独立的弹性线程池中运行，绝不占用半毫秒 Netty EventLoop 线程，同时在首行重新绑定输出护栏的 URL 白名单上下文，防止跨线程切换后误伤工具刚查出来的合法招聘链接。
- **工具异常软捕获与四态流式响应单元**：执行工具时如果遇到目标招聘网页超时或参数校验报错，引擎不会粗暴中断整场对话，而是把报错信息包装成 `"Tool execution failed: ..."` 填进 `ToolResponseMessage` 喂回给模型，让模型自己换个关键词重试或如实告知用户；每轮工具跑完还会构造一个带 `toolResult=true` 标记的合成消息包（单条结果截取前 `500` 字符预览，工具入参截取 `120` 字符摘要），经下游四态转换器拆分为“深度思考内容、工具调用动作、工具结果预览、正式回答正文”（完整保留代码缩进与换行符 `\n`）实时渲染到工作台会话界面。

![](https://cdn.paicoding.com/stutymore/06-✅06.工具调用FunctionCall-20260714084740.png)

围绕这个流式循环，引擎在 `beforeReasoning`、`afterReasoning`、`beforeActing`、`afterActing`、`onComplete`、`onError` 六个切面按 `@Order` 优先级串起了三枚核心中间件。排在 `@Order(10)` 的配额守卫中间件在首轮推理前按会员等级冻结预估额度，每轮 `afterReasoning` 累加真实的输入输出 Token；排在 `@Order(20)` 的分布式追踪中间件自动记录符合 OpenTelemetry GenAI 语义规范的模型与工具 Span；排在 `@Order(30)` 的监控中间件负责落库每次调用的耗时与状态码。

【截图：流式 ReAct 单流多播与六阶中间件 CAS 终态结算时序图；风格：swimlane；截图目标：展示 Flux.publish 分流实时推送与 boundedElastic 工具执行，以及正常结束、异常报错、用户关页面取消三条退出路径通过 AtomicBoolean CAS 保证配额仅结算一次的机制；关键词：Flux.publish、boundedElastic、CAS 防重防漏】

针对流式场景最容易出账务漏洞的“用户看了一半关掉网页”情况，引擎在外层流出口同时挂载了 `.doOnError` 与 `.doOnCancel` 监听（取消流映射为 `stream_cancelled` 异常），并配合请求级 `AtomicBoolean` 终态锁执行 `compareAndSet(false, true)`。无论对话是顺顺利利答完、中途上游断开报错，还是求职者手快点了停止生成，全局保证有且仅有一次触发终态结算或冻结配额释放，在 `31` 次真实模型调用压测结束后，数据库冻结余额分毫不差归 `0`。

把多供应商纯 SDK 适配、分级熔断网关、Prefix Cache 六槽位预算裁剪、分段锁三层画像持久化、Lucene 动态工具沙箱与单流多播流式 ReAct 串成一体后，求职派的 Agent Harness既扛住了公网长会话的成本压力，也守住了多租户并发下的稳定性与账务一致性。下一篇我们将顺着这套Harness往上走，拆解求职派如何结合本地持久化 Lucene 混合索引、RRF 倒数秩融合与 LangGraph4J 状态图，跑通职位数据清洗入库、确定性岗位匹配度诊断与四阶段模拟面试业务编排。

## JobClaw 如何写到简历上？

**项目名称**：求职派 JobClaw（面向公网多租户的生产级多 Agent 运行时与求职助手后端）

**项目简介**：基于 Spring Boot 4 与 Spring AI 2.0 构建可扩展多 Agent Harness，统一承接多供应商模型路由、Prefix Cache 上下文预算管理、动态工具权限沙箱及非阻塞流式 ReAct 推理循环。

**技术栈**：Java 21、Spring Boot 4.0.5、Spring AI 2.0、Project Reactor、Apache Lucene、Guava Striped Lock、DashScope SDK、OpenTelemetry

**核心职责**：

- 基于 Spring AI 2.0 与百炼原生 SDK 隔离多供应商多模态协议，设计免费与 VIP 分级模型熔断网关（连续失败 `3` 次熔断 `60` 秒、首包前流式自动切换），消除单轮无工具提取的协议污染。
- 面向云厂商 Prefix Cache 设计固定六槽位上下文预算拦截器，将安全规则、角色指令与三层用户画像锁定为静态前缀，对滚动摘要（限额 `25%`）与二元分词加时间衰减的情景记忆（限额 `30%`）执行动态裁剪。
- 基于 Guava `128` 分段锁、同目录临时文件 `ATOMIC_MOVE` 原子替换与快照游标增量合并实现会话与画像持久化，根除高并发异步摘要写覆盖与断电文件损坏隐患。
- 自研双模前置 Lucene 动态工具裁剪拦截器与多租户路径沙箱，封禁 `12` 类高危工具并通过 `toRealPath()` 拦截软链接逃逸，超 `8` 个候选工具按提示词筛出 Top `6`，单轮工具 Schema 开销削减 `70%` 以上。
- 基于 Reactor `Flux.publish` 单流多播与 `boundedElastic` 线程池卸载构建非阻塞流式 ReAct 引擎，实现“首轮走链、续轮直连”防记忆重复落盘，并通过六阶中间件与 `AtomicBoolean` CAS 终态锁保障流取消场景下配额零漏扣。
