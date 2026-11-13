---
title: 01、Spring-AI-2.0核心抽象与多供应商提示词工程实战
date: 2026-11-13
categories:
  - Java
  - SpringBoot
  - SpringAI
tags:
  - 求职派
  - JobClaw
  - SpringAI
author: 沉默王二
---

大家好，我是二哥呀。

在前面的工程篇里，我们已经把求职派的 22 个 Maven 模块、双模数据库演进和容器化部署底座搭得稳稳当当。从这一篇开始，正式进入整个专栏技术含金量极高的 `SpringAI篇`。很多 Java 后端同学刚上手写大模型应用时，最喜欢干的一件事就是在业务 Service 里到处拼接 HTTP 请求调 `/v1/chat/completions`，前两天刚把 DeepSeek 文本对话跑通，产品经理突然说要加阿里百炼视觉模型识别校招内推海报、要加 Anthropic 模型做深度简历诊断、还要支持求职者上传 `.md` 简历附件，原本几百行的胶水代码瞬间就改不动了。

求职派基于 **Spring AI `2.0.0-M4`** 构建了一套高内聚的模型接入与提示词工程底座。它既利用官方的 `ChatModel`、`ChatClient`、`Prompt` 与 `Media` 标准抽象屏蔽了底层协议异构性，又针对真实多租户求职场景补齐了多厂商物理隔离、按能力类型路由端点路径、小体积文本附件内联免误切视觉模型以及面向服务商前缀缓存（Prefix Prompt Caching）的六层上下文编排。今天二哥就把这套设计掰开揉碎讲给你听。（全文比较肝，保证大家能学到很多）

## 01、ChatModel 与 ChatClient 双层抽象及三级调用封装

理解 Spring AI 2.0 的第一步，是分清 `ChatModel` 和 `ChatClient` 这两个核心接口的职责边界，它们的关系酷似 Spring 生态里大家熟知的 `JdbcTemplate` 与高级流式构建器，或者 `RestTemplate` 与 `RestClient`。

处在底层的 `ChatModel` 是面向模型厂商协议的统一通信契约，定义了同步阻塞推理 `call(Prompt)` 与基于 Reactor 响应式流的 `stream(Prompt)`（返回 `Flux<ChatResponse>`）。无论底下接的是 DeepSeek、通义千问还是 Claude，向上暴露的入参都是携带消息列表与采样参数的 `Prompt`，出参都是携带生成结果及 Token 消耗元数据的 `ChatResponse`。而处在上层的 `ChatClient` 则是面向应用开发者的流式编排门面，负责把系统指令、用户消息、对话记忆拦截器（Advisor）、工具回调（ToolCallback）以及结构化实体转换串联成一条优雅的流式声明链。

不过在求职派里，业务专家模块并不会在代码里四处散落原生的 `ChatClient.builder(chatModel)` 调用。为了统一收口安全护栏、多租户配额记账、三层用户画像注入以及动态模型路由，`core` 模块在 Spring AI 之上封装了清晰的三级大模型调用门面：

```java
public interface LlmCaller {
    String call(UserConversationInfo conversationInfo, ChannelReceiveMessage message);

    <T> Flux<T> stream(UserConversationInfo conversationInfo,
                       ChannelReceiveMessage message,
                       Function<ChatResponse, T> func);
}
```

如上方接口契约所示，三级调用实现各司其职：第一级轻量无状态调用器专供意图识别、离线摘要提炼等无需挂载历史记忆与工具循环的短平快内部推理；第二级业务代理调用器自动组装前置输入护栏、滑动窗口对话记忆、上下文预算裁剪、Lucene 动态工具检索、输出链接核验以及自定义 ReAct 工具循环；第三级用户偏好调用器则在此基础上融合了 `provider#modelName`（例如 `deepseek#deepseek-chat`）的用户级与渠道级偏好解析，让上层五大业务专家只需关注领域提示词本身。

```mermaid
flowchart TD
    Biz["五大业务 Agent 领域模块"] --> Tier3["第三级：用户偏好与多模态感知调用器"]
    Tier3 --> Tier2["第二级：记忆/护栏/预算/ReAct链业务调用器"]
    Tier2 --> Tier1["第一级：无状态轻量推理调用器"]
    Tier2 --> Client["Spring AI 2.0 ChatClient 流式门面"]
    Client --> Model["Spring AI 2.0 ChatModel 协议驱动"]
```

【截图：Spring-AI双层抽象与求职派三级LLM调用封装；风格：three-layer；截图目标：展示业务Agent、求职派三级调用器封装层与SpringAI原生ChatClient及ChatModel之间的分层协作关系；关键词：ChatModel、ChatClient、三级调用器、Flux流式响应】

## 02、多模型供应商物理隔离与按能力类型分流端点路径

解决了上层怎么调的问题，我们再看底下怎么把国内外多家大模型稳稳接进来。求职派在 `providers/` 聚合目录下拆分了 `openai`、`ali` 和 `anthropic` 三个互不依赖的子模块，每个子模块实现统一的供应商扩展契约并声明自身的 `apiStyle` 标识。

其中 `providers/openai` 负责承接所有遵循 OpenAI 兼容协议的服务商（涵盖官方 OpenAI、DeepSeek、智谱 GLM、月之暗面 Kimi 等）；`providers/ali` 专门适配阿里百炼 DashScope 的 `/compatible-mode/v1` 接入规范与专属参数；`providers/anthropic` 则封装了 Anthropic 官方 Java SDK 与请求体前置处理，连本地 Claude Code OAuth 令牌提取与标准 `x-api-key` 双模式都做了兼容隔离。后台管理员在页面新增或更新供应商密钥时，核心管理器会按用户偏好动态构建对应的模型实例：

![多模型供应商自定义接入架构示意](https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713100148.png)

在接入兼容协议厂商时，二哥带大家看一个极易踩坑的细节：**不同模型能力类型的 API 子路径根本不一样**。很多开源项目在构建底层 HTTP 客户端时，把请求路径写死成了 `/v1/chat/completions`，结果一旦调用文本向量嵌入（Embedding）做职位语义检索，或者调用文生图、语音合成接口，服务端就会报 404 或协议格式错误。

求职派在模型提供者管理器内部专门设计了按 `ModelType` 枚举分流端点路径的解析逻辑：

```java
static String resolveEndpointPath(ProviderConfig providerConfig, ModelConfig.ModelType modelType) {
    return switch (modelType) {
        case EMBEDDING -> providerConfig.getEmbeddingsPath();
        case IMAGE -> providerConfig.getImagesPath();
        case TTS -> providerConfig.getSpeechPath();
        case TEXT, VISION -> providerConfig.getCompletionsPath();
    };
}
```

观察这段紧凑的 Java 21 `switch` 表达式可以发现：只有纯文本推理（`TEXT`）和图文多模态理解（`VISION`）共享对话补全路径（默认 `/v1/chat/completions`）；当上层请求向量化模型（`EMBEDDING`）时，路由自动切往 `embeddingsPath`（默认 `/v1/embeddings`）；请求图像生成（`IMAGE`）或语音合成（`TTS`）时，则分别路由至 `/v1/images/generations` 与 `/v1/audio/speech`，并且允许针对非标私有网关在供应商配置中单独覆写任意一条子路径。

```mermaid
flowchart LR
    Req["模型解析请求 (userId + ModelType)"] --> Pref["读取用户偏好 provider#modelName"]
    Pref --> Style{"匹配供应商 apiStyle"}
    Style -->|"openai / ali"| SwitchPath["按 ModelType 分流子路径"]
    Style -->|"anthropic"| ClaudeSdk["Anthropic 专用客户端构建"]
    SwitchPath -->|"TEXT / VISION"| ChatPath["/v1/chat/completions"]
    SwitchPath -->|"EMBEDDING"| EmbPath["/v1/embeddings"]
    SwitchPath -->|"IMAGE / TTS"| MediaPath["/v1/images 或 /v1/audio"]
```

【截图：多供应商隔离与ModelType端点路径分流机制；风格：swimlane；截图目标：展示用户偏好解析后按apiStyle隔离SDK并按TEXT、VISION、EMBEDDING、IMAGE分流API子路径的完整路由；关键词：providers隔离、apiStyle、ModelType、端点路径分流】

![后台配置不同厂商模型参数与能力类型](https://cdn.paicoding.com/stutymore/05-✅05.自定义大模型接入-20260713103832.png)

## 03、厘清图像生成与视觉理解边界：小附件内联与自动切模型

聊到了 `IMAGE` 和 `VISION` 两个枚举值，我们就必须把初学者最容易混淆的一组概念掰扯清楚：**文生图（Image Generation）与多模态视觉理解（Vision Understanding）在 Spring AI 2.0 里走的是两条截然不同的通道**。

文生图是“输入一段文字提示词，让模型画出一张新图”，底层对应的是 `ImageModel` 接口（例如 DALL·E 或万相绘图模型）；而在求职派的真实业务里，求职者往微信或网页工作台发一张“2027 届秋招内推汇总海报长图”，或者猎头在后台上传一张校招薪资表截图让 AI 提取岗位信息，这属于“输入图片加文字指令，让模型看懂图片并输出文本”，底层走的依然是 `ChatModel`，只不过需要在 `UserMessage` 中挂载 `org.springframework.ai.content.Media` 多模态附件对象：

![Spring AI 图像生成与多模态视觉理解通道对比](https://cdn.paicoding.com/stutymore/11-SpringAI-image-vs-vision-20260726085558-b8c9e71d.png)

然而在多渠道实战中，用户发过来的附件五花八门：既有 `.png`、`.jpg` 格式的招聘海报图片，也有 `.md`、`.txt`、`.json`、`.csv` 格式的个人简历文本或岗位列表。如果只要看到消息里带了附件，就不分青红皂白统统塞进 `Media` 对象并把模型切到 `VISION` 视觉模型，会立刻引发两个严重后果：一是绝大多数视觉多模态模型的单价远高于普通文本模型，拿昂贵的视觉模型读纯文本简历纯属烧钱；二是不少视觉接口对 `Media` 的 MIME 类型白名单极严，传入 `text/markdown` 往往当场返回 `400 Bad Request`。

为此，求职派在构建 `UserMessage` 时做了一层精细的“小体积纯文本附件内联分流”处理：

```java
if (isInlineTextAttachment(attachment.mimeType(), attachment.name())) {
    String content = readSmallTextAttachment(attachment);
    if (content != null) {
        textBuilder.append("\n\n<attachment name=\"").append(safeName).append("\">\n")
                .append(content).append("\n</attachment>");
        continue;
    }
}
```

这段代码的工程巧思在于：当检测到附件属于 `.txt`、`.md`、`.csv`、`.json`、`.log` 等纯文本类型且体积不超过 `1 MB` 上限时，系统会将其按 UTF-8 读取为字符串，包裹在 `<attachment>` 标签内拼入消息正文（随后前置安全护栏还会自动为其套上 `<untrusted_content>` 隔离策略防范间接提示词注入），此时 `UserMessage.getMedia()` 列表保持为空，继续使用高性价比的 `TEXT` 模型飞速处理！

只有当附件确属海报图片等二进制多模态媒体时，系统才会将其封装为 `Media`（支持内存字节流 `ByteArrayResource`、本地沙箱文件 `FileSystemResource` 或公网 `UrlResource`），并在获取客户端时探知 `m.getMedia()` 非空，自动将本次请求的模型类型由 `ModelType.TEXT` 升级为 `ModelType.VISION`：

![多渠道媒体附件解析与自动切换视觉模型流程](https://cdn.paicoding.com/stutymore/12-SpringAI-auto-model-detection-20260727140358-a7b7d439.png)

```mermaid
flowchart TD
    Input["多渠道收到带附件的用户消息"] --> Judge{"是否为 <=1MB 纯文本附件?"}
    Judge -->|"是 (.md/.txt/.csv/.json)"| Inline["读取UTF-8拼入 <attachment> 文本标签"]
    Inline --> TextModel["保持 Media 为空 -> 路由高性价比 TEXT 模型"]
    Judge -->|"否 (海报截图 .png/.jpg)"| BuildMedia["封装 Spring AI Media 资源对象"]
    BuildMedia --> VisionModel["检测到 Media 非空 -> 自动切换 VISION 视觉模型"]
```

【截图：小体积文本附件内联与海报图片自动切视觉模型决策图；风格：whiteboard；截图目标：对比1MB以内文本简历内联走TEXT模型省配额与海报截图封装Media自动升级VISION模型的双路径机制；关键词：Media对象、文本附件内联、自动切VISION、多模态适配】

## 04、模块自治提示词模板工程与大括号转义避坑

把模型通道理顺后，决定业务 Agent 专业度的核心武器就是提示词工程（Prompt Engineering）。很多初学者喜欢在 Java 代码里用加号或文本块硬编码几百行中文提示词，不仅排版混乱，每次微调一句引导词还要重新编译代码。

求职派将全系统 **11 份核心提示词模板**全部抽离为独立的 Markdown 资源文件，并严格按业务归属存放在各自模块的 `src/main/resources/prompts/` 目录下。比如 `core` 模块维护情景记忆提炼模板 `episodic-extract-prompt.md` 与长对话压缩模板 `session-summary-prompt.md`；身份采集模块维护 `soul`、`identity`、`info` 五份采集与提取模板；职位抓取、岗位推荐、人岗匹配诊断（`job-match-agent-prompt.md`）以及模拟面试官（`mock-interview-agent-prompt.md`）也各自掌管专属的专家指令集：

![Spring AI 提示词角色划分与模板加载示意](https://cdn.paicoding.com/stutymore/02-✅02.提示词的使用-20260704155716.png)

在运行时渲染动态参数时，Spring AI 提供了 `PromptTemplate` 工具类（底层默认基于 StringTemplate ST4 模板引擎），通过 `{placeholder}` 语法把职位详情、候选人画像或当前日期注入进去：

```java
PromptTemplate template = new PromptTemplate(promptResource);
Message systemMessage = new SystemMessage(template.render(Map.of(
        "userProfile", profileMarkdown,
        "targetJob", jobDetailText
)));
```

这里二哥必须给你提个醒，这也是无数同学在 Spring AI 2.0 里栽过跟头的经典大坑：**当你的 Markdown 提示词模板里包含 JSON 输出示例（例如 `{"score": 85, "gaps": []}`）时，如果原样扔进默认的 `PromptTemplate.render()`，ST4 引擎会把 JSON 里的大括号误当成未传值的模板变量，当场抛出模板语法解析异常！**

应对这个陷阱有两种干净利落的工程解法：第一，对于静态系统角色规则部分，优先使用 `SystemMessage` 原生字符串加载，把动态上下文通过独立段落或前置上下文组装器拼接，避免对含大量 JSON 示例的全文跑 ST4 模板解析；第二，若确需在同一份模板里混写变量与 JSON 样例，在 Spring AI 2.0 中可自定义 `StTemplateRenderer` 将变量定界符改为 `<var>` 尖括号风格，或者对字面量大括号执行转义，让 JSON 结构示例与动态占位符井水不犯河水。

```mermaid
flowchart LR
    MdFiles["各模块 src/main/resources/prompts/*.md (共11份)"] --> Load["ClassPathResource 按需读取"]
    Load --> CheckJson{"模板内是否含复杂 JSON 花括号示例?"}
    CheckJson -->|"纯动态槽位模板"| StRender["PromptTemplate 默认花括号渲染"]
    CheckJson -->|"含 JSON Schema 样例"| SafeRender["自定义定界符渲染或分段组装 SystemMessage"]
```

【截图：11份模块自治提示词分布与ST4花括号避坑卡片；风格：skill-card；截图目标：罗列core与五大agents模块下的11份.md提示词归属，并警示PromptTemplate渲染JSON示例时的花括号冲突解法；关键词：prompts目录、PromptTemplate、ST4引擎、JSON花括号避坑】

## 05、面向前缀缓存命中的六层提示词上下文组装策略

写好了单份提示词模板还不够。在多轮深度求职咨询或模拟面试场景下，每发一条消息都要携带安全规则、专家人设、用户三层画像、历史摘要、情景记忆以及最近几轮对话。如果每次请求都把动态变化的时间戳、检索结果或最新历史记录乱序塞在 `SystemMessage` 最开头，就会亲手废掉现代大模型服务商（如 DeepSeek、OpenAI、Anthropic、阿里百炼）提供的一项重磅省钱提速特性——**前缀提示词缓存（Prefix Prompt Caching）**。

大模型推理引擎的 KV Cache 前缀复用遵循严格的“从左到右逐 Token 精确匹配”规则：只要消息序列前半部分哪怕第 10 个字符变了一下，后面几千个 Token 的系统指令和用户画像缓存就会统统失效，每次都要按全价重新计算首字延迟（TTFT）。

为此，求职派在上下文预算拦截器中把发送给模型的提示词强制规整为**稳定度从高到低排列的固定六层结构**：

```java
public static final String CTX_STATIC_RULES = "jobclaw.context.staticRules";
public static final String CTX_ROLE_INSTRUCTIONS = "jobclaw.context.roleInstructions";
public static final String CTX_USER_PROFILE = "jobclaw.context.userProfile";
public static final String CTX_SESSION_SUMMARY = "jobclaw.context.sessionSummary";
public static final String CTX_EPISODIC_MEMORY = "jobclaw.context.episodicMemory";
```

我们顺着这六层的排布顺序往下看：第 1 层是全局静态安全与边界隔离规则，跨所有会话恒定不变；第 2 层是当前业务 Agent 的角色定义与工具使用规范，在同一专家会话内恒定不变；第 3 层是当前求职者的 `Info / Identity / Soul` 三层画像文档，在画像未发生更新的多轮对话间同样保持稳定；第 4 层是长对话归档生成的压缩摘要；第 5 层是按当前输入关键词实时召回的情景记忆片段；第 6 层则是经过 Token 预算裁剪后的最近滑动窗口对话与本轮最新指令。

```mermaid
flowchart TD
    L1["Layer 1: 全局静态安全隔离准则 (极高稳定度 - 强命中前缀缓存)"] --> L2["Layer 2: 业务 Agent 角色指令与工具规范 (高稳定度 - 强命中前缀缓存)"]
    L2 --> L3["Layer 3: 三层用户画像 Info / Identity / Soul (会话内稳定 - 命中缓存)"]
    L3 --> L4["Layer 4: 历史长对话压缩摘要 Session Summary (低频变动)"]
    L4 --> L5["Layer 5: 当前查询相关的情景记忆 Episodic Memory (按轮动态召回)"]
    L5 --> L6["Layer 6: 预算裁剪后的滑动窗口对话与本轮提示词 (每轮递增)"]
```

【截图：面向Prefix-Prompt-Caching的六层上下文组装金字塔；风格：data-board；截图目标：按Layer1至Layer6展示从静态规则、专家人设、三层画像到动态摘要、情景记忆与滑动窗口的稳定度排序及KV缓存复用区；关键词：Prefix Caching、六层上下文、KV Cache复用、预算裁剪】

通过把最稳定的前三层牢牢钉死在提示词最前端，求职者在连续十轮模拟面试或岗位筛选追问中，前三层数千 Token 的前缀几乎每轮都能命中云端服务商的 KV Cache，既砍掉了一半以上的输入侧算力开销，又显著缩短了流式首字响应耗时；而当第 4 至第 6 层动态历史累计超出上下文预算阈值时，预算控制器会按从旧到新的顺序精准裁剪尾部滑动窗口，绝不触碰前三层的稳定前缀。

![多轮对话提示词组装与流式输出效果](https://cdn.paicoding.com/stutymore/02-✅02.提示词的使用-20260704162434.png)

## ending

读到这里，相信你对 Spring AI 2.0 在复杂商业项目里的用法已经有了全新的认识。调通一次模型接口只是起点，通过三级调用门面收口横切逻辑、用多模块隔离多厂商 SDK 并按能力分流子路径、用小体积文本内联规避多模态误切浪费，再配合固定六层前缀结构榨干服务商的 KV Cache 红利，才算把大模型接入做到了工业级水准。

【提示词工程的下半场早已不是玄学调参，而是把模块边界、多模态路由与前缀缓存友好性写成确定性的上下文架构。】

搞定了通用对话与多模态接入之后，下一篇我们将直面大模型落地的头号工程顽疾——**JSON 结构化输出违约与超长批次返回截断丢数据**，带你拆解双版本 Jackson 共存边界与自动二分防截断提取器的硬核实现。

没有什么使我停留——除了目的，纵然岸旁有玫瑰、有绿荫、有宁静的港湾，我是不系之舟。我们下篇见！

### 如何把求职派写到简历上？

如果你准备在简历和面试中展示自己对 Spring AI 2.0、多模型网关以及上下文工程（Context Engineering）的实战积累，可以用下面这五条有机制、有取舍的要点来组织表达：

- **多供应商模型接入隔离与多能力路径路由**：基于 Spring AI 2.0 设计插件化多模型接入层，物理隔离 OpenAI 兼容、DeepSeek、阿里百炼与 Anthropic 等异构 SDK，支持按文本对话、视觉理解、向量嵌入、图像生成及语音合成动态路由协议端点并实现用户级偏好热切换。
- **三级大模型调用门面抽象**：在原生 `ChatClient` 与 `ChatModel` 之上封装无状态轻量推理、带记忆护栏业务推理与用户偏好感知推理三级调用链，统一收口同步及 Reactor `Flux` 响应式流式输出，大幅降低上层业务 Agent 的接入复杂度。
- **多渠道异构附件分流与自动多模态切换**：针对聊天渠道混合上传文本简历与招聘海报截图的场景，研发 1MB 以内纯文本附件内联标签转换与二进制图像 `Media` 识别机制，在阻断文本附件误触发高价视觉模型的同时实现图文消息零感知自动升级多模态推理。
- **模块自治提示词管理与模板安全渲染**：建立归属业务子模块的 11 套结构化 Markdown 提示词资产库，解决 ST4 模板引擎渲染复杂 JSON Schema 样例时的定界符冲突，实现业务专家角色指令的独立演进与热维护。
- **面向前缀缓存命中的六层上下文预算编排**：设计按内容稳定度分层排列的六层提示词组装器，将静态安全准则、专家指令与三层用户画像固定于前缀头部以提升云端服务商 Prefix Prompt Caching 命中率，并对动态记忆与历史滑动窗口实施按预算自动裁剪。
