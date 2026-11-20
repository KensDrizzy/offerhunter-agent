# DeepSeek 真实求职流程验收（2026-11-13）

## 结论

使用真实 `deepseek-flash` 调用，已完成「画像采集 → 人岗匹配 → 结果写回看板」以及「模拟面试 → 按回答深度追问 → 阶段推进 → 综合评分 → 薄弱点持久化」。测试使用虚构候选人和“验证专用公司”的样例岗位，模型响应、工具调用和数据库写入均为真实执行，不代表真实招聘岗位的录用评估。

## 模型与环境

- 从项目原数据库 `global_env_config` 的 DeepSeek 配置复用已有凭据；模型请求名为 `deepseek-flash`，选择值为 `deepseek#deepseek-flash`。
- 后台供应商连通性测试通过。没有在代码、报告或对话中写入密钥。
- 沿用隔离数据库 `jobclaw_verify_20261113`、工作区 `/tmp/jobclaw-recheck-runtime`，原业务库只读取模型配置。
- 测试环境默认模型、免费／VIP 分级路由均指定 DeepSeek；测试账号也显式设置该模型，避免尝试种子配置中的无效供应商凭据。
- 测试账号 2 原有日配额 50,000，实测触发正常配额拦截后，只在隔离库把其日配额提高到 500,000。没有模拟支付、修改真实会员订单或关闭配额扣减。
- 画像修复后，监控表记录 31 次模型请求，均为 `deepseek / deepseek-flash / SUCCESS`；共 271,630 输入 Token、29,191 输出 Token。统计起点为 UTC `2026-11-13 12:38:00`，包括提取、工具循环和两轮面试。结束时测试账号冻结额度为 0。

## 实测发现并修复

### 1. 无工具提取调用误注入工作区指令

`SimpleLlmCaller` 没有挂载文件工具，却附带“先查工作区、使用工具”的通用提示。真实模型返回 DSML 工具调用文本，被原来的校验直接包装成画像保存，导致候选人明确填写的 Java、Spring Boot、MySQL 全部丢失。

修复：单轮提取只接受当前任务 Prompt；画像拒绝空结果、工具协议及非结构化文本，失败保留已有画像；单条对话提取上限由 300 提高到 4,000 字符，避免截断简历后半段。

复测：重新通过页面完成画像采集，`user.md` 已包含实际填写的技能、学历、城市、项目及无实习／无压测的说明。同一岗位的确定性诊断由错误的 40 分恢复到 90 分，三项核心技能全部命中。

### 2. 匹配结果写回破坏投递进度

真实调用 `saveToUserKanban` 后，原 `APPLIED` 记录被改为 `SAVED`，未传备注却被清空，并自动创建两天后的提醒；这与测试用户“只更新结果、不改进度、不设置提醒”的要求冲突。

修复：未指定阶段时保留已有阶段，新记录仍默认 `SAVED`；未传备注保持原内容；诊断保存不再隐式预约提醒。

复测：通过模型再次调用工具，数据库和页面均显示匹配分 90、阶段 `APPLIED`、原备注保留、`nextActionTime=null`。修复前意外产生的那一条测试提醒已从隔离库与测试任务目录清理，未触发发送。

### 3. 简历建议和面评的事实边界

匹配模型曾在改写示例中给出未经实测的具体性能数字；面试首轮把未提问的 JUC 细节当成候选人不会。

修复：匹配 Prompt 要求未知指标使用实测占位符，不得写成已有经历；面试 Prompt 要求评价仅基于本轮问题与回答，未考察不能记为能力缺陷，追问后已纠正的认识须明确说明。

复测：匹配建议使用 `[实测 P95]` 等占位符；独立面试复测明确标记 JUC 为“未考察”，最终长期薄弱点中不包含 JUC。

## 模拟面试执行证据

- 首轮从工作台选择岗位，补充多行练习要求并开始。
- 故意给出浅回答后，真实调用 `evaluateAnswerAndAdvance`，阶段 0 仍为 `IN_PROGRESS`，模型继续追问。
- 回答原理、项目取舍和场景题后，阶段依次推进到 1、2、3，调用 `concludeInterviewWithScorecard`；首轮总评 84。
- 面评规则修复后进行独立复测，覆盖事务日志、Spring 事务代理边界、并发等待与重试。最终四维评分为 90／92／93／90，综合 91，四个阶段均为 `DONE`。
- `episodic-memory.yaml` 保存 5 条本轮 `weakness`，来源为 `mock-interview-oc-1`。这些是本次样例回答的模型判断，不是通用能力基准。

## 自动化与页面验证

`./mvnw install`：108 个测试通过，失败、错误、跳过均为 0。覆盖新增的单轮 Prompt 隔离、异常画像回退、长简历保留、投递进度保护和无隐式提醒等回归用例。最终面试 Prompt 另外安装并经真实模型复测。

浏览器最终验收：看板显示 90 分、已投递和原备注，最终检查没有新增页面运行异常。验收过程中工作区存在其他前端热更新，曾短暂出现开发资源 404 和助手收起；重新打开助手后，后端面试阶段继续保留，最终流程完成。本次没有修改或回滚这些并行前端改动。

后端健康检查 `UP`。前后端保留运行供预览：`http://localhost:3001/career` 与 `http://localhost:8087`。临时自动化浏览器在 `finally` 中关闭，并确认浏览器进程已退出。教程正文未修改，未部署。

## 本机证据

- `/tmp/jobclaw-real-flow-evidence/final-browser-transcript.json`：44 条可见对话及工具调用、最终看板记录。
- `/tmp/jobclaw-real-flow-evidence/real-match-board.png`：结果写回后的真实页面。
- `/tmp/jobclaw-real-flow-evidence/final-user.md`：模型重新采集的画像。
- `/tmp/jobclaw-real-flow-evidence/final-plan-notebook.json`：四阶段完成状态。
- `/tmp/jobclaw-real-flow-evidence/final-episodic-memory.yaml`：最终薄弱点。
- `/tmp/jobclaw-real-flow-evidence/model-usage-summary.json`：模型使用汇总。
- `/tmp/jobclaw-real-flow-all-tests.log`：全量测试日志。
- `/tmp/jobclaw-real-flow-final-startup.log`：最终运行日志。
