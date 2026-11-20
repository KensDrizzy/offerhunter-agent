---
title: 03、求职派生产环境部署手册（MySQL+可选Redis+Playwright容器化）
date: 2026-11-13
categories:
  - Java
  - SpringBoot
  - DevOps
tags:
  - 求职派
  - JobClaw
  - 容器化部署
author: 沉默王二
---

大家好，我是二哥呀。

在本地电脑上把求职派跑通，只是万里长征走完了第一步。要把一套集成了流式大模型对话、无头浏览器网页抓取、微信扫码登录、微信支付回调以及外部 MCP 协议服务的商业化应用搬上云服务器，生产环境有太多暗礁等着你：为什么本地好端端的岗位采集，一放到 Linux 容器里就报找不到浏览器动态链接库，截出来的网页快照全是方块乱码？为什么套了一层 Nginx 反向代理之后，扫码登录状态推不过来，连流式对话也变成等十几秒才一次性蹦出整段话？

这些线上踩坑经历，靠猜配置是猜不出来的。求职派在设计生产交付方案时，既保留了单机低成本起步的克制——单台 2 核 4G 云主机配一个 MySQL 8 实例就能稳定对外服务，又预留了面向多实例水平扩容的可选 Redis 扩展接口与容器化浏览器镜像构建方案。今天这篇部署手册，二哥就带你从 `-Pprod` 前后端合流打包出发，把 Playwright 容器化加固、数据库与可选缓存配置、多渠道公网回调以及 Nginx 长连接保活逐一落地。系好安全带，我们粗粗发～

## 01、前后端静态产物合流与 -Pprod 生产包构建

求职派在线上交付时采用“前端静态导出内嵌 + 单一可执行 Jar 包”的紧凑形态，无需在生产服务器上额外维护一套 Node.js 进程管理器。在执行后端打包之前，如果改动过 `ui-react/` 下的前端工作台源码，需要先在构建机上生成最新静态资源并同步至后端的静态资源目录：

```bash
cd ui-react
pnpm install --frozen-lockfile
pnpm run deploy
```

这里的 `deploy` 脚本会自动触发 Next.js 静态编译，清空旧产物并将 `out/` 目录下的 HTML、JS 分片及样式表拷贝进 `app/src/main/resources/static/`。回到仓库根目录后，显式指定 `-Pprod` 环境参数执行全模块编译打包：

```bash
./mvnw clean package -Pprod -DskipTests
```

构建完成后，`app/target/` 目录下会生成包含全部 22 个子模块代码、Liquibase 生产迁移账本以及前端工作台静态文件的可执行 Jar 包。这里二哥要专门提醒一个容易踩坑的细节：仓库根目录下留存的旧版 `launch.sh` 脚本里曾写有 `JAVA_HOME=/usr/lib/jvm/java-17` 的历史环境变量，而当前 V3 主干字节码已经升级至 Java 21 基线。因此在生产宿主机或自建启动脚本中，务必将运行时指向 **JDK 21**，并显式挂载外部持久化工作区目录：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export AGENT_WORKSPACE=/data/jobclaw/workspace/
nohup $JAVA_HOME/bin/java -Xms1g -Xmx2g -XX:+UseZGC \
  -jar app/target/app-0.0.1-SNAPSHOT.jar --spring.profiles.active=prod > jobclaw.log 2>&1 &
```

上面这段启动命令通过 `UseZGC` 低延迟垃圾回收器降低了多路 SSE 流式推送时的停顿毛刺，同时把 `AGENT_WORKSPACE` 指向宿主机独立数据盘 `/data/jobclaw/workspace/`，确保每次重新发版替换 Jar 包时，用户的三层画像 Markdown 文件和历史会话记录不会随旧工作目录被误删。

```mermaid
flowchart LR
    Front["ui-react 执行 pnpm run deploy"] --> Static["写入 app/src/main/resources/static"]
    Static --> MvnProd["根目录 ./mvnw clean package -Pprod"]
    MvnProd --> FatJar["生成 app 可执行 Jar 产物"]
    FatJar --> Jdk21["JDK 21 + ZGC 挂载持久化工作区启动"]
```

【截图：前后端合流构建与生产Jar启动流水线；风格：checklist-card；截图目标：展示Next.js静态导出合流、Maven-Pprod打包、JDK21修正及持久化工作区挂载四个关键发布环节；关键词：-Pprod、静态合流、JDK 21、UseZGC】

## 02、Playwright 1.52 无头浏览器容器化与安全防护

如果求职派只调大模型聊天接口，一个百兆出头的精简 JRE 镜像就够用了；但岗位抓取专家依赖 `plugins/playwright` 模块（版本 `1.52.0`）去动态渲染各大厂的 SPA 招聘官网。在没有图形界面的 Linux 生产容器里，首次运行 Playwright 经常遇到两类故障：一是缺少 `libnss3`、`libgbm1`、`libasound2` 等二十多个底层 C 运行库导致 Chromium 启动崩溃；二是容器内没有中文字体包，渲染出来的页面中文全变成了“豆腐块”方框。

解决这个问题的标准做法是在制作 Docker 镜像时，基于 Ubuntu Jammy 的 JDK 21 镜像通过 Playwright 官方 CLI 工具一次性装齐 Chromium 内核、系统级动态库依赖以及开源中文字体。核心 `Dockerfile` 构建阶段写法如下：

```dockerfile
FROM eclipse-temurin:21-jdk-jammy
RUN apt-get update && apt-get install -y fonts-noto-cjk curl && rm -rf /var/lib/apt/lists/*
WORKDIR /opt/jobclaw
COPY . .
RUN ./mvnw -Pprod -DskipTests package && ./mvnw exec:java -pl plugins/playwright \
    -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install --with-deps chromium"
```

如上方构建指令所示，`install --with-deps chromium` 会自动识别当前 Linux 发行版并补全 Chromium 所需的全部系统共享库，`fonts-noto-cjk` 则保证了中文招聘网页排版与截图正常显示。容器运行时建议在 `docker run` 或 Kubernetes Pod 声明中附加 `--ipc=host`（或将 `/dev/shm` 共享内存调大至 `1g`），防止复杂招聘门户脚本撑爆默认的 64MB 共享内存引发渲染进程闪退。

在公网生产环境开放浏览器抓取能力时，还必须防范服务端请求伪造（SSRF）风险。求职派的浏览器工具插件默认以 `headless=true` 无头模式运行，并在发起页面导航前对目标 URL 做了严格的协议与网段校验：仅放行 `http/https` 协议，主动解析主机地址并拦截 `127.0.0.1` 回环地址、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16` 等局域网私网段以及 `169.254.169.254` 云厂商元数据地址，防止恶意用户在提示词里诱导抓取代理探测宿主机内网资产。

```mermaid
flowchart TD
    BaseImg["eclipse-temurin:21-jdk-jammy 基础镜像"] --> Font["安装 fonts-noto-cjk 中文字体"]
    Font --> PwCli["Playwright CLI 安装 Chromium 与系统依赖"]
    PwCli --> Shm["运行时挂载 1GB /dev/shm 共享内存"]
    Shm --> SsrfGuard["导航前拦截内网网段与 169.254 云元数据"]
```

【截图：Playwright无头浏览器容器构建与SSRF安全边界；风格：three-layer；截图目标：呈现镜像层系统库与字体安装、容器层共享内存调优以及应用层私网与云元数据地址阻断三道防线；关键词：Playwright 1.52、chromium、/dev/shm、SSRF拦截】

## 03、MySQL 8 生产连接池调优与可选 Redis 高可用扩展

在数据存储层，生产环境通过 `app/src/main/resources-env/prod/application-dal.yaml` 对接高可用 MySQL 8.0 实例，并保持 `DATABASE_LIQUIBASE_ENABLED=true`。应用首次在新生产库启动时，会自动校验并按序执行包含配额账户、状态图检查点、人工审核队列与哈希令牌表在内的全部 Liquibase 变更集；后续滚动升级版本时，只有新增编号的变更集会被增量执行。生产环境务必通过宿主机环境变量或密钥管理服务注入数据库凭据：

```dotenv
DATABASE_HOST=rm-prod-mysql.internal
DATABASE_PORT=3306
DATABASE_SCHEMA=jobclaw_prod
DATABASE_USERNAME=jobclaw_app
DATABASE_PASSWORD=StrongProdPassword_2026
DATABASE_LIQUIBASE_ENABLED=true
```

不少球友会关心：“二哥，我只有一台轻量应用服务器，不想为了跑个项目再花钱买云 Redis，求职派能跑吗？”答案是肯定的。求职派在基础设施层遵循了面向接口的条件装配原则：无论是前置输入护栏里的用户级滑动窗口限流器、会话路由绑定状态，还是 MCP 接口的分钟级令牌计数桶，核心模块都定义了干净的扩展契约，并通过 `@ConditionalOnMissingBean` 提供了基于本地内存（Caffeine / Guava Cache）的默认实现。

```java
@Bean
@ConditionalOnMissingBean(RateLimiterSpi.class)
public RateLimiterSpi inMemoryRateLimiterSpi() {
    return new InMemorySlidingWindowRateLimiter();
}
```

正是得益于这层默认回退设计，单实例部署时无需安装 Redis 就能拥有完整的防刷限流与配额预占保护能力。而当你的用户规模增长、需要用两台以上应用节点挂在负载均衡后面做水平扩容时，只需引入分布式缓存模块并开启 `jobclaw.infra.redis.enabled=true` 配置，Spring 容器就会自动注入基于 Redis Lua 原子脚本的滑动窗口限流器与跨节点会话存储实现，避免多副本之间限流计数各自为政或对话上下文漂移。

```mermaid
flowchart LR
    Spi["限流与会话状态 SPI 契约"] --> Cond{"是否启用分布式 Redis?"}
    Cond -->|"默认单机模式"| Mem["Guava/Caffeine 进程内滑动窗口"]
    Cond -->|"多副本扩容开启 Redis"| RedisLua["Redis Lua 原子限流与共享会话状态"]
    Mem --> MySQL8["MySQL 8 乐观锁配额账本与检查点持久化"]
    RedisLua --> MySQL8
```

【截图：单机零Redis与多副本Redis高可用切换架构；风格：swimlane；截图目标：对比单机部署采用进程内缓存零外部依赖与多节点扩容挂载Redis共享限流会话两种部署拓扑；关键词：MySQL 8、@ConditionalOnMissingBean、可选Redis、水平扩容】

此外，生产运维记得配置两条定时备份策略：一条用 `mysqldump` 或云数据库自动快照每日备份 `jobclaw_prod` 库，另一条用 `rsync` 或对象存储同步工具增量备份 `/data/jobclaw/workspace/users/` 下的用户画像文档，确保关系型账本与文件型记忆双重可靠。

## 04、多渠道公网回调域名、微信支付 V3 与 MCP 安全配置

当服务要面向公网真实用户提供多渠道接入与会员充值时，回调域名和接口鉴权配置一点都不能马虎。首先在环境变量中将站点公网基准域名 `SITE_HOST` 设置为已完成备案并配置好 HTTPS 证书的正式域名（例如 `https://jobclaw.yourdomain.com`），这会影响登录二维码回调拼接及通知跳转链接。

在 IM 渠道侧，求职派的四种入口对公网网络的要求各有不同：内置网页工作台复用主域名；钉钉机器人推荐开启 Stream 长连接模式，由后端主动向钉钉网关建连拉取事件，即使部署在内网穿透环境也能收发消息；而微信公众号回调、微信 ClawBot 接入以及飞书事件订阅 Webhook，则要求你的公网 HTTPS 域名能在规定超时时间内完成签名校验响应。

在商业化变现与开放协议侧，微信支付 V3 要求将商户私钥文件（`apiclient_key.pem`）挂载在宿主机受控只读路径（切勿打进公开镜像），并在环境变量中配置商户号、证书序列号、APIv3 密钥以及必须为 HTTPS 的支付结果异步通知地址。与此同时，对外开放的 `/api/mcp` 与 `/api/sse` 端点在生产环境必须坚守 V3 安全基线，确认关闭旧版明文标识兼容开关：

```yaml
jobclaw:
  mcp:
    allow-legacy-wx-id: false
```

当 `allow-legacy-wx-id` 保持为 `false` 时，任何未携带 `Authorization: Bearer jc_mcp_xxx` 合法令牌或试图传旧版明文参数蹭接口的请求都会被权限拦截器当场拒绝，数据库仅比对令牌的 SHA-256 哈希摘要并执行每分钟调用频次限流，超限请求返回标准 HTTP `429 Too Many Requests` 状态码。

```mermaid
flowchart TD
    PublicHttps["公网 HTTPS 正式域名"] --> ChannelCb["飞书/微信事件回调与钉钉Stream"]
    PublicHttps --> WxPay["微信支付V3异步通知 (只读挂载商户证书)"]
    PublicHttps --> McpEndpoint["/api/mcp 与 /api/sse 外部协议入口"]
    McpEndpoint --> ShaAuth["强制校验 jc_mcp_ 令牌 SHA-256 与分钟级限流"]
```

【截图：生产环境多渠道回调与支付MCP安全矩阵；风格：skill-card；截图目标：汇总HTTPS域名下IM渠道回调、微信支付PEM证书只读挂载以及MCP接口禁用明文标识强制哈希鉴权的安全清单；关键词：HTTPS回调、微信支付V3、jc_mcp_令牌、HTTP 429】

## 05、Nginx 反向代理与 SSE、WebSocket 长连接保活实战

最后一关是线上部署最容易翻车的 Nginx 反向代理配置。求职派里同时跑着两类实时流式通信：一类是基于 Server-Sent Events（SSE）的单向事件流，包括网页微信扫码登录状态推送 `/api/wx/subscribe` 以及 MCP 服务端推送通道 `/api/sse`；另一类是基于 WebSocket 的全双工对话工作台通道 `/ws/`。

如果你照搬普通静态网站的 Nginx 模板反代后端 `8087` 端口，Nginx 默认会开启响应缓冲（`proxy_buffering on`），它会把后端一点点吐出来的流式 Token 先攒在自己的内存缓冲区里，等凑满一整块或者流结束了才一股脑发给浏览器，用户在前端看到的效果就是“半天没反应、突然蹦出一大坨”，扫码登录甚至会因为默认 60 秒读取超时频繁断连。

因此，针对 SSE 流式路径必须显式关闭缓冲与缓存，并拉长读取超时阈值：

```nginx
location ~ ^/(api/wx/subscribe|api/sse|api/mcp) {
    proxy_pass http://127.0.0.1:8087;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_buffering off;
    proxy_cache off;
    proxy_read_timeout 3600s;
}
```

而针对 `/ws/` 开头的网页工作台 WebSocket 实时会话通道，则必须配置协议升级请求头，让 HTTP 1.1 握手顺利切换为持久化的双向帧传输通道：

```nginx
location /ws/ {
    proxy_pass http://127.0.0.1:8087;
    proxy_http_version 1.1;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header X-Real-IP $remote_addr;
    proxy_read_timeout 3600s;
}
```

其余常规 REST 接口转发至 `http://127.0.0.1:8087` 的同时，注意将 `/actuator/**` 管理探针限制为仅允许宿主机本地 `127.0.0.1` 或内网监控网段访问，避免对外暴露内部健康细节。重载 Nginx（`nginx -t && nginx -s reload`）之后，在服务器本机执行 `curl -f http://127.0.0.1:8087/actuator/health` 确认返回 `UP`，再从外部浏览器验证 HTTPS 首页加载、扫码登录秒级跳转以及对话流逐字输出，整套生产上线交付就算圆满礼成了。

```mermaid
flowchart LR
    Client["公网浏览器与外部 MCP 客户端"] --> Nginx["Nginx 443 TLS 终端网关"]
    Nginx -->|"/api/wx/subscribe 与 /api/sse"| SseCfg["关闭 proxy_buffering + 3600s 超时"]
    Nginx -->|"/ws/ 实时对话"| WsCfg["注入 Upgrade 与 Connection 协议升级头"]
    Nginx -->|"限制公网访问 /actuator"| App8087["本地 127.0.0.1:8087 求职派容器"]
```

【截图：Nginx反向代理SSE与WebSocket长连接核心配置图；风格：whiteboard；截图目标：清晰标注SSE通道关闭proxy_buffering与WebSocket通道注入Upgrade请求头及内网隔离Actuator的网关路由规则；关键词：Nginx反代、proxy_buffering off、WebSocket Upgrade、长连接保活】

## ending

到这里，`02、工程篇` 的三篇硬核基建指南就全部收官了。从第一篇梳理 JDK 21 与 22 个 Maven 模块的清晰边界，到第二篇基于全环境同构的 MySQL 8 + Liquibase 跑通本地一键自动建库建表与七组变更集联调，再到本篇把 Playwright 无头浏览器装进容器、串联单机与可选 Redis 弹性架构并配好 Nginx 流式网关，你手里握着的已经是一套随时可以推向公网接收真实流量考验的 AI 应用工程骨架。

【AI 应用上生产拼到最后往往不是看谁调通了第一个聊天 Demo，而是看容器字体乱不乱、内网 SSRF 防没防住、流式反代卡不卡顿这些扎实的工程基本功。】

工程底座筑牢之后，接下来我们将正式迈入全专栏最核心的技术深水区——`04、SpringAI篇`，带你拆解 Spring AI 2.0 多供应商模型抽象、结构化防截断提取、同步流式双拦截器体系以及企业级 MCP 双向安全协同。

没有什么使我停留——除了目的，纵然岸旁有玫瑰、有绿荫、有宁静的港湾，我是不系之舟。我们下篇见！

### 如何把求职派写到简历上？

如果你在面试后端研发或 AI 应用工程岗位时希望体现全栈交付与生产级稳定性设计能力，可以参考以下五条贴合线上实战的表达维度：

- **Playwright 无头浏览器容器化与 SSRF 纵深防御**：基于 JDK 21 与 Ubuntu 容器底座构建集成 Chromium 系统依赖及中日韩字体的自动化采集镜像，调优容器共享内存避免渲染崩溃，并在导航前置层拦截回环网段、局域网私网段及云元数据地址，阻断公网提示词诱导的内网探测风险。
- **单机零依赖与分布式 Redis 弹性基础设施设计**：抽象滑动窗口限流、会话绑定与高频计数扩展接口，单实例部署默认采用进程内高性能缓存降低起步运维成本，多副本水平扩容时支持配置化无缝切换至 Redis 原子限流与共享状态存储。
- **生产级数据库自动演进与双介质容灾方案**：依托 MySQL 8 与 Liquibase 在生产发版期自动校验并增量执行表结构变更集，建立关系型交易配额账本与宿主机持久化租户画像工作区的分离挂载及定时增量备份机制。
- **开放协议安全加固与商业化支付回调集成**：完成微信支付 V3 异步通知验签及商户私钥只读隔离挂载；针对外部 MCP 服务通道默认禁用历史明文标识，强制启用高熵随机令牌 SHA-256 哈希核验与分钟级频控策略。
- **流式网关调优与长连接通信保障**：针对扫码状态推送、MCP 事件流及工作台实时对话场景定制 Nginx 反向代理策略，精细化关闭流式路径响应缓冲并配置 WebSocket 协议升级及长超时保活，有效消除流式输出卡顿与假死断连问题。
