# docs/AGENTS.md

本文件补充 `docs/` 目录下技术文章、教程、审查、简历包装与对外术语规范，与根目录 [AGENTS.md](../AGENTS.md) 配合使用。

## 审查与改稿协作原则

- **先查证再落笔**：`sucai.md` 或客户简报是角度和覆盖要求，不是事实来源。所有架构、配置、路径、版本号和运行机制必须回到真实代码、官方文档或实测结果核对。
- **审查不越权**：用户只问“有没有明显错误”“有没有原则性错误”时，先列出具体问题行、风险点与建议改法，不要修改文稿；用户明确要求只提建议时，保持 suggestion-only 直到用户同意落盘。
- **窄范围清理不重写**：用户要求“修引号 / 标点 / 润一下”时，只清理正文内容，不做结构重写，不动代码块、JSON、URL、配置键、命令和字面量。
- **标点与排版**：非代码中文正文优先使用中文全角标点；文章和教程以 Markdown 源文件及实际渲染预览为准。
- **配图核验**：涉及配图、截图或封面任务时，核对 `docs/imgs/` 文件存在性、文章插入位置与渲染后的页面效果。

## 技术表达与模型版本引用

- 解释 JobClaw 或 AI Agent 机制时，保留 CoT、ReAct、Prompt、context management、Spring AI、LangGraph4J、SmartWindowChatMemory、Liquibase 等具体技术抓手，不写成空泛表述。
- **项目内置模型如实写**：引用求职派配置中的具体模型时，以 [application.yml](../app/src/main/resources/application.yml) 为准（如默认文本与多模态 `deepseek#deepseek-flash`、旗舰文本 `deepseek#deepseek-v4-pro`，协议子模块 `providers/{openai, gemini, anthropic}`，旧版 `providers/ali` 与 `zhipu` 已下线）。
- **泛指主流模型以当前最新一代为准**：正文中泛指当前主流模型（Anthropic / OpenAI / Google / DeepSeek / 通义千问等）时，使用成稿时各家官方最新主力版本，不引用已淘汰的旧代型号（如 GPT-4 / Claude 3.5），不确定时核对官方文档而非沿用过期清单。

## 统一术语与业务规范（文章、教程与注释共用）

| 统一写法 | 避免混用 |
|---|---|
| `Agent` | 智能体 |
| `Harness` | 运行时内核 |
| `Agent Loop` | ReAct 循环 |
| `Context Engineering` | 上下文工程（正文可结合语境解释，英文术语保持一致） |
| `Prefix Cache` | Prefix Prompt Caching |
| `Checkpoint` | 检查点 |
| `安全围栏` | 安全护栏 |
| `两级模型路由与故障切换`（免费 / VIP） | 多级路由 / 简单降级 |
| `TCC 三阶段（预占 / 结算 / 释放）Token 额度账务` | 冲正 |
| `岗位匹配度诊断`（关键词路由保留“人岗匹配”兼容） | 岗位打分 / 岗位评估 |
| VIP 模拟面试四阶段：`八股问答 -> 项目深挖 -> 场景设计 -> 综合复盘` | 随意改写阶段名称或顺序 |
| Java `构造方法`、模型 `供应商` | 构造器、提供商 |

Lucene 混合检索自定义二元分词器保留 `C++`、`C#`、`.NET` 带符号技术栈词项。

## 简历与项目包装规则

- 面向招聘者写 JobClaw 经历时，按“技术栈 -> 解决的问题 -> 落地的业务 -> 可验证的量化结果”组织。
- 对外保留业界可识别技术栈：Java 21、Spring Boot 4、Spring AI、LangGraph4J、Reactor、YAML、MySQL 8、WebSocket、Liquibase。
- 避免在最终简历文案中暴露内部自定义类名（内部类名仅作事实核验依据）。
- 重点突出核心亮点：Context Engineering 与 Prefix Cache、两级模型路由与故障切换、长对话摘要压缩、三层用户画像文档注入、TCC 三阶段 Token 额度账务、Apache Lucene 混合检索（BM25 + HNSW + RRF + 重排）。
