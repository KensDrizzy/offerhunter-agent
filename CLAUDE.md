# CLAUDE.md

@AGENTS.md

## Claude Code 补充约束

- 主规范统一维护在根目录 [AGENTS.md](AGENTS.md)，修改规则时只改 `AGENTS.md` 或对应子目录的局部 `AGENTS.md`，避免双份漂移。
- 修改具体子模块前，主动读取该目录的局部规范：[core/AGENTS.md](core/AGENTS.md)、[app/AGENTS.md](app/AGENTS.md)、[ui-react/AGENTS.md](ui-react/AGENTS.md)、[docs/AGENTS.md](docs/AGENTS.md)。
- 保持最小改动：不顺手为单实现 Service 抽接口，不添加未要求的兜底抽象层；遇到多模块 `0.0.1-SNAPSHOT` 解析失败先执行 `./mvnw -U -DskipTests install`。
- 严禁未经确认执行 `pnpm run deploy` 或重启已在运行的 `pnpm dev`。
