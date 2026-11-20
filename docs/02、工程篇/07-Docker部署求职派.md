---
title: Docker 容器化部署求职派，搞定 Playwright 镜像与生产网关配置
shortTitle: Docker 部署求职派
description: 手把手带你用 Docker 与 Docker Compose 部署求职派后端服务，涵盖 Maven 生产包构建与安全门禁校验、JDK 21 与 Playwright 无头浏览器分层镜像制作、MySQL 8 与可选 Redis 编排及 Nginx 长连接网关配置。
keywords: 求职派, JobClaw, Docker部署, Playwright容器化, SpringBoot生产部署
tag:
  - Agent
  - Docker
  - SpringBoot
category:
  - AI
author: 沉默王二
date: 2026-11-18
---

大家好，我是二哥呀。

跟完前面两篇工程搭建教程的同学，应该已经在自己电脑上把求职派的后端服务、MySQL 8 数据库还有 Liquibase 变更脚本跑顺了。本地跑通之后，不少动手快的小伙伴已经在私信里催更了，问怎么把求职派搬上云服务器，接进飞书、钉钉和微信公众号，搭一套全天候在线的多 Agent 服务。

真动手往 Linux 云服务器上搬的时候，要是还走手工装软件的老路子，大概率会被环境差异折腾得够呛。求职派跟常规 CRUD 后台不太一样，除了跑 Java 21 和流式大模型调用，岗位抓取 Agent 还要唤醒无头浏览器去动态渲染各大厂的校招门户。在没有图形界面的 Linux 服务器里，光拉起 Chromium 内核就会连报二十多个底层动态链接库缺失；好不容易把进程拉起来，截出来的招聘网页快照又满屏都是豆腐块方框；等再套上一层 Nginx 反向代理，网页扫码登录半天推不过来状态，连大模型流式回复都卡成十几秒才蹦出整段话。

上了云服务器，咱们就告别刀耕火种的手工配环境，用 Docker 和 Docker Compose 把运行环境、存储目录和网关规则一次性固定下来。求职派的生产部署方案兼顾了个人开发者的钱包，单台 2 核 4 G 的轻量应用服务器配一个 MySQL 8 容器就能稳稳对外提供服务，前期不用多花钱买云 Redis；等后续用户量涨上来需要挂多实例水平扩容，打开一个配置开关就能让外部 Redis 接管限流计数、Webhook 幂等去重与高频热缓存。今天这篇教程，二哥站在纯后端与 Agent 工程视角，带你从生产包安全门禁一路配到平滑升级回滚。

## 01、Docker 与 Docker Compose 环境准备

早年裸机发版的时候，很多项目习惯在仓库根目录塞一个 Shell 启动脚本。翻看求职派仓库早期留存的 `launch.sh` 就能看到历史痕迹，里面还写着 `JAVA_HOME=/usr/lib/jvm/java-17` 和 `-Xmx1g` 堆内存参数，也没有把工作区目录单独挂载到应用包外面。如今求职派主干工程已经全面切到 Java 21、Spring Boot 4.0.5 与 Playwright 1.52.0，继续靠宿主机手工维护 JDK 版本、浏览器驱动和系统字体，换一台机器就得重新排一遍雷。换成 Docker 容器化交付后，JDK 21 运行时、Chromium 共享库和字体包全部封进镜像层，宿主机只管提供内核与持久化磁盘，省心太多了。

采购或准备 Linux 云服务器时，大家不用上来就追求高配机器，先算清楚几个核心进程的内存开销再拍板。求职派的浏览器上下文并发池默认通过信号量把同时工作的无痕页面压在 `4` 个以内，单页超时控制在 `15` 秒，常规流量下内存水位很稳。按实际压测经验，服务器规格参考下面两档选型即可：

- **单机起步配置**：2 核 CPU、4 G 内存、40 G SSD 云盘，适合个人部署或百人规模内部试用，MySQL 8 限制 `1 G` 内存，求职派后端分配 `1.5 G` 到 `2 G` 堆内存，关闭外部 Redis 靠进程内缓存运行。
- **生产推荐配置**：4 核 CPU、8 G 内存、80 G SSD 云盘，适合开启多源校招定时采集、多渠道机器人并发响应以及独立编排 Redis 容器的正式运营场景。

操作系统建议选 Ubuntu 22.04 LTS 或 Debian 12（内核版本高于 5.15，对容器命名空间与 ZGC 垃圾回收器支持更友好）。登录服务器终端后，先安装 Docker Engine 与官方内置的 Docker Compose V2 插件。

```bash
# 更新索引并安装基础证书工具
sudo apt-get update
sudo apt-get install -y ca-certificates curl gnupg

# 导入 Docker 官方 GPG 密钥并配置软件源
sudo install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
sudo chmod a+r /etc/apt/keyrings/docker.gpg

echo \
  "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu \
  $(. /etc/os-release && echo "$VERSION_CODENAME") stable" | \
  sudo tee /etc/apt/sources.list.d/docker.list > /dev/null

# 安装 Docker 引擎与 Compose 插件
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
```

装好之后跑两行命令核对一下版本号，确认守护进程和编排插件均已就绪。

```bash
docker --version
docker compose version
```

终端正常输出 `Docker version 27.x` 与 `Docker Compose version v2.x` 即代表安装无误。注意新版本统一使用中间带空格的 `docker compose` 子命令，不再单独安装早年 Python 写的 `docker-compose` 独立脚本。

在拉起业务容器之前，二哥习惯先把宿主机的日志轮转和持久化目录规划好。多 Agent 运行时在执行 Agent Loop与工具调用时会持续输出控制台日志，如果不限制 Docker 默认的 JSON 日志体积，跑上几个月很容易把 40 G 系统盘撑爆。编辑 `/etc/docker/daemon.json` 加上日志大小上限并重载服务。

```bash
sudo tee /etc/docker/daemon.json <<-'EOF'
{
  "log-driver": "json-file",
  "log-opts": {
    "max-size": "100m",
    "max-file": "5"
  }
}
EOF

sudo systemctl daemon-reload
sudo systemctl enable --now docker
```

紧接着在宿主机独立数据盘（或 `/data` 挂载点）下建好求职派专用的目录结构，把数据库文件、工作区索引与商户支付证书严格隔离开来。

```bash
sudo mkdir -p /data/jobclaw/{mysql,redis,workspace,cert,logs,nginx}
sudo chown -R 10001:10001 /data/jobclaw/workspace /data/jobclaw/logs
```

这里提前把 `workspace` 和 `logs` 的属主改成 UID `10001`，是为了配合后面 Dockerfile 里的非 root 运行账号，免得容器启动后写 Lucene 索引文件时碰上权限拒绝报错。

【截图：云服务器规格选型与宿主机目录规划清单；风格：checklist-card；截图目标：展示单机起步与生产推荐两档服务器资源配比及/data/jobclaw各持久化子目录职责；关键词：2核4G起步、Docker Compose V2、日志轮转、持久化目录】

## 02、使用 -Pprod 构建生产包与安全门禁校验

平时在本地用 IDEA 调试求职派，很多同学习惯了默认配置即开即用的便利，甚至免扫码就能一键切进管理员后台。到了打生产包这一步，构建参数和运行期门禁半点马虎不得，一旦把开发期的免登入口带到公网，谁都能顺着接口摸进管理后台篡改配置。

打开 `app/pom.xml` 可以看到，求职派定义了 `dev`、`test` 和 `prod` 三个 Maven Profile，默认激活 `dev`。根工程通过 `<directory>src/main/resources-env/${env}</directory>` 资源过滤规则，在编译期按所选 Profile 把对应环境目录下的配置文件打包进类路径。回到仓库根目录（切记不要切进 `app/` 子目录单独编译，否则同仓库下的多渠道与业务 Agent 模块会找不到最新字节码），显式带上 `-Pprod` 参数执行全量构建。

```bash
./mvnw clean package -Pprod -DskipTests
```

命令跑完后，`app/target/app-0.0.1-SNAPSHOT.jar` 会把核心底座、四个 IM 接入通道、三个大模型供应商适配层、浏览器与职位库插件以及五个业务 Agent 模块统一装配成一个可执行 Jar 包。与此同时，`app/src/main/resources-env/prod/application-dal.yaml` 被写进包内，将核心运行标识固定为 `jobclaw.runtime.environment: prod`。

在生产数据库配置上，求职派坚持“全环境同构 MySQL 8 + Liquibase 自动演进、严禁 Hibernate 自动改表”的工程铁律。生产环境的 `application-dal.yaml` 建议配齐连接池水位与禁用 DDL 声明，完整配置如下。

```yaml
jobclaw:
  runtime:
    environment: prod

spring:
  liquibase:
    change-log: classpath:db/changelog/db.changelog-master.xml
    enabled: ${DATABASE_LIQUIBASE_ENABLED:true}
  datasource:
    url: jdbc:mysql://${DATABASE_HOST:mysql}:${DATABASE_PORT:3306}/${jobclaw.database.name}?createDatabaseIfNotExist=true&useUnicode=true&allowPublicKeyRetrieval=true&characterEncoding=UTF-8&useSSL=${DATABASE_USE_SSL:false}&serverTimezone=Asia/Shanghai
    username: ${DATABASE_USERNAME:jobclaw_app}
    password: ${DATABASE_PASSWORD}
    driver-class-name: com.mysql.cj.jdbc.Driver
    hikari:
      maximum-pool-size: ${DATABASE_POOL_MAX:20}
      minimum-idle: ${DATABASE_POOL_MIN_IDLE:5}
      connection-timeout: 10000
      max-lifetime: 1800000
  jpa:
    hibernate:
      ddl-auto: none
      naming:
        physical-strategy: org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy
    show-sql: false
```

说句人话，这套配置把建表改表的权力全部收归给 `db.changelog-master.xml` 里的版本化 SQL 脚本。容器首次连上全新的生产 MySQL 实例时，Liquibase 会按顺序自动建齐职位表、配额账户表、状态图Checkpoint表和全局配置表；后续发新版本时只增量跑新增的变更集，再也不用半夜登生产库手敲 `ALTER TABLE` 了。至于 DeepSeek-V4.1-Flash、通义千问或 OpenAI 兼容供应商的 API Key，上线后登录管理后台的“LLM 供应商”页面录入落库即可，不要把模型密钥硬编码进构建包。

为什么刚才二哥反复强调构建时要传 `-Pprod`？看看登录控制器的开发直登接口源码就明白了。本地开发为了省去频繁扫公众号二维码的步骤，提供了一个 `/api/wx/dev/login` 接口，传参就能签发 `demoUser-admin` 管理员 Cookie。为了防止这个调试口子在生产环境被恶意利用，后端在入口处设计了“构建期环境属性 + 数据库运行期字典”双重安全门禁。

```java
@Value("${jobclaw.runtime.environment:prod}")
private String runtimeEnvironment;

@GetMapping(path = "/dev/login")
public DevLoginVo devLogin(String type, HttpServletResponse response) {
    // 仅开发构建允许直登，不能单靠可编辑的数据库字典判断
    if (!"dev".equalsIgnoreCase(runtimeEnvironment) || commonDictService.prodEnv()) {
        throw new BizException(StatusEnum.FORBID_ERROR_MIXED, "当前运行环境不允许使用本地登录");
    }
    boolean admin = "admin".equalsIgnoreCase(type);
    String wxId = admin ? "demoUser-admin" : "demoUser-login";
    // 省略本地测试账号自动注册与 Cookie 签发逻辑
}
```

这套双重校验考虑得很周全。假如只靠查数据库配置字典来判断是否为生产环境，万一哪天初始化脚本漏插字典项，或者管理员在后台手滑把环境键值改成了测试态，公网攻击者就能顺着 `/api/wx/dev/login?type=admin` 拿到最高权限。加上 `-Pprod` 编译期注入的 `jobclaw.runtime.environment: prod`（且代码默认缺省值也是 `prod`）之后，哪怕数据库字典配错了，第一道判断条件也会把请求稳稳拦在门外。

除了封死开发直登口子，对外暴露的 MCP 协议端点 `/api/mcp` 与 `/api/sse` 同样有一道生产门禁。早期联调阶段曾允许传明文微信标识做快速测试，生产环境下权限校验拦截器将 `jobclaw.mcp.allow-legacy-wxid` 默认锁死为 `false`。外部 Agent 客户端（比如 Claude Code 或 Qoder）接入求职派检索校招职位时，必须在请求头携带 `Authorization: Bearer jc_mcp_xxx` 格式的高熵随机令牌。服务端不存明文令牌，只计算 SHA-256 哈希摘要去数据库比对有效期与权限范围，并按令牌维度做每分钟调用频次限流（默认每分钟 `60` 次），超限请求一律返回业务限流错误，杜绝匿名白嫖算力与接口探测。

![双轨认证拦截与上下文传递架构](https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083216.png)

【截图：-Pprod生产包构建隔离与双重安全门禁校验流程；风格：three-layer；截图目标：呈现Maven-Pprod资源过滤、开发直登接口双重拦截以及MCP端点SHA-256令牌鉴权三层防护机制；关键词：-Pprod、双重门禁、dev/login拦截、jc_mcp_鉴权】

## 03、编写集成 JDK 21 与 Playwright 的分层 Dockerfile

搞定了生产 Jar 包构建规则，下一步就是把它装进 Docker 镜像。要是打包常规的增删改查微服务，随便拉一个 `eclipse-temurin:21-jre-alpine` 基础镜像、`COPY` 一行 Jar 包就收工了。但这套极简写法放到求职派身上行不通，原因就出在 `plugins/playwright` 网页抓取插件上。

很多大厂的校招官网采用单页前端应用渲染职位列表，纯发 HTTP 请求拿回来的只有一层空壳 HTML，岗位抓取 Agent 得驱动 `1.52.0` 版本的 Playwright 启动无头 Chromium 浏览器等异步接口渲染完再提取正文。这里藏着三个经典的 Linux 容器坑：

- **C 标准库不兼容**：Alpine 镜像底层用的是轻量级 `musl libc`，而 Playwright 官方编译好的浏览器驱动依赖标准 `glibc`，放进 Alpine 容器一启动就会报动态链接器找不到文件。
- **底层共享库缺失**：无头 Chromium 即便不弹图形窗口，底层排版与渲染进程依然依赖 `libnss3`、`libgbm1`、`libasound2`、`libatk-bridge2.0-0` 等二十多个操作系统级 C 动态库，精简版 Ubuntu 镜像默认全都没装。
- **中文字体缺失**：服务器基础镜像通常只带英文字体，抓取校招网页生成快照或计算 DOM 布局时，遇到汉字没有字形可回退，渲染出来满屏都是带叉的豆腐块方框。

同时为了避免每次改几行 Java 业务代码就要重新下载一遍几百兆的 Chromium 内核并上传整块肥胖镜像，咱们采用 **Ubuntu Jammy 基础镜像 + Spring Boot 4 分层解压（Layered Jar）+ 固定浏览器安装层** 的多阶段 `Dockerfile` 方案。在仓库根目录新建 `Dockerfile`，完整内容如下。

```dockerfile
# syntax=docker/dockerfile:1.7
# ================= 阶段一：Maven 多模块生产构建与 Jar 分层提取 =================
FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /build

# 先单独复制 Maven Wrapper 与各级 pom.xml，利用构建缓存固定依赖下载层
COPY mvnw ./
COPY .mvn .mvn
COPY pom.xml ./
COPY core/pom.xml core/pom.xml
COPY app/pom.xml app/pom.xml
COPY channels/ channels/
COPY providers/ providers/
COPY plugins/ plugins/
COPY agents/ agents/

# 拷贝完整源码并执行 -Pprod 生产环境打包
COPY . .
RUN chmod +x ./mvnw && \
    ./mvnw clean package -Pprod -DskipTests -B && \
    java -Djarmode=tools -jar app/target/app-0.0.1-SNAPSHOT.jar extract --layers --launcher --destination /build/extracted

# ================= 阶段二：集成 JDK 21、Chromium 依赖与字体的生产运行镜像 =================
FROM eclipse-temurin:21-jre-jammy AS runtime
LABEL maintainer="itwanger"

ENV TZ=Asia/Shanghai \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    PLAYWRIGHT_BROWSERS_PATH=/ms-playwright \
    JAVA_OPTS="-server -Xms1g -Xmx2g -XX:+UseZGC -XX:+ZGenerational -XX:MaxDirectMemorySize=512m -Djava.security.egd=file:/dev/./urandom"

# 1. 安装中日韩开源字体包（解决网页渲染方块乱码）、时区与健康探针依赖 curl
RUN apt-get update && \
    DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
        fonts-noto-cjk \
        fonts-liberation \
        ca-certificates \
        tzdata \
        curl && \
    ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone && \
    rm -rf /var/lib/apt/lists/*

# 2. 借助构建阶段的 Playwright 依赖一次性安装 Chromium 1.52.0 内核与全部 Linux 系统动态库
COPY --from=builder /build/extracted/dependencies/ /opt/jobclaw/
RUN mkdir -p /ms-playwright && \
    java -cp "/opt/jobclaw/BOOT-INF/lib/*" com.microsoft.playwright.CLI install --with-deps chromium && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -g 10001 jobclaw && \
    useradd -u 10001 -g jobclaw -m -s /bin/bash jobclaw && \
    mkdir -p /data/jobclaw/workspace /data/jobclaw/logs && \
    chown -R jobclaw:jobclaw /opt/jobclaw /ms-playwright /data/jobclaw

WORKDIR /opt/jobclaw

# 3. 按变更频率由低到高依次复制分层产物，最大化复用 Docker 镜像层缓存
COPY --from=builder --chown=jobclaw:jobclaw /build/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=jobclaw:jobclaw /build/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=jobclaw:jobclaw /build/extracted/application/ ./

USER jobclaw
EXPOSE 8087

HEALTHCHECK --interval=20s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8087/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS org.springframework.boot.loader.launch.JarLauncher --spring.profiles.active=prod"]
```

这份 `Dockerfile` 里有四个值得细品的后端工程细节：

- **Playwright 官方 CLI 自动配齐系统库**：第二阶段先拷入稳定不变的第三方依赖层 `dependencies/`，然后调用 `com.microsoft.playwright.CLI install --with-deps chromium`，它会自动识别 Ubuntu Jammy 发行版并装好匹配 `1.52.0` 版本的无头 Chromium 及二十多个 C 动态库；配合全局环境变量 `PLAYWRIGHT_BROWSERS_PATH=/ms-playwright`，切换成非 root 账号 `jobclaw` 后照样能准确定位浏览器二进制文件，不会在运行期再去外网临时下载驱动。
- **思源中日韩字体兜底**：安装 `fonts-noto-cjk` 后，容器具备完整的简体与繁体汉字字形渲染能力，校招门户截图与文本宽度计算不再出现方块乱码。
- **Spring Boot 分层缓存提速**：利用 `-Djarmode=tools` 把构建产物拆解成四层，最占体积的 `dependencies` 层和 `/ms-playwright` 浏览器层排在前面，日常修改求职派业务代码重新 `docker build` 时，只有最后几兆大小的 `application/` 层需要重打，发版推镜像快得飞起。
- **分代 ZGC 压低流式毛刺**：JVM 启动参数开启 `-XX:+UseZGC -XX:+ZGenerational`，把垃圾回收停顿压在亚毫秒级，防止多路用户同时接收大模型流式输出时因 Full GC 出现肉眼可见的卡顿。

把无头浏览器放进生产容器后，还有一处线上高频安全隐患要提前堵死，那就是服务端请求伪造（SSRF）。如果恶意用户在输入提示词时故意贴一个伪装过的短链或内网地址，诱导岗位抓取 Agent 打开 `http://127.0.0.1:8099` 探测内部定时任务面板，或者访问 `http://169.254.169.254/latest/meta-data/` 窃取云服务器临时角色凭证，容器内网就会失守。

求职派的网页地址安全校验模块在浏览器发起页面导航及每一次子资源请求（包括 302 跨域重定向）前都挂载了路由守卫，仅允许 `http` 与 `https` 协议，拒绝 `.localhost`、`.internal` 等内部主机后缀，并先对目标域名执行 DNS 解析拿到真实 IP 列表，逐一拦截 `127.0.0.0/8` 回环段、`10.0.0.0/8`、`172.16.0.0/12`、`192.168.0.0/16` 三大局域网私网段、`169.254.0.0/16` 与 `100.64.0.0/10` 云厂商元数据网段以及 IPv6 唯一本地私网 `fc00::/7`。一旦子请求或跳转命中受限网段，守卫立即调用 `route.abort("accessdenied")` 阻断连接，确保容器里的 Chromium 只能访问合法的公网招聘页面。

【截图：JDK21与Playwright多阶段分层构建及SSRF阻断架构图；风格：whiteboard；截图目标：清晰展示Builder阶段Jar四层拆解、Runtime阶段字体与Chromium系统库固化以及运行时内网与云元数据地址阻断机制；关键词：Layered Jar、Playwright 1.52、fonts-noto-cjk、SSRF路由守卫】

## 04、编写 docker-compose 编排存储、可选缓存与工作区挂载

镜像构建验证无误后，咱们用 `docker-compose.yaml` 把 MySQL 8、可选外部 Redis 和求职派后端容器编排到同一个隔离桥接网络里。在宿主机 `/data/jobclaw/` 目录下先创建环境变量文件 `.env.prod`（文件权限设为 `chmod 600`，仅管理员可读），把敏感凭据和站点域名集中收口。

```dotenv
# 镜像版本标签，升级与回滚只需改这一行
JOBCLAW_TAG=v1.0.0

# 数据库生产凭据
MYSQL_ROOT_PASSWORD=Root_StrongPwd_2026!
JOBCLAW_DATABASE_NAME=jobclaw_prod
DATABASE_USERNAME=jobclaw_app
DATABASE_PASSWORD=App_StrongPwd_2026!
DATABASE_LIQUIBASE_ENABLED=true

# JWT 签名密钥（生产环境务必替换为 32 位以上高强度随机串）
JOBCLAW_JWT_ISSUER=jobclaw-prod
JOBCLAW_JWT_SECRET=9f8e7d6c5b4a3928172635445566778899aabbccddeeff

# 站点正式 HTTPS 域名与关闭自动弹窗
JOBCLAW_SITE_WEBSITE_HOST=https://job.yourdomain.com
JOBCLAW_IMG_CDN_HOST=https://job.yourdomain.com
JOBCLAW_SITE_AUTO_OPEN=false
AGENT_CHANNEL_WEBSOCKET_ALLOWED_ORIGINS=https://job.yourdomain.com

# 可选外部 Redis 开关（单机默认 false，多副本扩容改为 true）
JOBCLAW_REDIS_ENABLED=false
REDIS_HOST=redis
REDIS_PORT=6379
REDIS_PASSWORD=Redis_StrongPwd_2026!

# 微信支付 V3 生产配置（证书通过只读卷挂载到容器 /etc/jobclaw/cert）
WX_PAY_ENABLE=true
WX_PAY_APP_ID=wx8888888888888888
WX_PAY_MERCHANT_ID=1620000000
WX_PAY_PRIVATE_KEY=file:/etc/jobclaw/cert/apiclient_key.pem
WX_PAY_MERCHANT_SERIAL_NUMBER=228065B0000000000000F17C37A
WX_PAY_API_V3_KEY=Your32CharsWechatPayApiV3Secret!
WX_PAY_NOTIFY_URL=https://job.yourdomain.com/api/wx/payNotify
WX_PAY_REFUND_NOTIFY_URL=https://job.yourdomain.com/api/wx/refundNotify
```

这里顺手提醒两个小细节，`JOBCLAW_SITE_AUTO_OPEN` 在本地默认是 `true`（启动完自动弹本地浏览器主页），放到无图形界面的 Linux 容器里要显式改成 `false`；`JOBCLAW_JWT_SECRET` 也别沿用示例里的默认短字符串，用 `openssl rand -hex 32` 生成一串长密钥填进去，守住登录态与 WebSocket 握手签名的根基。

接着在同级目录编写 `/data/jobclaw/docker-compose.yaml`，完整编排清单如下。

```yaml
services:
  mysql:
    image: mysql:8.0.39
    container_name: jobclaw-mysql
    restart: unless-stopped
    environment:
      TZ: Asia/Shanghai
      MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD}
      MYSQL_DATABASE: ${JOBCLAW_DATABASE_NAME}
      MYSQL_USER: ${DATABASE_USERNAME}
      MYSQL_PASSWORD: ${DATABASE_PASSWORD}
    command:
      - --character-set-server=utf8mb4
      - --collation-server=utf8mb4_0900_ai_ci
      - --innodb-buffer-pool-size=1G
      - --max-connections=300
    volumes:
      - /data/jobclaw/mysql:/var/lib/mysql
    networks:
      - jobclaw-net
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "127.0.0.1", "-uroot", "-p${MYSQL_ROOT_PASSWORD}"]
      interval: 10s
      timeout: 5s
      retries: 10

  redis:
    image: redis:7.4-alpine
    container_name: jobclaw-redis
    restart: unless-stopped
    profiles:
      - ha
    command: ["redis-server", "--appendonly", "yes", "--requirepass", "${REDIS_PASSWORD}", "--maxmemory", "512mb", "--maxmemory-policy", "allkeys-lru"]
    volumes:
      - /data/jobclaw/redis:/data
    networks:
      - jobclaw-net
    healthcheck:
      test: ["CMD", "redis-cli", "-a", "${REDIS_PASSWORD}", "ping"]
      interval: 10s
      timeout: 3s
      retries: 5

  jobclaw-app:
    image: jobclaw/jobclaw-app:${JOBCLAW_TAG:-v1.0.0}
    build:
      context: .
      dockerfile: Dockerfile
    container_name: jobclaw-app
    restart: unless-stopped
    shm_size: "1gb"
    depends_on:
      mysql:
        condition: service_healthy
    env_file:
      - .env.prod
    environment:
      DATABASE_HOST: mysql
      DATABASE_PORT: 3306
      AGENT_WORKSPACE: file:/data/jobclaw/workspace/
      AGENT_PLAYWRIGHT_HEADLESS: "true"
      AGENT_JOB_DASHBOARD_ENABLED: "false"
      JOBCLAW_INFRA_REDIS_ENABLED: ${JOBCLAW_REDIS_ENABLED:-false}
      SPRING_DATA_REDIS_HOST: ${REDIS_HOST:-redis}
      SPRING_DATA_REDIS_PORT: ${REDIS_PORT:-6379}
      SPRING_DATA_REDIS_PASSWORD: ${REDIS_PASSWORD:-}
    ports:
      - "127.0.0.1:8087:8087"
    volumes:
      - /data/jobclaw/workspace:/data/jobclaw/workspace
      - /data/jobclaw/logs:/data/jobclaw/logs
      - /data/jobclaw/cert:/etc/jobclaw/cert:ro
    networks:
      - jobclaw-net

networks:
  jobclaw-net:
    driver: bridge
```

仔细看上面这份编排配置，里面藏着求职派容器化稳定运行的三大支柱设计。

先看 `jobclaw-app` 里的 `shm_size: "1gb"`。Docker 容器默认给 `/dev/shm` 临时共享内存文件系统只分了 `64 M` 空间，而 Chromium 浏览器内核极度依赖 `/dev/shm` 在主进程和渲染进程之间高速交换图像帧与大块 DOM 数据。一旦求职派的 `4` 路并发浏览器上下文同时打开体积庞大的互联网大厂校招页面，`64 M` 共享内存瞬间见底，日志里就会刷出莫名其妙的 `Target page, context or browser has been closed`。显式把 `shm_size` 调到 `1gb`，就能给无头浏览器留足呼吸空间。同时端口映射写成 `"127.0.0.1:8087:8087"`，只允许宿主机本机的 Nginx 进程转发流量进来，外部扫描器扫云服务器公网 IP 根本摸不到 `8087` 原始端口，顺带把 `AGENT_JOB_DASHBOARD_ENABLED` 设为 `false` 关掉后台任务控制面板端口，缩小公网受攻击面。

### 可选外部 Redis 的按需接管机制

再看 `redis` 服务下面挂的 `profiles: ["ha"]`。如果你手里只有一台 2 核 4 G 云主机，执行下面这行命令启动单机栈，Compose 只会拉起 `mysql` 和 `jobclaw-app` 两个容器，省下几百兆内存留给 JVM 和浏览器。

```bash
docker compose --env-file .env.prod up -d
```

为什么不装 Redis 也能把限流、防刷和缓存跑起来？因为求职派在基础设施层遵循了面向接口的条件装配原则。以前置输入安全围栏里的用户级滑动窗口限流为例，核心模块定义了统一的限流扩展接口，默认通过 `@ConditionalOnMissingBean` 提供基于 Guava / Caffeine 进程内缓存的滑动窗口实现；只有显式开启 `jobclaw.infra.redis.enabled=true` 时，才会注册基于 Redis Lua 原子脚本的分布式实现并自动顶替本地实现。

```java
@Configuration
@EnableConfigurationProperties(GuardrailProperties.class)
public class GuardrailConfiguration {

    @Bean
    @ConditionalOnProperty(name = "jobclaw.infra.redis.enabled", havingValue = "true")
    public RateLimiterSpi redisSlidingWindowRateLimiter(StringRedisTemplate redisTemplate,
                                                        GuardrailProperties properties) {
        return new RedisLuaSlidingWindowRateLimiter(
                redisTemplate,
                properties.getMaxRequestsPerWindow(),
                properties.getRateLimitWindow()
        );
    }

    @Bean
    @ConditionalOnMissingBean(RateLimiterSpi.class)
    public RateLimiterSpi rateLimiterSpi(GuardrailProperties properties) {
        return new GuavaSlidingWindowRateLimiter(
                properties.getMaxRequestsPerWindow(),
                properties.getRateLimitWindow()
        );
    }
}
```

当你后续业务跑火了，需要在一台负载均衡后面挂两三个 `jobclaw-app` 容器节点水平扩容时，进程内缓存各算各的账就会出问题。这时候把 `.env.prod` 里的 `JOBCLAW_REDIS_ENABLED` 改成 `true`，再带上 `--profile ha` 启动参数一键拉起外部 Redis。

```bash
docker compose --env-file .env.prod --profile ha up -d
```

开关打开后，外部 Redis 会按需接管三项跨实例共享职责：

- **分布式滑动窗口限流**：利用 Redis ZSet 与 Lua 脚本在单次网络往返内完成过期时间戳清理、当前窗口计数与写入，统一管控多副本下的用户提问速率与 MCP 令牌每分钟配额。
- **Webhook 回调幂等去重**：飞书事件订阅、微信公众号消息回调以及微信支付结果通知在网络超时后都会发起多次重试，Redis 对每个通知报文里的唯一事件 ID 执行带 TTL 的 `SET NX` 原子占坑，挡住并发重复投递引发的二次处理。
- **高频字典与模型偏好热缓存**：接管全局配置字典与租户模型路由配置的热读取缓存，管理后台修改供应商配置或站点参数时跨实例即时失效刷新。

【截图：单机进程内缓存与多实例开启Redis按需接管对比图；风格：swimlane；截图目标：对比默认单机模式零Redis内存限流与开启ha模式后Redis接管分布式限流、Webhook幂等及热缓存的切换路径；关键词：可选Redis、@ConditionalOnMissingBean、Lua限流、Webhook幂等】

### 持久化挂载 workspace 保护 Lucene 索引与租户画像

编排清单里最不能漏掉的一行，是 `/data/jobclaw/workspace:/data/jobclaw/workspace` 目录挂载以及配套的 `AGENT_WORKSPACE=file:/data/jobclaw/workspace/` 环境变量。很多初次部署求职派的同学觉得业务数据不都存进 MySQL 8 了吗，为什么还要单独挂一个工作区目录？

翻开职位库插件与核心记忆模块的自动装配代码就能看到，求职派为了兼顾检索响应速度与 OpenClaw 风格的透明文件画像，把两块高频有状态资产落在了 `workspace` 文件系统里：

- **本地混合检索索引目录**：位于 `workspace/lucene/jobs/` 下，求职派免去了笨重的外部向量数据库集群，在进程内基于 Apache Lucene 9.12.3 构建了“汉字二元切分 BM25 倒排索引 + KNN 浮点向量检索”混合索引文件。如果不把该目录挂载到宿主机持久化磁盘，每次发版重建容器，磁盘上的段文件就会随旧容器一起销毁，新容器启动后不得不重新扫描全量校招职位表、重新调用 Embedding 接口计算向量并写盘，既拖慢冷启动耗时又白花一笔模型调用费。
- **多租户三层画像与会话归档**：位于 `workspace/users/{userId}/`、`conversations/` 与 `archives/` 下，身份采集 Agent 为每位求职者提炼的 `soul.md`（职业倾向与价值观）、`identity.md`（技术栈、学历与实习经历）、`info.md`（渠道基础信息）以及长对话压缩归档 YAML 文件全部按租户 ID 分目录存放于此，且底层文件访问策略强制校验路径归一化前缀，防止跨租户目录穿越读取。一旦容器未挂载宿主机卷，重新发版就会把老用户聊了十几轮才攒齐的个人求职记忆清零。

![多环境同构数据库与工作空间文件组织](https://cdn.paicoding.com/stutymore/03-✅求职派技术架构设计-逐步拆解-20260702083233.png)

既然关系型数据库和宿主机工作区共同构成了生产状态，日常运维记得在宿主机的 `crontab` 里配上双路定时备份，每天凌晨用 `mysqldump` 导出一次 `jobclaw_prod` 压缩归档，再用 `rsync -a` 把 `/data/jobclaw/workspace/` 增量同步到备份盘或对象存储桶里，哪怕遇上极端的云盘故障也能从容恢复。

## 05、Nginx 反向代理、支付回调验证与平滑升级回滚

容器编排跑起来之后，在服务器本机敲一行 `curl -fsS http://127.0.0.1:8087/actuator/health`，看到返回 `{"status":"UP"}` 说明求职派后端、MySQL 连接池以及 Liquibase 表结构均已健康就位。接下来咱们把公网最后一公里配齐，处理好 HTTPS 反向代理、长连接防断流、微信支付回调验签以及后续日常发版的平滑升级回滚。

### Nginx 反向代理 HTTPS 与长连接超时调优

求职派后端同时跑着两套实时通信协议，一套是基于 SSE（Server-Sent Events）的单向事件流，包含网页端微信扫码登录状态监听 `/api/wx/subscribe`、MCP 服务端推送 `/api/sse` 以及流式 HTTP 入口 `/api/mcp`；另一套是基于 STOMP over WebSocket 的网页工作台全双工对话端点 `/ws`。

要是照搬静态博客的默认 Nginx 模板去反代 `127.0.0.1:8087`，线上立马会出现两个诡异毛病。Nginx 默认开启响应缓冲（`proxy_buffering on`），它会把求职派后端一字一句往外吐的大模型流式 Token 先扣留在网关内存缓冲区里，等攒够一整块或者流结束了才发给客户端，用户体验就变成了卡顿十几秒后突然蹦出一大段话；同时 Nginx 默认的 `proxy_read_timeout` 只有 `60` 秒，用户在登录页犹豫一分钟没扫码，或者面试官 Agent 连续调用了好几个工具思考耗时稍长，网关就会主动掐断连接。

在宿主机 `/etc/nginx/conf.d/jobclaw.conf` 创建站点配置，针对 SSE 流式接口、WebSocket 通道与管理探针分别定制转发策略。

```nginx
map $http_upgrade $connection_upgrade {
    default upgrade;
    ''      close;
}

server {
    listen 80;
    server_name job.yourdomain.com;
    return 301 https://$host$request_uri;
}

server {
    listen 443 ssl http2;
    server_name job.yourdomain.com;

    ssl_certificate     /etc/nginx/ssl/job.yourdomain.com.pem;
    ssl_certificate_key /etc/nginx/ssl/job.yourdomain.com.key;
    ssl_protocols       TLSv1.2 TLSv1.3;
    ssl_session_cache   shared:SSL:10m;
    ssl_session_timeout 10m;

    # 匹配后端 spring.servlet.multipart.max-request-size=10MB，支持上传简历与职位表格
    client_max_body_size 10m;

    # 1. 严禁公网访问 Actuator 监控探针，仅留给宿主机 127.0.0.1 内部巡检
    location ^~ /actuator/ {
        deny all;
        return 403;
    }

    # 2. SSE 单向流式通道（扫码订阅与 MCP 协议端点），关闭缓冲并拉长超时
    location ~ ^/(api/wx/subscribe|api/sse|api/mcp) {
        proxy_pass http://127.0.0.1:8087;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_set_header Connection "";
        proxy_buffering off;
        proxy_cache off;
        chunked_transfer_encoding on;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
    }

    # 3. STOMP over WebSocket 实时对话通道，注入协议升级请求头
    location /ws {
        proxy_pass http://127.0.0.1:8087;
        proxy_http_version 1.1;
        proxy_set_header Upgrade $http_upgrade;
        proxy_set_header Connection $connection_upgrade;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_read_timeout 3600s;
        proxy_send_timeout 3600s;
    }

    # 4. 常规业务 API 与内嵌静态资源转发
    location / {
        proxy_pass http://127.0.0.1:8087;
        proxy_http_version 1.1;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_connect_timeout 10s;
        proxy_read_timeout 120s;
    }
}
```

写完配置后执行语法检查并平滑重载网关。

```bash
sudo nginx -t && sudo nginx -s reload
```

这里专门解释一下 `/ws` 块为什么没有写成 `/ws/`。翻看求职派 WebSocket 模块的 STOMP 端点注册代码，后端注册的精确握手路径是 `registry.addEndpoint("/ws")`。在 Nginx 里写成 `location /ws` 可以同时兼容 `/ws` 握手请求及其子路径帧通信，要是多加了一个斜杠写成 `/ws/`，客户端发起 `wss://job.yourdomain.com/ws` 请求时就会漏进最下面的常规 `location /` 块，丢掉 `Upgrade` 请求头导致 WebSocket 握手报 `400` 失败。这种藏在斜杠里的坑，踩过一次记一辈子。

【截图：Nginx网关SSE零缓冲与WebSocket协议升级路由配置图；风格：skill-card；截图目标：汇总HTTPS终端网关针对/actuator隔离、SSE流关闭缓冲及/ws协议升级的核心配置项；关键词：proxy_buffering off、WebSocket Upgrade、3600s长超时、Actuator隔离】

### 微信支付 V3 回调域名验证与验签防重

如果你的求职派开启了 VIP 会员购买与算力加油包充值（`WX_PAY_ENABLE=true`），微信支付 V3 的异步通知回调验证是上线必查项。微信支付官方对 `WX_PAY_NOTIFY_URL`（即 `https://job.yourdomain.com/api/wx/payNotify`）有三条硬规矩：

- **强制标准 HTTPS**：域名必须完成备案并配置受信任 CA 签发的 SSL 证书，不支持 HTTP 明文或自签名证书，也不能携带非标准端口。
- **原始请求体与签名头完整传递**：Nginx 转发时不能篡改原始 JSON 请求体，也不能丢弃 `Wechatpay-Serial`、`Wechatpay-Nonce`、`Wechatpay-Timestamp` 和 `Wechatpay-Signature` 四个签名请求头（Nginx 默认放行带连字符的请求头，切勿违规关闭或重写）。
- **商户私钥只读隔离**：将微信商户平台下载的 `apiclient_key.pem` 上传到宿主机 `/data/jobclaw/cert/apiclient_key.pem`，执行 `chmod 400` 收紧权限，通过 Compose 的 `:ro` 只读卷挂进容器，绝不把私钥打进 Docker 镜像仓库。

当用户扫码付完款，微信服务器向 `/api/wx/payNotify` 发起 POST 回调时，求职派支付集成层借助官方 SDK 的 `RSAAutoCertificateConfig` 自动拉取并轮换微信平台证书，对上述四个请求头和原始报文做非对称验签与 AES-256-GCM 解密。验签通过进入充值业务层后，代码执行数据库 `SELECT ... FOR UPDATE` 悲观行锁锁住该笔充值订单，核对商户单号与当前支付状态。只有订单处于待支付或支付中状态时，才推进为支付成功并发放对应的会员等级与算力配额流水，随后返回 HTTP `200 OK`；倘若微信因网络波动发来重复通知，状态幂等判断会立即短路返回 `200 OK`，不会给同一笔订单发两次算力配额包。

![微信支付会员充值与订单状态流转](https://cdn.paicoding.com/paicoding/b2f65be7917bf744635e18bad42a4d52.png)

正式开放充值前，可以先在任意外部终端用 `curl` 探测一下公网回调地址的网关连通性与验签防线。

```bash
curl -i -X POST https://job.yourdomain.com/api/wx/payNotify \
  -H "Content-Type: application/json" \
  -d '{"id":"probe-001","event_type":"TRANSACTION.SUCCESS"}'
```

如果返回状态码是 `HTTP/2 500`（同时容器日志打印缺少微信支付签名头或验签失败），说明公网 HTTPS 证书、Nginx 转发规则和后端控制器验签守卫全部在岗且拒绝了伪造报文；如果返回 `404`、`502` 或 TLS 握手报错，就要回头核查域名解析和 Nginx `proxy_pass` 端口映射。接着再用真实微信小额支付走一单（可在字典表配一个 1 分钱测试档位），确认支付后个人中心的算力配额即时到账，商业支付环节就算稳稳跑通了。

### 平滑升级与秒级镜像回滚

服务跑在线上之后，最忌讳登进生产服务器敲 `git pull` 现场编译覆盖 Jar 包，一旦编译报错或者新包启动卡死，线上服务得中断好几分钟。有了前面的分层镜像和 Compose 编排，日常迭代发版统一走“构建机打版本标签镜像 -> 生产机拉取替换应用容器 -> 健康探针守卫自动回滚”的标准动作。

每次发布数据库变更时，新增的 Liquibase SQL 变更集注意遵守向后兼容原则，优先做新增表、新增带默认值的列或新增索引，不在同一个版本里删除旧版代码仍在读写的字段。在 `/data/jobclaw/deploy.sh` 放一段不到三十行的发布与回滚脚本，发版时传新版本号就能自动完成替换与探针巡检。

```bash
#!/usr/bin/env bash
set -euo pipefail

NEW_TAG="${1:?用法: ./deploy.sh <新镜像标签, 如 v1.0.2>}"
ENV_FILE="/data/jobclaw/.env.prod"
OLD_TAG=$(grep '^JOBCLAW_TAG=' "$ENV_FILE" | cut -d'=' -f2)

echo "[1/3] 当前运行版本 $OLD_TAG，准备升级至 $NEW_TAG ..."
sed -i "s/^JOBCLAW_TAG=.*/JOBCLAW_TAG=${NEW_TAG}/" "$ENV_FILE"

# 仅滚动重建无状态的应用容器，不动底层 MySQL 与 Redis 容器
docker compose --env-file "$ENV_FILE" up -d --no-deps jobclaw-app

echo "[2/3] 等待应用容器通过 Actuator 健康检查..."
for i in {1..30}; do
  if curl -fsS http://127.0.0.1:8087/actuator/health | grep -q '"status":"UP"'; then
    echo "[3/3] 升级完成，版本 $NEW_TAG 已健康对外提供服务！"
    exit 0
  fi
  sleep 2
done

echo "[告警] 新版本 $NEW_TAG 在 60 秒内未通过健康检查，立即自动回滚至 $OLD_TAG ..."
sed -i "s/^JOBCLAW_TAG=.*/JOBCLAW_TAG=${OLD_TAG}/" "$ENV_FILE"
docker compose --env-file "$ENV_FILE" up -d --no-deps jobclaw-app
exit 1
```

赋予执行权限 `chmod +x /data/jobclaw/deploy.sh` 后，后续每次上线新功能只需执行 `./deploy.sh v1.0.2`。`--no-deps` 参数保证了底层的 MySQL 8 与 Redis 容器全程不断连，宿主机的 `/data/jobclaw/workspace` 目录原封不动挂回新容器，几万条校招职位的 Lucene 混合索引和所有用户的三层画像记忆瞬间复用；万一新镜像因为环境变量漏配没拉起来，脚本在 60 秒探针超时后自动把标签切回上一个稳定版本，几秒钟就能恢复线上请求。

【截图：容器镜像标签平滑升级与探针失败秒级回滚流程；风格：data-board；截图目标：展示deploy.sh仅重建应用容器保留MySQL与workspace状态并在60秒探针超时后自动回退旧标签的运行指标；关键词：平滑升级、--no-deps、/actuator/health、秒级回滚】

把这一套容器编排、安全门禁和网关反代脚本配进你的云服务器之后，求职派就算摆脱了对个人开发电脑的依赖，成了全天候待命的多 Agent 在线服务。下班合上笔记本电脑，在飞书群或微信里给它发条提示词抓一批最新校招岗位，看着流式回复顺滑弹出来的那一刻，前面折腾字体包和反代超时参数流的汗水也就值回票价了。
