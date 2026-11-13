---
title: 基于JobRunr的多租户持久化任务调度与命名隔离实战
shortTitle: 09-多租户持久化任务调度与命名隔离
description: 深度复盘多租户同名周期任务互相覆盖、无检索工具凭空编造岗位与单通道推送丢失三大生产问题，详解JobRunr命名隔离、职位库增量核验注入与多通道自动回退方案。
keywords:
  - JobRunr
  - 多租户隔离
  - 定时任务调度
  - 幻觉治理
  - 求职派
tag:
  - Agent
category:
  - AI
author: 沉默王二
date: 2026-11-13
---

大家好，我是二哥呀。

在求职场景里，候选人很少有精力一天二十四小时盯着网页工作台刷岗位，大家最刚需的诉求往往是一句自然语言指令：“每天早上九点帮我看看有没有新增的杭州 Java 校招岗，有的话发飞书提醒我”，或者“半小时后提醒我准备字节跳动一面”。这要求运行时内核具备把一句口头交代转化成跨天、跨重启持久存活的后台调度能力，等时间一到再主动敲响用户的即时通讯工具。

听上去好像只要给大模型挂个定时工具就能交差，但我们在把求职派推向多租户真实环境时，连着撞上了三个让人哭笑不得的生产大坑：第一个坑是用户甲刚设好每天早九点的秋招早报，用户乙紧跟着设了一个晚八点的春招推送，结果第二天早上用户甲的早报人间蒸发了；第二个坑是后台定时点一到，任务执行器手里没挂职位检索工具，大模型为了显得自己很敬业，居然满嘴跑火车编出了“今日新增 3 个大厂核心岗”外加三条打不开的假链接；第三个坑是用户配置的首选网页通道恰好关掉了浏览器，通知发送失败后没有任何备选退路，整条提醒石沉大海。

这一篇我们就扎进 `core` 模块的任务调度与工具包，把这三个真实线上隐患的病根刨出来，手把手拆解多租户命名空间隔离、真实职位库增量核验注入、状态机重试回滚以及跨通道高可用回退的完整落地细节。

系好安全带，我们粗粗发～

## 01、为什么动态订阅不能靠内存定时器，还要设计双层持久化？

刚开始做智能体后台任务时，不少同学第一反应是想起 Spring 自带的定时注解或者线程池延时队列。但稍微推敲一下就会发现此路不通：注解写死在代码编译期，没法按成百上千个租户各自不同的 Cron 表达式动态增删；而内存延时队列一旦遇到应用发版重启，所有待执行的面试提醒和每日订阅全军覆没。

求职派为此引入了持久化作业调度框架 JobRunr，并搭配本地租户工作空间构建了“数据库作业队列 + Markdown 任务档案”双层存储架构。当用户在对话里下达定时指令时，任务管理智能体通过工具方法创建任务：一方面由 JobRunr 将执行计划持久化到关系型数据库的作业表中，负责精准卡点唤醒与失败重试；另一方面由文件系统仓储在 `workspace/tasks/{用户编号}/` 下按日期目录或 `recurring/` 子目录落盘一份带 YAML 头信息的 Markdown 档案，完整记录任务编号、所属租户、状态流转与最终反馈正文。

```mermaid
flowchart TD
    A["用户发送自然语言定时指令"] --> B["任务工具从 ToolContext 提取真实租户ID"]
    B --> C["换算 delaySeconds 相对秒数防时区幻觉"]
    C --> D["任务管理器落盘租户 Markdown 任务档案"]
    C --> E["JobRunr 写入持久化调度表排队"]
    E -->|"到达触发时刻"| F["后台执行处理器唤醒并回写执行状态"]
```

我去 `core` 模块的任务工具类里看了一眼参数设计，里面藏着两个专门防大模型犯浑的精巧细节：

```java
public String scheduleTask(Long delaySeconds, String name, String description, ToolContext toolContext) {
    String jobClawUserId = (String) toolContext.getContext().get("jobClawUserId");
    LocalDateTime executionTime = LocalDateTime.now().plusSeconds(delaySeconds);
    this.taskManager.schedule(executionTime, name, description, jobClawUserId);
    return String.format("Task '%s' has been scheduled to execute in %d seconds.", name, delaySeconds);
}
```

第一个细节是租户身份的来源：工具方法压根没让大模型在 JSON 参数里传用户编号，而是强制从服务端安全注入的 `ToolContext` 上下文里读取 `jobClawUserId`。这意味着哪怕有人通过恶意提示词诱导模型传入别人的账号编号，也绝无可能替他人创建或删除定时任务。第二个细节是时间参数的形态：如果让大模型自己推算绝对日期字符串（比如 `2026-11-13T17:30:00`），模型经常算错当前星期几或者搞混时区；改成让模型输出相对当前的延迟秒数 `delaySeconds`（比如十分钟就是 `600`），再由 Java 服务端基于系统时钟做加法，时间换算准确率瞬间拉满。

【截图：JobRunr与租户Markdown双层任务持久化架构图；风格：whiteboard；截图目标：展示ToolContext服务端取租户ID、相对秒数换算与双层存储协同机制；关键词：ToolContext防伪造、相对秒数防幻觉、双层持久化】

**服务端上下文强取租户身份保安全，相对秒数换算交给系统时钟保准确，这是设计大模型调度工具的两条基本功。**

## 02、用户乙建了个同名早报，怎么就把用户甲的定时任务顶掉了？

搭好了调度底座，第一个生产大坑很快就浮出了水面。我们在跑多用户并发验收测试时发现：大模型在给任务起英文标识名时命名习惯高度集中，只要用户说“每天推岗位”，十有八九都会起名叫 `daily-job-push` 或者 `morning-subscribe`。

在早期代码里，研发同学调用 JobRunr 的周期调度接口时，顺手把任务英文名 `name` 当作全局周期作业编号传了进去。殊不知在 JobRunr 的存储表设计里，周期作业编号是全局唯一主键——当相同的编号第二次注册时，框架默认行为是“更新覆盖已有周期作业的 Cron 时间与执行参数”！于是荒诞的一幕发生了：1001 号用户刚注册好每天早 9 点的 `daily-job-push`，2002 号用户紧接着创建一个晚 8 点的同名任务，JobRunr 二话不说把全局那条 `daily-job-push` 改成了晚 8 点且指向 2002 号用户的档案，1001 号用户的早报当场被静默抹除。

```mermaid
sequenceDiagram
    participant U1 as "租户 1001"
    participant U2 as "租户 2002"
    participant M as "持久化任务管理器"
    participant J as "JobRunr 持久化存储"
    U1->>M: 创建周期任务 daily-push (早9点)
    M->>J: 注册命名空间主键 1001:daily-push
    U2->>M: 创建同名任务 daily-push (晚8点)
    M->>J: 注册命名空间主键 2002:daily-push
    Note over J: 两条周期作业物理隔离，互不覆写
    U1->>M: 删除自身任务 daily-push
    M->>J: 仅销毁 1001:daily-push 及待触发实例
```

找到病根后，我们在任务管理器里引入了严格的租户前缀命名空间隔离策略：

```java
public static String buildRecurringJobId(String jobClawUserId, String taskName) {
    String safeUser = (jobClawUserId == null || jobClawUserId.isBlank()) ? "default" : jobClawUserId.trim();
    return safeUser + ":" + taskName;
}
```

每次向 JobRunr 注册周期任务时，统一使用 `租户编号:任务名称`（例如 `1001:daily-push` 与 `2002:daily-push`）作为底层调度主键，而面向用户展示和单租户目录检索时依然保留清爽的短名称。

光隔离注册还不够，删除周期任务时还有一个容易遗漏的尾巴。在 JobRunr 中，删除周期任务定义并不会自动撤回已经提前预排进待触发队列（`SCHEDULED` 状态）里的下一次单点实例。如果不做连带清理，用户明明已经退订了早报，第二天早上还是会收到最后一次“诈尸推送”。因此我们在删除逻辑里同步扫描了存储提供者的待调度队列：

```java
String recurringJobId = buildRecurringJobId(jobClawUserId, recurringTask.getName());
jobScheduler.deleteRecurringJob(recurringJobId);
storageProvider.getJobList(StateName.SCHEDULED, Paging.AmountBasedList.ascOnUpdatedAt(1000)).stream()
        .filter(j -> j.getRecurringJobId().map(recurringJobId::equals).orElse(false))
        .map(Job::getId).findFirst().ifPresent(jobScheduler::delete);
```

这样一来，无论是创建同名订阅还是中途退订，每个租户的调度生命周期都被严严实实关在自己的命名空间笼子里，再也不会互相踩脚。

【截图：多租户周期任务命名空间隔离与退订清理对比卡片；风格：skill-card；截图目标：展示租户前缀拼接防止同名Cron覆写以及连带清理SCHEDULED待执行实例；关键词：租户命名空间、防同名覆写、预排实例清理】

**凡是共享底层调度表的全局唯一键，都必须拼上租户标识前缀做命名隔离，并在退订时一并清空预排队列里的残余实例。**

## 03、没有检索工具的后台执行器，为什么会凭空捏造假岗位？

堵住了跨租户覆盖漏洞，第二个更隐蔽的坑紧接着在订阅推送内容上爆了出来。有位内测同学订了“每日深圳后端实习上新推送”，当时测试库里一整天压根没入库任何深圳岗位，结果第二天一早他收到了推送：“早上好！今天为您检索到 3 个深圳 Java 实习新机会，分别是某鹅厂支付部门、某大厂云原生团队……”点开附带的投递网址一看，清一色全是 404 死链。

我去翻了旧版任务执行处理器的源码，当场就破案了。原来后台定时任务触发时，执行处理器为了结构化拿到任务新状态和通知正文，调用的是轻量级无工具大模型接口，仅仅把任务标题“每日深圳后端实习推送”塞进了提示词！大模型既没有挂载职位库查询插件，上下文里也没有半条真实数据库记录，面对“请执行该推送任务”的指令，它只能靠预训练记忆硬着头皮编造出一份看似像模像样的岗位清单。

```mermaid
flowchart LR
    A["后台任务到达触发点"] --> B{"识别为岗位订阅/推荐类任务?"}
    B -->|"否 (纯面试日程提醒)"| E["组装标准提醒提示词"]
    B -->|"是"| C["调用职位检索服务拉取最多5条真实增量岗"]
    C --> D["真实岗位写入上下文 + 登记输出护栏白名单"]
    D --> E
    E --> F["大模型基于真实事实生成推送或诚实告知0新增"]
```

为了根治这种脱离事实的盲目编造，我们在任务执行处理器里补齐了前置真实职位库核验注入机制。每当检测到任务名称或描述包含“岗、职位、校招、社招、实习、秋招、春招、订阅、推荐”等求职领域关键词时，处理器先在 Java 侧调起职位检索服务查询最多 5 条真实匹配岗位（优先查增量上新，无增量时回退常规推荐），再将核验结果拼入提示词：

```java
List<OcJobInfo> jobs = fetchMatchedJobs(req, queryText);
if (jobs.isEmpty()) {
    return "\n## 【职位库真实检索结果】\n当前职位库中暂无符合该订阅条件的新增岗位（共 0 条）。"
            + "请如实告知用户暂无新增匹配岗位，切勿编造任何岗位名称或链接。\n";
}
```

如果查到了真实岗位，代码在把公司、岗位、城市和投递链接逐行格式化进提示词的同时，还会多做一步关键动作：

```java
for (OcJobInfo job : jobs) {
    GuardrailContext.recordAllowedJob(job.getId(), job.getRelatedLink());
    sb.append(idx++).append(". 公司: ").append(nullSafe(job.getCompanyName()))
            .append(" | 岗位: ").append(nullSafe(job.getPosition()))
            .append(" | 投递链接: ").append(nullSafe(job.getRelatedLink())).append("\n");
}
```

注意看第一行那个护栏上下文白名单登记！求职派在输出端配有一道防死链安全护栏，任何未经检索源登记过的野生网址都会被当场拦截替换。这里把真实查出来的岗位编号和投递链接同步注册进当前线程的白名单后，真链接一路绿灯放行，而大模型万一还敢自由发挥塞一条野生链接，就会被输出护栏精准掐灭。职位库没新岗时诚实说“今日 0 新增”，有新岗时条条可溯源，订阅早报的可信度这才立住了脚。

【截图：后台任务前置职位库增量核验与护栏白名单联动看板；风格：data-board；截图目标：证明无匹配岗位时诚实返回0条、有岗位时真实链接通过护栏校验；关键词：增量职位核验、零结果诚实告知、护栏白名单登记】

**永远不要指望没有挂载数据源的大模型在后台凭空变出事实，先由服务端查实数据注入上下文并联动输出护栏，才能杜绝假岗位死链。**

## 04、任务中途超时报错，为什么不回滚状态就会废掉自动重试？

把任务执行逻辑跑起来之后，分布式与异步调度里还有一个经典的幂等与重试陷阱值得单独拎出来聊。求职派给后台执行入口打上了 `@Job(name = "%0", retries = 3)` 注解，意味着一旦遇到大模型接口偶发超时或网络闪断，JobRunr 会按照指数退避策略自动帮我们重试最多 3 次。

但与此同时，为了防止同一个待办任务被并发重复消费，执行方法一进门就做了一道严厉的状态前置断言：只有状态处于待办（`todo`）的任务才允许往下跑，并当场把磁盘上的任务状态改成执行中（`in_progress`）。问题来了：假如第一次执行到一半调用大模型超时抛了异常，此时磁盘文件里的状态已经变成了 `in_progress`；几秒钟后 JobRunr 发起第一次自动重试，刚进方法头一查状态不是 `todo`，立刻抛出非法状态异常，3 次宝贵的重试机会全部撞死在自家门禁上！

```java
Task inProgress = taskRepository.save(task.withStatus(Task.Status.in_progress));
try {
    var result = llmCaller.call(taskConv, new Prompt(formatTaskForAgent(inProgress)), TaskResult.class);
    taskRepository.save(inProgress.withStatus(result.newStatus()).withFeedback(result.feedback()));
    notifyUser(task, result);
} catch (Exception e) {
    taskRepository.save(inProgress.withStatus(Task.Status.todo)); throw e;
}
```

看看上面这段不到十行的代码是怎么化解矛盾的：正常跑通时，任务状态按照模型判断落盘为已完成（`completed`）或等待人工补充（`awaiting_human_input`）；一旦中途捕获任何异常，先在 `catch` 块里把磁盘档案的状态退回 `todo`，然后再把异常原样往上抛给 JobRunr 触发重试调度，最后在 `finally` 里清空护栏线程变量。如此一来，前脚防住了并发重入，后脚又给失败重试铺平了跑道。

```mermaid
stateDiagram-v2
    [*] --> todo: 任务创建落盘
    todo --> in_progress: 抢占执行锁通过前置校验
    in_progress --> completed: 执行成功且主动通知送达
    in_progress --> awaiting_human_input: 需用户补充确认信息
    in_progress --> todo: 捕获网络/模型异常回滚状态等待重试
```

【截图：持久化任务状态机流转与异常回滚重试检查表；风格：checklist-card；截图目标：展示todo与in_progress前置互斥保护及异常回退todo保障3次自动重试生效；关键词：状态前置断言、异常状态回退、指数退避重试】

**互斥状态锁与框架自动重试天生存在张力，必须在异常捕获分支把状态显式退回初始态，重试机制才不会形同虚设。**

## 05、首选推送通道离线或报错时，怎么自动回退到备用在线通道？

任务顺利跑出结果了，最后一公里是把消息推到用户眼前。在多渠道接入架构下，一个用户白天可能在公司开着网页端 WebSocket，下班路上只看微信公众号或飞书机器人。如果通知逻辑死认某一个固定渠道，一旦网页关掉或者外部 Webhook 偶发返回 500 错误，后台辛辛苦苦算出来的早报就白跑了一趟。

为此，我们在通知方法里设计了一套“用户偏好优先 + 在线心跳兜底”的有序候选通道链。代码利用保持插入顺序的集合（`LinkedHashSet`），先把用户在个人偏好里显式排列的通知渠道放进队列头部，紧接着把渠道注册表里当前维持着活跃心跳的在线通道追加在队尾去重：

```java
for (String channel : candidateChannels) {
    try {
        if (channelEventPublisher.publishProactiveMessage("TRSP_" + task.getId(), userId, channel, result.feedback())) return;
    } catch (Exception e) {
        LOGGER.warn("Channel '{}' failed to notify user '{}', trying backup channel", channel, userId);
    }
}
```

遍历发送时，每个通道都被包在独立的异常隔离块里。假设用户的首选通道是网页端 WebSocket，但此刻他合上了笔记本电脑，发送器返回 `false`；循环毫不停顿立刻尝试队列里的第二个候选通道（比如飞书或钉钉），一旦某条通道确认投递成功（返回 `true`）便当场收工返回，避免在多个软件上重复轰炸用户。

```mermaid
flowchart TD
    A["生成任务反馈正文"] --> B["读取用户偏好配置的首选渠道列表"]
    B --> C["追加渠道注册表当前在线心跳通道并保序去重"]
    C --> D["按序遍历候选通道发布主动消息"]
    D --> E{"当前通道投递成功?"}
    E -->|"返回 true"| F["投递完成立即终止遍历"]
    E -->|"返回 false 或抛异常"| G["记录告警日志并自动尝试下一备用通道"]
```

【截图：多通道有序拼接与主通道失败自动回退泳道图；风格：swimlane；截图目标：展示用户偏好渠道与活跃心跳通道合并去重及逐通道异常隔离回退过程；关键词：保序去重队列、单通道异常隔离、备用通道自动回退】

**把用户主观偏好排在前面，把实时在线心跳垫在后面，再用逐通道异常隔离串联起来，主动推送的送达率就有了双保险。**

## ending

复盘完这一整套后台任务调度体系，你会发现把一个单机能跑的定时 Demo 改造成抗住多租户并发的生产级模块，每一步都在跟隐蔽的状态冲突和模型幻觉过招。

【求职派基于 JobRunr 与租户 Markdown 档案构建双层持久化调度，通过“租户编号:任务名”命名空间消除跨租户同名 Cron 覆写，利用前置职位库增量检索与输出护栏白名单根治无工具编造假岗位问题，并借助异常状态回退与多通道有序回退保障了任务重试与消息触达的高可用。】

以后面试官问你“后台异步智能体任务怎么保证多租户隔离、不胡编乱造且消息必达”，把命名空间主键、前置事实注入和备用通道回退这三板斧按顺序讲出来，绝对能让对方眼前一亮。

加油吧，兄弟姐妹们。

### 如何把求职派写到简历上？

**项目名称**：JobClaw（求职派）多智能体求职自动化平台

**项目简介**：基于 Spring AI 与 LangGraph4J 构建的 OpenClaw 风格多智能体协同求职平台，统一适配多 IM 渠道入口，提供个性化岗位推荐、人岗匹配诊断与状态化模拟面试服务。

**核心技术栈**：Java 21、Spring Boot 4、Spring AI、JobRunr、H2/MySQL、Markdown/YAML。

**核心职责**：
- 基于 JobRunr 与本地文件系统构建双层持久化任务调度引擎，通过服务端工具上下文强制提取租户身份并采用相对延迟秒数换算，消除跨租户参数伪造与大模型时区推算偏差。
- 实施“租户标识:任务名称”组合主键命名空间隔离策略，修复多租户创建同名周期订阅时的 Cron 互相覆写缺陷，并在退订时同步清理预排队列中的待触发实例。
- 在后台任务执行器中引入前置职位库增量检索核验与输出安全护栏白名单联动机制，解决无检索工具场景下大模型凭空编造岗位数量与 404 投递死链问题。
- 重构任务执行状态机与异常回滚逻辑，在前置状态互斥防重入基础上捕获执行异常并回退待办状态，确保 JobRunr 指数退避自动重试机制可靠生效。
- 设计融合用户偏好渠道与实时在线心跳通道的保序去重通知队列，通过单通道异常隔离实现首选 IM 通道断联或报错时向备用在线通道自动回退。
