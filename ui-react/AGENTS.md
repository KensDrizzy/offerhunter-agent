# ui-react/AGENTS.md

本文件补充 `ui-react/` 前端的开发规范、构建陷阱与页面文案规则，与根目录 [AGENTS.md](../AGENTS.md) 配合使用。

## 运行与构建红线

- 技术栈：React 19、Next.js 15（静态导出）、TypeScript 5、TailwindCSS 3、shadcn/ui。
- `pnpm build` 通过 [scripts/build-static.mjs](scripts/build-static.mjs) 在隔离目录构建并输出到 `.next-build/`（不是 `out/`）。
- **禁止主动执行 `pnpm run deploy`**，不要提前把静态产物复制到 `app/src/main/resources/static/`，等用户确认本地效果后再部署。
- 用户通常已运行 `pnpm dev`（端口 3000），除非用户要求或确认服务不可用，不要主动重启。
- **静态检查陷阱**：[next.config.js](next.config.js) 中配置了 `eslint.ignoreDuringBuilds: true` 和 `typescript.ignoreBuildErrors: true`。`pnpm build` 通过不代表类型无错，改完代码必须额外执行 `npx tsc --noEmit`。

## TypeScript 与 React 编码规范

- 只写函数组件与 Hooks，不写类组件。
- 组件 Props 使用 `interface XxxProps`，禁止使用 `any`。
- `useState<T>` 显式声明泛型类型。
- 用联合类型配合 `as const` 代替 TypeScript `enum`。
- 样式使用 TailwindCSS 与 `cn()`（`clsx` + `tailwind-merge`），保持现有 shadcn/ui 风格。

## 页面与用户文案精简规则

适用于所有新增和修改的用户端页面、管理后台、弹窗、通知，以及后端配合返回给前端的文案：

- **界面自解释优先**：通过布局、准确名称、图标和明确状态表达功能。若需要一大段说明或操作教学才能看懂，先优化交互与命名，不靠堆文字补救。
- **页面直入主任务**：默认不加宣传口号、功能介绍侧栏、步骤教学、重复副标题、实现原理和只读配置摘要；已有字段、按钮或状态能表达的信息不再另写一段。
- **必须保留决策与恢复信息**：字段名、选填/必填、格式及大小限制、权限条件、真实进度、错误原因与处理入口、删除后果、费用及有效期、必要的来源说明。
- **图标与状态清晰**：关键或有歧义的操作保留短文字；纯图标按钮提供 `aria-label`，必要时加简短 tooltip，不用常驻长文解释图标；选中、禁用、加载状态须清晰可见。
- **真实反馈与空态**：提示只报告有效结果，不重复“成功 + 已成功”；空态用短状态加可用操作；失败不能伪装成空列表或成功；未实现的功能不放可点击占位入口。
- **可选能力三态区分**：明确区分“未启用”“已启用但暂无数据”和“加载失败”；禁用态据此禁用相关操作，真实失败保留原因与重试入口。

## 验证标准

在 `ui-react/` 目录下执行：

```bash
npx tsc --noEmit
```

静态检查通过后，在浏览器打开 `http://localhost:3000` 检查真实页面：覆盖桌面与手机布局、键盘操作、长文本溢出、空态、失败态与权限状态；删除页面说明后，确认用户仍能顺利完成主操作。
