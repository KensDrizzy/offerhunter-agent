---
title: 自研同步与响应式流式ReAct循环及中间件生命周期拦截实战
shortTitle: 04-自研同步与流式ReAct循环实战
description: 深度拆解求职派V3禁用Spring AI默认自动工具执行的原因，剖析首次走拦截器链而后直连模型的混合调用机制、响应式流多播聚合与非阻塞工具调度以及中间件生命周期管控。
keywords:
  - 求职派
  - JobClaw
  - ReAct循环
  - Spring AI Advisor
  - Project Reactor
  - 流式工具调用
  - 生命周期中间件
tag:
  - 求职派V3
  - 运行时内核
category:
  - 求职派
author: 沉默王二
date: 2026-11-13
---

大家好，我是二哥呀。

用过 Spring AI 开发智能体的同学大概都体验过框架开箱即用的工具调用便利性：给 `ChatClient` 塞几个 `@Tool` 注解标记的方法，大模型决定调工具时框架在底层默默帮你把函数跑完、把结果喂回去再调一次模型，最后把拼好的终局答案一次性吐出来。在命令行跑个小脚本时，这种“黑盒包办”确实省心；可一旦把它放进求职派这种带记忆持久化、带流式互动卡片渲染、带预占算力结算的生产级多 Agent 运行时里，框架默认的自动工具循环瞬间就会变成灾难制造机。

灾难主要体现在三个地方：第一，框架内置的工具调用拦截器在每轮循环重入整条拦截器管道时，会导致上游的消息记忆拦截器把中间态消息反复读取和重复追加写盘，把 YAML 会话历史搞得支离破碎；第二，黑盒自动执行把中间的“决定调用职位搜索工具”和“工具查回 5 个岗位摘要”全吞在了底层，前端网页工作台和飞书流式卡片在长达十几秒的工具执行期里一片空白，用户根本不知道智能体是在检索岗位库还是卡死了；第三，当流式对话中途被用户点击停止按钮取消订阅，或者多轮工具循环跑到第 4 轮抛错时，缺乏统一的生命周期钩子去通知配额账本释放预冻结的算力额度。

求职派在 V3 内核中果断通过 `internalToolExecutionEnabled(false)` 关停了框架默认自动工具循环，在 `core/agent/react` 模块手写了一套同时实现 `CallAdvisor` 与 `StreamAdvisor` 的自研推理行动循环拦截器，并配套设计了支持优先级排序与原子终态保护的生命周期中间件体系。这一篇我们就把这套全流程非阻塞流式 ReAct 引擎的底层机理一五一十拆明白。（全文比较肝，保证大家能学到很多）

## 01、为何弃用框架内置工具循环：首轮走链与次轮直连的混合架构

要想理解求职派自研推理行动循环拦截器的精妙之处，得先看清 Spring AI 拦截器管道在多轮工具调用下的副作用。在我们的七阶拦截器管道里，消息记忆拦截器、上下文预算组装拦截器和动态工具裁剪拦截器都排在推理行动循环拦截器的上游。当用户输入提示词发起第 `0` 轮请求时，上游拦截器依次完成历史会话加载、六层系统前缀裁剪组装以及候选工具筛选，随后在流结束或调用返回时把本轮用户提问与助手最终回复持久化进会话文件。如果第 `1` 轮、第 `2` 轮携带工具执行结果的追问依然重新走一遍上游拦截器管道，不仅每一轮都要白白重跑一次文件锁读取与 Lucene 工具检索，更致命的是消息记忆拦截器会把尚未走完的多轮中间片段反复写入磁盘记忆，造成历史记录错乱膨胀。

求职派用“首轮走链、后续直连”的混合调度架构漂亮地解开了这个死结。在自研推理行动循环拦截器（默认最大迭代上限 `maxIterations = 10`，管道排序优先级 `100`）中，只有 `iteration == 0` 的首次推理会调用 `chain.nextCall(request)` 或 `chain.nextStream(request)`，完整享受上游记忆注入、预算裁剪与工具过滤红利；一旦模型返回了非空的 `ToolCall` 工具调用指令，从第 `1` 轮迭代开始，循环引擎不再回调拦截器链，而是提取底层 `ChatModel` 实例发起带 `ToolCallingChatOptions`（显式维持 `internalToolExecutionEnabled(false)`）的原生模型调用。

```mermaid
flowchart TD
    A["用户输入提示词发起请求"] --> B["上游拦截器管道 (记忆加载 / 预算裁剪 / 工具筛选)"]
    B --> C["自研推理行动循环拦截器 (第 0 轮：调用 chain.next)"]
    C --> D{"检查模型输出是否含 ToolCall"}
    D -->|"无工具调用"| E["触发完成钩子并返回上游持久化最终回答"]
    D -->|"存在工具调用且未满 10 轮"| F["手动执行目标 ToolCallback 并组装 ToolResponseMessage"]
    F --> G["第 1..N 轮：绕过上游拦截器链调用底层 ChatModel"]
    G --> D
```

我们来看流式分支中区分第 `0` 轮与后续迭代轮次的真实源码：

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java
Flux<ChatClientResponse> responseFlux;
if (iteration == 0) {
    responseFlux = chain.nextStream(request);
} else {
    responseFlux = callModelDirectStream(messages, request, chatId);
}
```

短短 6 行分流代码，既保住了首尾两端与 Spring AI 标准记忆拦截器的无缝衔接，又让中间多达 9 轮的“行动—观察—再推理”内循环脱离了冗余的拦截器重入开销。而在手动执行工具的方法内部，引擎会从请求配置中提取携带当前用户身份与原始入站消息的 `ToolContext`，连同护栏白名单上下文一并传入 `callback.call(toolArgs, toolContext)`，并用 OpenTelemetry 工具级观测区间包裹每一次调用；即便某个外部工具（例如网页抓取超时或参数反序列化失败）抛出异常，引擎也会将其捕获封装为结构化错误文本塞进 `ToolResponse` 喂回给大模型自主修正重试，而不是让单次工具小故障炸毁整轮对话。

【截图：首轮走拦截器链与次轮直连底层模型的混合调度架构图；风格：three-layer；截图目标：对比展示第0轮经过记忆与裁剪管道、第1至N轮绕过管道直连ChatModel避免重复写记忆的路径差异；关键词：禁用内置自动执行、混合调度策略、工具异常软捕获】

## 02、攻克响应式流式ReAct难关：单流多播聚合与弹性线程卸载

同步模式下的 ReAct 循环用一个普通的 `for` 循环就能写出来，深度考验 Reactor 响应式编程内功的是流式 `adviseStream` 场景。试想一下流式推理面临的两难处境：第一，模型每吐出一个思维链字符或正文词元，我们必须零延迟原样推送给下游的 WebSocket 或飞书卡片，绝不能等整段话全生成完了再一次性发出去（那就退化成假流式了）；第二，只有等当前这轮流的所有分块全部发完、聚合成完整的 `AssistantMessage` 之后，我们才能看清模型到底有没有发起 `ToolCall` 工具调用，进而决定是结束对话还是执行工具并拼接下一轮推理流！如果傻傻地对上游 `responseFlux` 订阅两次（一次推前端、一次做聚合），大模型接口就会被真实请求两遍，双倍扣费且两次生成结果还不一致。

求职派利用 Project Reactor 的 `.publish(shared -> ...)` 多播操作符搭配 `ChatClientMessageAggregator` 消息聚合器，在不重复订阅上游模型流的前提下实现了“边实时吐字、边后台攒包、流尾无缝续接下一轮”的非阻塞递归管道。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java
return responseFlux.publish(shared -> {
    var streamingBranch = aggregator.aggregateChatClientResponse(shared, aggregatedRef::set);
    var recursionBranch = Flux.defer(() -> {
        GuardrailContext.bind(guardrailHolder);
        return handleAggregatedResponse(aggregatedRef.get(), request, chain, messages, iteration, chatId, terminated);
    }).subscribeOn(Schedulers.boundedElastic());
    return streamingBranch.concatWith(recursionBranch);
```

我们来逐行拆解上方这 8 行高含金量的响应式代码。`responseFlux.publish` 将单次模型网络流共享给内部函数：`streamingBranch` 分支在把每一个实时到达的分块转发给下游终端的同时，顺手把分块喂给聚合器，并在本轮流结束的瞬间通过 `aggregatedRef::set` 把拼装完整的响应对象存入原子引用；紧随其后的 `streamingBranch.concatWith(recursionBranch)` 保证了严格的先后时序——只有当前一轮实时分块流正常结束，`Flux.defer` 包裹的递归分支才会被惰性唤醒，从 `aggregatedRef` 取出完整响应核查是否存在工具调用。

更关键的一笔在于递归分支末尾挂载的 `.subscribeOn(Schedulers.boundedElastic())` 调度器切换！熟悉 Netty 与 Spring WebFlux 线程模型的同学都清楚，上游大模型 HTTP 流式客户端的完成信号往往运行在少量的 Netty EventLoop 网络 I/O 线程上；而接下来要执行的工具（无论是查询 MySQL 数据库、检索 Lucene 职位索引还是操纵 Playwright 无头浏览器抓网页）全都是典型的阻塞式操作。如果不把递归分支卸载到 `boundedElastic` 弹性线程池，一个慢工具就会把宝贵的 Netty I/O 线程卡死，甚至在响应式内部触发 `block()` 报错。与此同时，由于跨了线程池，代码在 `Flux.defer` 首行显式将上游捕获的护栏白名单句柄重新绑定到弹性工作线程上，确保工具查出的合法职位链接能顺利登记进防幻觉白名单，不会因为线程切换而丢失上下文。

```mermaid
sequenceDiagram
    participant M as 底层大模型流
    participant P as publish 单流多播器
    participant U as 下游终端卡片 (WebSocket / 飞书)
    participant E as boundedElastic 弹性线程池
    M->>P: 发射第 0 轮实时分块流
    P-->>U: streamingBranch 零延迟转发思考与工具调用分块
    P->>P: 消息聚合器后台累加并在流尾存入 aggregatedRef
    P->>E: concatWith 唤醒 recursionBranch (绑定护栏白名单上下文)
    E->>E: 阻塞执行目标工具并构造合成工具结果响应包
    E-->>U: 发射合成工具结果卡片分块
    E->>M: 递归发起第 1 轮直连模型流并拼接输出
```

【截图：响应式流式ReAct单流多播与弹性线程切换时序图；风格：swimlane；截图目标：清晰展现publish多播分流、concatWith时序衔接及boundedElastic线程卸载防止阻塞Netty线程的机制；关键词：单流多播聚合、concatWith递归拼接、弹性线程池卸载】

## 03、工具状态透明化：合成响应注入与四态流式单元解析

解决了流式循环在服务端的非阻塞调度，我们再解决前端用户体验的透明度问题：当引擎在弹性线程池里跑完了职位检索工具、拿到了 5 条匹配岗位的 JSON 数据后，怎么把这个结果也顺着同一条响应式流实时推送到前端界面渲染成可展开的“工具执行结果卡片”呢？要知道底层大模型只会吐出“我要调什么工具”（`ToolCall`），工具在本地跑出来的 `ToolResponseMessage` 是我们准备喂给下一轮模型的输入，原本并不在模型输出的 `ChatClientResponse` 流里。

求职派在这里设计了一个极为巧妙的“合成响应包注入”机制。每当 `executeTools` 在流式递归分支中跑完一轮工具，引擎会提取工具名称、编号与返回内容（单条预览截取前 500 个字符防止超大网页源码撑爆前端 DOM），构造一条携带特殊元数据标记 `Map.of("toolResult", true)` 的合成 `AssistantMessage` 响应包，然后通过 `Flux.just(toolResultResp).concatWith(nextFlux)` 把它插在下一轮模型推理流的最前面发射出去！

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/models/LlmRspCell.java
if (Boolean.TRUE.equals(output.getMetadata().get("toolResult"))) {
    return LlmRspCell.toolResult(output.getText());
}
String reasoning = (String) output.getMetadata().get("reasoningContent");
if (StringUtils.isNotBlank(reasoning)) {
    return LlmRspCell.thinking(reasoning);
}
```

当混合了真实模型分块与合成工具结果包的流抵达通道层时，上方展示的流式响应单元转换工厂便按严格优先级识别每一帧的身份：第一顺位识别 `toolResult=true` 元数据，转为 `toolResult` 工具结果单元；第二顺位提取 DeepSeek R1 等推理模型放在元数据里的 `reasoningContent` 字段，转为 `thinking` 深度思考单元；第三顺位检查非空的 `ToolCalls` 列表，转为展示函数名与入参的 `tool` 工具调用单元；最后处理普通文本正文 `content` 单元。这里还有一个容易踩坑的细节：流式 Markdown 分块常常单独吐出换行符 `\n` 或代码块缩进空格，因此判断普通正文时只能判 `text != null && !text.isEmpty()` 而绝不能用 `isNotBlank` 过滤空白符，否则推到前端的代码块与列表排版就会全部黏连在一行！

```mermaid
flowchart LR
    A["流式输出帧到达转换工厂"] --> B{"检查元数据 toolResult == true"}
    B -->|"命中"| C["封装为 toolResult 工具结果单元 (截取 500 字预览)"]
    B -->|"未命中"| D{"检查元数据含 reasoningContent"}
    D -->|"命中"| E["封装为 thinking 深度思考单元"]
    D -->|"未命中"| F{"检查含 ToolCalls 工具请求"}
    F -->|"命中"| G["封装为 tool 工具调用单元"]
    F -->|"未命中且非空串"| H["保留换行与空格封装为 content 正文单元"]
```

通过这套合成注入加四态转换方案，无论是网页工作台的气泡框，还是第一篇讲过的飞书 CardKit 2.0 折叠思考面板，都能顺滑地依次呈现出“深度思考推理 → 正在调用职位检索工具 → 工具返回 5 条岗位记录 → 生成个性化投递建议”的全透明交互过程。

【截图：四态流式响应单元在网页工作台与飞书卡片的渲染对照；风格：data-board；截图目标：展示thinking、tool、toolResult与content四类分块从后端合成注入到前端卡片分区展示的映射关系；关键词：合成响应包注入、四态单元识别、保留空白符排版】

## 04、中间件生命周期编排与流取消防漏账机制

如果把推理行动循环拦截器比作智能体内核的主发动机，那么围绕它运转的配额预占结算、OpenTelemetry 全景追踪、调用审计落库以及计划笔记动态注入等横切能力，如果全硬编码进拦截器类里，这个类很快就会膨胀到几千行且无法按模块按需装配。求职派为此抽象出循环生命周期中间件接口，沿着一次完整多步推理任务切分出六个标准切面钩子：`setContext`（会话开始挂载请求上下文）、`beforeReasoning`（每轮模型推理前）、`afterReasoning`（每轮模型返回后提取单轮 Token 消耗）、`beforeActing`（执行工具前）、`afterActing`（工具返回后），以及终态二选一的 `onComplete`（全部迭代完成）与 `onError`（发生异常或流取消）。

所有实现该接口的 Spring Bean 按 `@Order` 注解优先级自动排序挂载：排在第 `10` 位的是配额守卫中间件，负责在 `setContext` 阶段预冻结用户算力额度、在每轮 `afterReasoning` 累加真实输入输出词元消耗、在 `onComplete` 差额结算多退少补；排在第 `20` 位的是全景追踪中间件，负责按轮次生成符合语义规范的模型推理观测区间；排在第 `30` 位的是调用监控中间件，负责统计首包与总耗时落盘；此外还有插件模块按需注入的计划提示中间件。

```java
// core/src/main/java/com/git/hui/jobclaw/core/agent/react/ReActAdvisor.java
return streamWithReAct(request, chain, initialMessages, 0, chatId, terminated)
        .doOnError(err -> {
            if (terminated.compareAndSet(false, true)) notifyError(toEx(err), 0, chatId);
        })
        .doOnCancel(() -> {
            if (terminated.compareAndSet(false, true))
                notifyError(new RuntimeException("stream_cancelled"), 0, chatId);
```

在流式商业化场景下，最凶险的资产漏洞莫过于“客户端中途断开或取消生成导致预冻结配额永久泄漏”。比如用户刚发出一句复杂提问，配额守卫中间件已经在 `setContext` 阶段预占了 4000 个词元的额度，结果模型刚吐出两行字，用户随手关掉了网页标签页或者点了“停止生成”按钮——此时 Reactor 流并不会触发完成信号，也不会走 `.doOnError`，而是触发取消信号！如果不监听取消事件，预占记录就会永远卡在冻结状态扣死用户的余额；反过来，如果流既在内部某轮报错又在外层触发取消，重复调用结算回调又会导致双倍释放。

看上方那段守门员代码：求职派为每次请求分配了一个独享的 `AtomicBoolean terminated` 原子终态锁，无论是正常走完最后一轮触发完成通知、内层调用模型抛错、外层流式 `.doOnError` 捕获异常，还是用户主动断开触发 `.doOnCancel`（传入 `stream_cancelled` 原因），全都必须先通过 `terminated.compareAndSet(false, true)` 原子抢占终态权！这保证了无论经历多少轮递归流拼接或何种极端断连姿势，`onComplete` 与 `onError` 在整个请求生命周期中有且仅有一次被精确执行，配额账本按已完成轮次的真实消耗结算剩余退回，追踪区间准时闭合，滴水不漏。

```mermaid
flowchart TD
    A["开启请求分配唯一 chatId 与 terminated=false"] --> B["按 @Order 顺序执行 setContext (10:配额预占 -> 20:开启追踪 -> 30:监控计时)"]
    B --> C["多轮循环触发 beforeReasoning / afterReasoning / beforeActing / afterActing"]
    C --> D{"流终结信号到达"}
    D -->|"正常完成"| E["CAS(false, true) 抢占成功 -> 触发唯一一次 onComplete 差额结算"]
    D -->|"中途抛错 doOnError"| F["CAS(false, true) 抢占成功 -> 触发唯一一次 onError 释放剩余冻结额度"]
    D -->|"用户取消 doOnCancel"| F
```

【截图：ReAct生命周期六大钩子与CAS原子终态保护检查卡；风格：checklist-card；截图目标：展示按Order排序的四类中间件在六个生命周期节点的协作及CAS终态锁拦截流取消泄漏的保障；关键词：六阶生命周期钩子、有序中间件链、CAS防漏账锁】

## 05、高频面试考点梳理：手写流式ReAct引擎与响应式陷阱

只要你在简历上写了“自研同步与响应式流式双栈 ReAct 推理循环引擎”，技术二面和架构面几乎百分百会追着问细节。第一个高频追问是：“Spring AI 自己就有 `ToolCallAdvisor`，你们为什么还要费劲关掉它自己手写一套？”回答时抓住三个核心痛点一针见血：第一，内置循环重入整条 Advisor 链会导致上游记忆拦截器重复读写中间态消息污染会话文件，自研方案通过“第 0 轮走链、后续轮次直连底层 `ChatModel`”完美规避重复写记忆；第二，内置黑盒吞掉了中间工具执行过程，自研方案通过注入带 `toolResult=true` 元数据的合成响应包，让前端实时渲染思考、调工具、看结果全过程；第三，自研方案暴露了细到每一轮推理与行动前后的六大中间件钩子，支撑多轮累计 Token 精确计费与逐轮追踪埋点。

第二个必考的硬核技术题是：“在 WebFlux / Reactor 流式场景下实现多轮工具调用，你怎么做到既实时往前端推流、又能在流结束后判断要不要调工具，而且还不阻塞 Netty 线程？”这道题把 `.publish` 单流多播加 `concatWith` 加 `boundedElastic` 的三连招摆上桌面即可满分：通过 `responseFlux.publish` 将单次上游模型流一分为二，主分支经聚合器实时向下游吐出分块并将汇总结果写入原子引用，后置分支用 `Flux.defer` 延迟读取聚合结果并通过 `concatWith` 串在主分支尾部；由于工具执行包含数据库与无头浏览器等阻塞 I/O，递归分支显式切换至 `Schedulers.boundedElastic()` 弹性线程池，同时手动跨线程传递护栏白名单句柄防止 ThreadLocal 丢失。

第三个考察资损防控意识的问题是：“流式生成一半用户关掉浏览器取消了请求，你的预扣费账本怎么保证不卡死也不重复退款？”回答时点出 Reactor 流的 `.doOnCancel` 监听盲区与 `AtomicBoolean.compareAndSet(false, true)` 终态互斥锁设计：把流取消统一视作 `stream_cancelled` 异常归口到 `onError` 回调，依靠 CAS 原子锁确保正常完成、运行异常与主动取消三条路径全局至多触发一次终态结算，已跑完的前序轮次按 `afterReasoning` 累计值实扣、未消耗的预占余额原路解冻退回。

```mermaid
flowchart LR
    A["手写流式 ReAct 面试三板斧"] --> B["为何禁用内置 ToolCallAdvisor"]
    A --> C["如何实现非阻塞流式递归"]
    A --> D["流中途取消如何防资损漏账"]
    B --> E["第0轮走链次轮直连防重复写记忆 + 合成包推工具状态"]
    C --> F["publish 单流多播 + concatWith 续接 + boundedElastic 卸载阻塞工具"]
    D --> G["监听 doOnCancel + AtomicBoolean CAS 保证终态结算唯一执行"]
```

【截图：流式ReAct引擎核心面试攻防速查卡；风格：skill-card；截图目标：浓缩混合调用防重复写记忆、publish多播非阻塞递归与doOnCancel原子结算三大面试杀手锏；关键词：混合调用架构、Reactor单流多播、流取消防资损】

## ending

很多开发者觉得用框架就是配几个注解，一旦框架默认行为满足不了复杂业务就束手无策；而扎实的架构进阶之路，恰恰始于敢于掀开框架的引擎盖，看懂它的拦截器链与响应式流调度边界，在关键卡口换上自己亲手打磨的精密齿轮。首轮走链与次轮直连的分寸拿捏，`publish` 多播与 `boundedElastic` 的非阻塞接力，再到 `compareAndSet` 守住每一分算力配额的底线，【把黑盒的魔法还原为可控的状态机与数据流，智能体才能在生产高并发洪流中稳如磐石。】

搞定了多轮推理与行动的循环骨架，下一个棘手挑战马上就来了：随着对话轮数拉长，系统规则、用户画像、历史摘要、情景记忆和几十轮聊天记录一股脑儿往模型窗口里塞，不仅预算爆表，并发写文件还会丢消息！下一篇我们就来拆解求职派的上下文工程实战。加油吧，兄弟姐妹们。

### 如何把求职派写到简历上？

- **项目名称**：求职派（JobClaw）—— 面向求职全流程的多渠道多智能体协同平台
- **项目简介**：基于 Java 21 与 Spring Boot 4 构建的企业级求职智能体平台，统一接入微信、钉钉、飞书与网页工作台四类终端，提供意图路由、岗位混合检索、智能批处理采集、简历辅导与多租户算力计量能力。
- **核心技术栈**：Java 21、Spring Boot 4、Spring AI 2.0（CallAdvisor / StreamAdvisor）、Project Reactor、OpenTelemetry
- **核心职责**：
  - 针对框架内置自动工具循环引发的上游拦截器重入重复写记忆及流式中间状态黑盒问题，禁用默认工具自动执行，自主研发同步与响应式流式双栈 ReAct 推理行动循环引擎（支持最多 10 轮迭代防死循环）。
  - 设计“第 0 轮经由完整拦截器链注入记忆与裁剪工具、后续轮次直连底层模型”的混合调度机制，在保留首尾记忆持久化能力的同时消除多轮内循环重复读写磁盘与重复检索工具开销。
  - 基于 Project Reactor `publish` 单流多播、`ChatClientMessageAggregator` 实时聚合与 `concatWith` 惰性递归拼接实现非阻塞流式多步推理，并将阻塞式工具执行卸载至 `Schedulers.boundedElastic()` 弹性线程池且跨线程延续护栏白名单上下文，防止阻塞 Netty I/O 线程。
  - 首创流式合成工具响应包注入方案与四态流式响应单元解析器，将深度思考、工具调用入参、工具执行结果预览与保留排版的正文分块实时推送至 WebSocket 与飞书互动卡片，消除长耗时工具调用期间的前端交互白屏。
  - 抽象有序 ReAct 生命周期六阶中间件扩展接口，统一编排算力预占结算、单轮观测区间追踪与计划动态提示，并通过监听 `.doOnCancel` 配合 `AtomicBoolean` CAS 终态锁，保障用户中途取消流式生成时预冻结配额零泄漏、零重复结算。
