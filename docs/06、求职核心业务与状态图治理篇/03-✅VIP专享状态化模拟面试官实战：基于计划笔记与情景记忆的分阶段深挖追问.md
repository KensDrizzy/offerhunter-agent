# VIP专享状态化模拟面试官实战：基于计划笔记与情景记忆的分阶段深挖追问

大家好，我是二哥呀。

在星球做模拟面试复盘的时候，很多同学跟我吐槽过市面上那些通用大模型扮演的“AI 面试官”：刚上来第一轮看着还挺像模像样，问了个并发哈希容器的底层结构；结果候选人随口背了两句“数组加链表加红黑树”，模型立马顺着杆子往上爬，夸一句“回答得很棒”，扭头就跳去问职业规划了；要是中间候选人反问一句别的话题，模型连自己刚才面到哪一步都忘得一干二净，聊了十几轮连个像样的面评总结都没有。

一线大厂的技术面试官怎么可能这么好糊弄？但凡面过字节、阿里、美团后端岗的同学都知道，实战技术面是有严密节奏和探底纪律的：面试官手里捏着目标岗位的招聘要求和你的个人简历，先考底层技术原理，再揪住你简历上的核心项目追问选型取舍与压测数据，接着出一道高并发业务场景设计题看你的架构视野，最后综合四维表现给你定级；遇到你背八股文浮于表面的时候，面试官必定会连追两问探你的能力底线。更重要的是，从商业化产品演进的视角看，如果连会员权益门禁都没修好——比如旧版代码里 `VIP` 权限枚举的校验方法写了个空壳 `return true`，导致付费会员与普通账号毫无区分度——那整套商业变现逻辑根本立不住脚。

在求职派 V3 版本中，我们修复了智能体路由与快捷命令双通道的会员权限校验漏洞，并基于计划笔记状态机与文件系统情景记忆独立打造了 `agents/mock-interview-agent` 模块。它把一场漫长散乱的多轮对话，升级为受严格单活子任务约束的“技术原理、项目深挖、场景设计、综合面评”四阶段状态化面试，并在面评收尾时自动把暴露出来的知识盲区记入个人长期情景记忆。系好安全带，我们粗粗发～

## 01、修复会员权益漏洞与双通道门禁拦截

聊业务状态机之前，我们先得把商业化底座上的一个历史暗坑填平。在早期版本的代码巡检里，我们发现核心权限枚举里的 `VIP` 分支竟然写着恒定返回 `true`，相当于大门敞开却挂了把假锁；同时消息路由器在分发自然语言意图时，也没有把用户当前角色与目标智能体声明的权限等级做强制比对。

为了把模拟面试追问官打造为货真价实的付费会员核心权益，我们在 V3 版本首先修正了权限枚举判定逻辑，规定只有角色为 `VIP` 或 `ADMIN` 的账号才能通过会员级校验：

```java
// core/.../permission/AgentPermission.java
VIP {
    @Override
    public boolean enabled(UserRoleEnum role) {
        return Objects.equals(role, UserRoleEnum.VIP) || Objects.equals(role, UserRoleEnum.ADMIN);
    }
},
```

光改枚举还不够，用户在求职派里唤起模拟面试官有两条路径：一条是在对话界面输入 `/interview 1024` 快捷命令，另一条是用自然语言发送提示词（例如“帮我针对这个后端岗做一场模拟面试”）。如果只拦住命令却放过了自然语言意图路由，普通用户换个说法就能绕过门禁。因此我们在命令处理器和消息路由器两处入口同步立起了守卫，一旦模拟面试智能体通过 `permission()` 方法声明自己属于 `VIP` 等级，非会员账号无论走哪条通道都会收到清晰的权益升级引导，而会员账号带参输入 `/interview 1024` 时则会绑定当前会话并无缝放行至推理流：

```java
// agents/mock-interview-agent/.../MockInterviewCommandHandler.java
UserRoleEnum role = userService != null ? userService.getRole(userId) : UserRoleEnum.NORMAL;
boolean allowed = AgentPermission.VIP.enabled(role) || AgentPermission.ADMIN.enabled(role);
if (!allowed) {
    return process.apply("【模拟面试追问官】为求职派 VIP 专享能力...");
}
sessionBinder.bind(userId, conversationInfo.conversationId(), PresetAgentIntro.MOCK_INTERVIEW.getAgentId());
```

这套双入口鉴权把商业规则收拢到了统一的角色契约之下：普通求职者可以免费使用职位混合检索、投递看板与人岗匹配体检，当他拿到 `78` 分的匹配诊断报告、看到系统建议“输入 `/interview 1024` 开启针对性模拟面试”时，会员高阶服务的转化场景就顺理成章地建立起来了。

```mermaid
flowchart LR
    U["求职者下达任务 (/interview 1024 或自然语言)"] --> CH{"入口通道分流"}
    CH -- "快捷命令" --> CMD["面试命令处理器校验角色"]
    CH -- "自然语言" --> RT["消息路由器匹配意图并校验权限"]
    CMD --> VIP{"角色属于 VIP 或 ADMIN ?"}
    RT --> VIP
    VIP -- "否 (NORMAL)" --> DENY["拦截并返回会员权益引导文案"]
    VIP -- "是" --> BIND["绑定会话至模拟面试官并启动阶段规划"]
```

【截图：双通道会员权限校验与会话绑定流程图；风格：swimlane；截图目标：展示快捷指令与自然语言路由统一核验VIP角色权限并拦截越权访问的过程；关键词：权限枚举修复、双入口门禁校验、付费转化衔接】

**商业化功能的第一行代码永远是严丝合缝的权限边界，堵住旁路绕过漏洞才能撑起清晰的会员价值阶梯。**

## 02、锁定真实岗位要求与计划笔记四阶段单活约束

跨过会员门禁进入面试环节后，最核心的挑战就是“怎么防止大模型在十几轮对话里跑偏失忆”。如果只靠一段长长的系统提示词叮嘱模型按顺序提问，随着对话轮数拉长、历史消息不断膨胀，模型的注意力很容易被候选人某句跑题的回答带偏，要么漏掉场景设计环节，要么在同一道八股题上纠缠七八轮。

我们的解法是引入外部持久化的计划笔记组件，把面试流程从虚无缥缈的提示词口头约定，变成落在磁盘上的四阶段有限状态机。每当会员首次发起 `/interview 1024` 或尚未存在活跃面试计划时，面试状态服务会先去正式职位库查出编号 `1024` 的结构化岗位实体（将其真实网申地址登记到输出护栏白名单），同时读取工作空间下候选人的 `user.md` 画像，从中提炼出岗位核心技术栈焦点与候选人代表性项目经历，动态组装出量身定制的四个考察子任务并激活阶段 `0`：

```java
// agents/mock-interview-agent/.../MockInterviewStateService.java
List<String> fourStages = List.of(
        "技术原理：围绕「" + jdFocus + "」考察底层数据结构、并发机制与核心中间件运行机理",
        "项目深挖：结合候选人经历（" + projectFocus + "）追问模块职责边界、选型取舍、异常恢复与量化指标",
        "场景设计：针对「" + targetTitle + "」业务场景考察容量估算、高并发读写、一致性保障与降级方案",
        "综合面评：输出技术原理/项目深挖/场景设计/逻辑表达四维评分卡并记录薄弱点");
planNotebook.create(userId, "模拟面试 - " + targetTitle, fourStages);
planNotebook.updateSubtask(userId, 0, SubTaskState.IN_PROGRESS, null);
```

这四个阶段可不是随便保存在内存哈希表里完事。计划笔记底层按租户隔离存储在 `workspace/users/{userId}/plan-notebook.json` 文件中，不仅用正则严格校验用户标识防止路径穿越，还在每次写入时先落盘 `.tmp` 临时文件再执行原子替换（`ATOMIC_MOVE`），配合租户级细粒度锁防止并发写坏文件。更关键的是，计划笔记在代码层面立下了一条硬性不变量——**同一时刻最多只允许一个子任务处于进行中（`IN_PROGRESS`）状态**：

```java
// plugins/plan-notebook/.../PlanNotebook.java
if (state == SubTaskState.IN_PROGRESS) {
    boolean anotherInProgress = current.subtasks().stream()
            .anyMatch(task -> task.index() != index && task.state() == SubTaskState.IN_PROGRESS);
    if (anotherInProgress) {
        throw new IllegalStateException("Only one subtask can be IN_PROGRESS at a time");
    }
}
```

有了磁盘上的单活状态文件，大模型又是怎么在每一轮开口提问前感知到当前进度的呢？秘密就在推理循环前置中间件里。每次发起模型推理前，计划提示中间件都会自动清除旧提示，实时读取该用户最新的四阶段完成进度，将其格式化为 `<plan-notebook-hint>` 系统消息精准挂载到本轮上下文中：

```java
// plugins/plan-notebook/.../PlanHintReActMiddleware.java
messages.removeIf(message -> message.getText() != null && message.getText().startsWith(HINT_PREFIX));
String hint = notebook.generateHint(userId);
if (!hint.isBlank()) {
    messages.add(new SystemMessage(hint));
}
```

这就好比给面试官桌角摆了一块实时刷新的电子提词板：不管前面已经聊了十轮还是十五轮，模型每次组织下一个问题时，都能一眼看清“阶段 0 已完成、当前正在执行阶段 1 项目深挖、下一步待办是什么”，从架构根源上杜绝了跳步、漏项与重复寒暄。

```mermaid
flowchart TD
    START["解析 /interview 1024"] --> LOAD["加载正式库岗位要求 + 工作区 user.md"]
    LOAD --> INIT["创建 4 阶段专属计划并置 Stage 0 为 IN_PROGRESS"]
    INIT --> FILE["原子移动写入 users/{userId}/plan-notebook.json"]
    FILE --> MW["推理前置中间件每轮注入 plan-notebook-hint 进度标签"]
    MW --> ASK["面试官严格围绕唯一活跃阶段单点发问"]
```

【截图：四阶段面试计划初始化与推理中间件动态注入架构图；风格：three-layer；截图目标：展示岗位要求与个人简历融合生成四阶段计划、原子落盘及每轮推理前注入系统提示的三层协作机制；关键词：单活子任务不变量、原子文件落盘、推理前置动态提示】

**用持久化计划状态机管住对话节奏，大模型才能摆脱聊哪算哪的散漫习气，展现出资深技术面试官的章法。**

## 03、回答深度判定算法与有限次追问探底机制

阶段框架搭好了，接下来最考验面试官功力的就是“什么时候该继续追问、什么时候该放他过关进入下一阶段”。如果候选人只回了一句“我用过 Redis 分布式锁”，你就草草结束技术原理阶段跳去问项目，那这场模拟面试就成了走过场；反过来，如果候选人确实没接触过某块冷门底层细节，面试官抓着不放连问八次，又会把候选人心态问崩、拖死整场面试。

我们在面试状态服务的推进方法里，设计了一套“确定性深度评估 + 单阶段最多两次追问（`MAX_FOLLOW_UPS_PER_STAGE = 2`）”的节拍控制器。每当候选人给出回答，面试官调用阶段评估与推进工具时，后端会结合模型给出的深度评分以及确定性的文本特征启发式规则来联合把关：

```java
// agents/mock-interview-agent/.../MockInterviewStateService.java
static boolean isAnswerSufficientlyDeep(String candidateAnswer, Integer callerDepthScore) {
    if (callerDepthScore != null) return callerDepthScore >= 65;
    if (candidateAnswer == null || candidateAnswer.isBlank()) return false;
    String trimmed = candidateAnswer.trim();
    if (SHALLOW_EVASIVE_PATTERN.matcher(trimmed).matches()) return false;
    return trimmed.length() >= 28 && (trimmed.length() >= 65 || DEPTH_CUE_PATTERN.matcher(trimmed).find());
}
```

看看这套判定标准有多实在：如果候选人回的是“不知道、忘了、只会用、跳过”这类敷衍逃避词，或者寥寥十几个字蜻蜓点水，判定结果一律为深度不足；只有当回答达到一定篇幅，并且触及了“原理、底层、数据结构、锁、事务、索引、幂等、降级、耗时、QPS、取舍”等硬核技术机理信号词（或者深度评分达到 `65` 分及以上），才算稳稳接住了这一问。

一旦判定回答深度不足，且当前阶段的追问次数还没满 `2` 次，状态机就会递增追问计数，故意让当前子任务继续停留在 `IN_PROGRESS` 状态，并给大模型返回明确的追问战术指导——“候选人回答深度不足（当前阶段第 1/2 次追问），保持阶段不变，请围绕底层机理、边界条件或量化指标继续深挖”。而当候选人答出了深度，或者已经在同一阶段追问满 `2` 次探明了能力边界时，状态机就会严格按照“先把当前阶段置为 `DONE`、再把下一阶段置为 `IN_PROGRESS`”的两步顺序平稳推进：

```java
// agents/mock-interview-agent/.../MockInterviewStateService.java
Plan afterDone = planNotebook.updateSubtask(userId, currentIdx, SubTaskState.DONE, doneNote);
ctx.currentStageFollowUps = 0;
int nextIdx = currentIdx + 1;
if (nextIdx < afterDone.subtasks().size()) {
    Plan afterNext = planNotebook.updateSubtask(userId, nextIdx, SubTaskState.IN_PROGRESS, null);
    // ...
}
```

留意这几行代码对前面那条单活约束的呼应：假如图省事先把 `nextIdx` 改成 `IN_PROGRESS` 再去关掉 `currentIdx`，计划笔记当场就会抛出非法状态异常！先收尾当前阶段并写下阶段评语（如“回答覆盖核心机制与实现细节”或“已完成多轮追问探底，记录暴露短板”），再点亮下一阶段，整个状态流转干净利落。

```mermaid
stateDiagram-v2
    [*] --> Stage0: 初始化 (技术原理 IN_PROGRESS)
    Stage0 --> Stage0: 回答过浅且追问未满 2 次 (继续深挖)
    Stage0 --> Stage1: 回答充分 或 追问满 2 次 (Stage0 DONE -> 项目深挖)
    Stage1 --> Stage1: 缺少量化指标/边界取舍且追问未满 2 次
    Stage1 --> Stage2: 推进下一阶段 (Stage1 DONE -> 场景设计)
    Stage2 --> Stage2: 架构方案单薄且追问未满 2 次
    Stage2 --> Stage3: 推进收尾阶段 (Stage2 DONE -> 综合面评)
    Stage3 --> [*]: 生成四维评分卡并记录薄弱点 (全部 DONE)
```

【截图：回答深度判定与最多两次追问状态流转图；风格：whiteboard；截图目标：呈现单阶段内基于深度规则停留追问或满两次后有序切换至下一阶段的状态跃迁规则；关键词：深度信号词识别、最多两次追问上限、先关后开有序跃迁】

【截图：模拟面试多轮深挖追问工作台对话实录；风格：skill-card；截图目标：展示候选人首次回答简略触发追问、二次补充锁竞争与耗时指标后成功进入场景设计阶段的真实交互；关键词：单次单问纪律、追问探底、实时进度展示】

**好面试官既不放过背书式的表面回答，也不在盲区上无休止死磕，两轮有梯度的追问刚好测出候选人的真实水位。**

## 04、四维加权评分卡与薄弱点长期情景记忆落盘

当面试推进到阶段 `3`（综合面评）时，面试官会调用收尾面评工具，为整场实战画上句号。这一步绝不是随便说两句鼓励的话就散场，而是一次结构化的复盘清算与跨会话记忆存储。

面评服务首先会巡检计划笔记里所有尚未结项的子任务，将它们逐一收拢标记为 `DONE`；接着将候选人在四个维度的单项表现（均裁剪规整到 `0~100` 区间）按照后端研发岗的考察侧重计算出综合总评得分——技术原理占 `30%`、项目深挖占 `30%`、复杂场景设计占 `25%`、逻辑表达条理占 `15%`：

```java
// agents/mock-interview-agent/.../MockInterviewStateService.java
int pScore = clampScore(principleScore);
int projScore = clampScore(projectDepthScore);
int scenScore = clampScore(scenarioDesignScore);
int commScore = clampScore(communicationScore);
int overall = (int) Math.round(pScore * 0.30 + projScore * 0.30 + scenScore * 0.25 + commScore * 0.15);
```

倘若大模型传入的薄弱项列表为空，规整方法还会根据低于 `75` 分的单项自动兜底生成短板提示（例如场景设计低于 `75` 分时自动补入容量估算、缓存一致性与限流降级短板），确保面评卡言之有物。

紧接着就是求职派多智能体协同最精彩的一笔：面评服务不会让这些暴露出来的知识盲区湮灭在当次聊天记录里，而是调用薄弱点记忆持久化器，将每一条短板封装为类别等于 `weakness` 的情景事实条目，忽略大小写去重并保留最近 `60` 条上限后，以兼容核心情景记忆组件的数据格式写入 `workspace/users/{userId}/episodic-memory.yaml`：

```java
// agents/mock-interview-agent/.../InterviewWeaknessMemoryRecorder.java
boolean duplicate = merged.stream().anyMatch(f ->
        CATEGORY_WEAKNESS.equals(f.category()) && f.content().equalsIgnoreCase(content));
if (!duplicate) {
    EpisodicFact fact = EpisodicFact.of(CATEGORY_WEAKNESS, content, sourceId);
    merged.add(fact);
    added.add(fact);
}
```

为什么要特意写成 `category = "weakness"` 并与核心层的文件系统情景记忆共享同一个 `episodic-memory.yaml` 呢？还记得架构篇讲过的查询感知上下文预算顾问吗？当这位同学三天后重新打开求职派，无论是开启第二场模拟面试，还是向学习规划助手咨询“我这周该重点复习哪块源码”，上下文顾问都会按相关性从 `episodic-memory.yaml` 里优先召回他上次卡壳的 `weakness` 记录（比如“对 AQS 独占锁唤醒队列边界理解模糊”或“高并发库存扣减缺少幂等兜底方案”）。智能体不再是每次见面都像初次认识的陌生人，而是牢牢记住了你的历史痛点、陪着你一场比一场面得更好的私人教练。

```mermaid
flowchart LR
    END["进入阶段 3 综合面评"] --> CLOSE["收拢计划笔记全部子任务为 DONE"]
    CLOSE --> CARD["按 30/30/25/15 权重生成四维评分卡"]
    CARD --> REC["去重封装 category=weakness 情景事实 (上限60条)"]
    REC --> YAML["持久化至 users/{userId}/episodic-memory.yaml"]
    YAML --> NEXT["后续会话由上下文预算顾问按需召回针对性复盘"]
```

【截图：模拟面试四维综合评分卡与情景记忆文件落盘实拍；风格：data-board；截图目标：同时展示前端渲染的四维得分面评卡片与后端工作区生成的weakness分类情景记忆条目；关键词：四维加权总评、weakness分类标签、跨会话记忆召回】

**一场模拟面试的终点不是打出那个分数，而是把暴露出来的每一处短板变成下一次专项突击的路标。**

## ending

把 `mock-interview-agent` 与 `plan-notebook` 拆解到这里，相信大家能体会到“状态化业务智能体”与“套壳提示词陪聊”之间的代差了。

【状态化模拟面试官的核心秘诀在于“外部状态机控节奏、长效记忆存短板”：靠双通道权限守卫立住 VIP 商业边界，靠原子落盘的单活计划笔记锁死四阶段考察次序与最多两次追问节拍，再将面评暴露的知识盲区以 `weakness` 标签写入长期情景记忆供后续会话精准召回。】

面试官如果在二面聊到你的 AI 项目，问你“多轮复杂任务怎么防止大模型忘记步骤、不同智能体之间怎么共享用户的历史薄弱点”，你把单活子任务不变量、推理前置系统提示注入、回答深度双轨判定以及 `episodic-memory.yaml` 跨会话联动讲出来，从并发文件原子落盘细节一直谈到跨会话记忆架构层次，拿高分顺理成章。我们下期见。

### 如何把求职派写到简历上？

**项目名称**：JobClaw（求职派）多租户求职智能体平台

**项目简介**：基于 Java 21、Spring Boot 4、Spring AI 与 LangGraph4J 构建的多渠道求职辅助平台，覆盖多端 IM 接入、职位混合检索、人岗四维差距诊断、VIP 状态化模拟面试及个人投递看板管理。

**核心技术栈**：Java 21、Spring Boot 4、Spring AI、Apache Lucene 9、YAML/JSON 持久化、H2/MySQL。

**核心职责与量化成果**：

- 修复智能体商业化会员权限门禁，统一完善 VIP 角色判定契约并在快捷指令处理器与自然语言消息路由器双入口落地鉴权拦截，阻断非会员旁路越权调用。
- 设计基于外部持久化计划笔记的四阶段状态化面试引擎，融合正式职位结构化要求与用户画像动态拆解“技术原理、项目深挖、场景设计、综合面评”子任务，利用租户锁与临时文件原子移动保障并发读写安全。
- 落地单活子任务状态不变量与推理前置提示注入中间件，在每轮模型推理前动态挂载实时进度标签，解决长对话多轮问答中的跳步、漏项与节奏失控痛点。
- 构建回答深度双轨评估与有限次追问控制器，结合机理信号词正则与深度分值实施单阶段最多 2 次追问探底，严格按“先结项后激活”顺序推进阶段切换。
- 实现四维加权综合面评卡（30%/30%/25%/15%）与薄弱点情景记忆联动机制，将面试暴露短板以 `weakness` 分类去重写入用户情景记忆库（上限 60 条），支撑跨会话定向复盘召回。
