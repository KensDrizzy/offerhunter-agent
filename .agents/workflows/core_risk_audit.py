"""
可复用的核心业务代码风险并行审查工作流（Antigravity run_workflow 脚本）。

功能：
1. Discover：扫描指定业务目录下的源码文件（默认过滤测试与构建目录）。
2. Audit：使用 flash 模型分批并行审查每个文件是否存在：
   - 未关闭的资源（UNCLOSED_RESOURCE）
   - 吞掉异常（SWALLOWED_EXCEPTION）
   - 隐蔽的空指针风险（HIDDEN_NPE）
   按固定 JSON 结构返回风险等级、风险类别、行号与一句话结论。
3. Aggregate：按 HIGH -> MEDIUM -> LOW -> NONE 顺序汇总排查清单，可选写出 Markdown 报告。

复用方式（通过 run_workflow 工具的 Args 传入参数，所有参数均可选）：
{
    "target_dirs": ["agents"],           # 要扫描的相对目录列表，默认 ["agents"]
    "extensions": [".java"],             # 源码后缀，默认 [".java"]
    "include_tests": false,              # 是否包含测试目录，默认 false
    "exclude_filenames": ["package-info.java"],
    "batch_size": 12,                    # 单批并行 agent 数量，默认 12
    "model": "flash",                    # 审查模型档位，默认 "flash"
    "output_report": ""                  # 可选，将 Markdown 清单写入相对/绝对路径
}
"""

import json
from pathlib import Path

_args = globals().get("args") or {}

TARGET_DIRS = _args.get("target_dirs") or ["agents"]
EXTENSIONS = tuple(_args.get("extensions") or [".java"])
INCLUDE_TESTS = bool(_args.get("include_tests", False))
EXCLUDE_FILENAMES = set(_args.get("exclude_filenames") or ["package-info.java"])
BATCH_SIZE = max(1, int(_args.get("batch_size", 12)))
MODEL = _args.get("model") or "flash"
OUTPUT_REPORT = _args.get("output_report") or ""
MAX_INLINE_CHARS = 36000

SKIP_DIR_NAMES = {
    ".git",
    "target",
    "build",
    "out",
    "node_modules",
    ".next",
    ".idea",
    "__pycache__",
}

RISK_ORDER = {"HIGH": 0, "MEDIUM": 1, "LOW": 2, "NONE": 3, "ERROR": 4}
RISK_LABEL = {
    "HIGH": "高危 (HIGH)",
    "MEDIUM": "中危 (MEDIUM)",
    "LOW": "低危 (LOW)",
    "NONE": "无明显风险 (NONE)",
    "ERROR": "审查异常 (ERROR)",
}
CATEGORY_LABEL = {
    "UNCLOSED_RESOURCE": "未关闭资源",
    "SWALLOWED_EXCEPTION": "吞掉异常",
    "HIDDEN_NPE": "隐蔽空指针",
}

AUDIT_SCHEMA = {
    "type": "object",
    "properties": {
        "file": {
            "type": "string",
            "description": "被审查文件的相对路径",
        },
        "risk_level": {
            "type": "string",
            "enum": ["HIGH", "MEDIUM", "LOW", "NONE"],
            "description": "该文件的最高风险等级",
        },
        "categories": {
            "type": "array",
            "items": {
                "type": "string",
                "enum": ["UNCLOSED_RESOURCE", "SWALLOWED_EXCEPTION", "HIDDEN_NPE"],
            },
            "description": "命中的风险类别，无风险时为空数组",
        },
        "lines": {
            "type": "array",
            "items": {"type": "integer"},
            "description": "对应问题所在源码行号列表，无风险时为空数组",
        },
        "summary": {
            "type": "string",
            "description": "一句话结论（中文，不超过90字），点出关键行号、方法或变量及风险原因；无风险则简述未发现三类问题",
        },
    },
    "required": ["file", "risk_level", "categories", "lines", "summary"],
}


def discover_source_files(root: Path) -> list[str]:
    found: list[str] = []
    seen: set[str] = set()

    for raw_dir in TARGET_DIRS:
        base = (root / raw_dir).resolve()
        if not base.exists():
            log(f"[WARN] 目录不存在，已跳过: {raw_dir}")
            continue
        if base.is_file():
            candidates = [base]
        else:
            candidates = sorted(base.rglob("*"))

        for path in candidates:
            if not path.is_file():
                continue
            if path.name in EXCLUDE_FILENAMES or not path.name.endswith(EXTENSIONS):
                continue
            try:
                rel = path.relative_to(root.resolve())
            except ValueError:
                rel = path

            parts = set(rel.parts)
            if parts & SKIP_DIR_NAMES:
                continue
            if not INCLUDE_TESTS and ("test" in parts or "tests" in parts):
                continue

            rel_str = rel.as_posix()
            if rel_str not in seen:
                seen.add(rel_str)
                found.append(rel_str)

    found.sort()
    return found


def build_numbered_source(file_path: Path) -> tuple[str, bool]:
    text = file_path.read_text(encoding="utf-8", errors="replace")
    lines = text.splitlines()
    numbered = "\n".join(f"{idx}: {line}" for idx, line in enumerate(lines, start=1))
    if len(numbered) <= MAX_INLINE_CHARS:
        return numbered, True
    return "", False


def build_prompt(rel_path: str, abs_path: Path) -> str:
    numbered_src, inlined = build_numbered_source(abs_path)

    source_section = (
        f"以下是该文件的完整源码（每行前缀为真实行号，无需再调用 read_file，直接审查后调用 finish 返回结果）：\n\n```java\n{numbered_src}\n```"
        if inlined
        else f"该文件较长，请使用 read_file 读取 `{abs_path}`（必要时分段读取），完成后调用 finish 返回结果。"
    )

    return f"""审查源码文件：`{rel_path}`

你是严谨的 Java/后端静态代码审查专家，只关注以下三类缺陷，切勿泛泛而谈或误报：
1. UNCLOSED_RESOURCE（未关闭的资源）：InputStream/OutputStream/Reader/Writer/Connection/Statement/ResultSet/HttpClient/Response/Browser/Page/Channel/IndexWriter/Directory/Files.lines/Files.walk 等 I/O 或系统资源未用 try-with-resources 或 finally 正确关闭，或存在异常路径泄漏。注意：普通内存集合的 Collection.stream() 不是需要关闭的系统资源，Spring 注入的单例 Bean 由容器管理，切勿误报。
2. SWALLOWED_EXCEPTION（吞掉异常）：空 catch 块、catch 中仅打印或忽略却静默返回成功/错误状态、捕获 Exception/Throwable 吞掉核心业务失败信号，或捕获 InterruptedException 后未调用 Thread.currentThread().interrupt() 恢复中断状态。注意：非关键兜底路径明确记录日志并返回合理默认值的，最多判 LOW 或 NONE。
3. HIDDEN_NPE（隐蔽的空指针风险）：未判空即链式调用（如外部调用返回值、Map.get()、Optional.get()、JSON 解析结果、JPA 查询结果、包装类型自动拆箱、可空字段直接解引用等）。注意：已有明确非空校验、构造保证或 Objects.requireNonNull 保护的不要误报。

风险分级标准：
- HIGH：高危。线上容易触发，且会导致资源/句柄泄漏、核心流程静默失败/数据异常，或高概率 NPE 导致请求崩溃。
- MEDIUM：中危。在异常输入、外部服务返回空值或特定边界分支下会触发上述三类问题之一。
- LOW：低危。防御性欠缺或次要分支存在轻微隐患。
- NONE：无明显风险（例如纯实体/配置/枚举，或代码已做好关闭、异常处理与空值保护）。

输出要求：
- file 字段必须严格填写：`{rel_path}`
- risk_level 取该文件命中的最高风险等级；若无问题则填 NONE，categories 和 lines 为空数组
- summary 必须是严格一句话中文结论（不超过 90 字），有风险时必须写明行号、方法或变量名以及具体风险；禁止空话和夸张措辞
- 只做只读分析，不要修改任何文件

{source_section}
"""


root = Path.cwd()

phase("Discover")
files = discover_source_files(root)
log(f"目标目录: {TARGET_DIRS}，共发现 {len(files)} 个源码文件（批大小={BATCH_SIZE}，模型={MODEL}）")
if not files:
    print(json.dumps({"total": 0, "results": []}, ensure_ascii=False, indent=2))
    raise SystemExit(0)


phase("Audit")


async def audit_one(rel_path: str) -> dict:
    abs_path = root / rel_path
    prompt = build_prompt(rel_path, abs_path)
    short_name = Path(rel_path).name
    try:
        res = await agent(
            prompt,
            schema=AUDIT_SCHEMA,
            role=f"Audit {short_name}",
            model=MODEL,
        )
        res["file"] = rel_path
        return res
    except Exception as exc:
        return {
            "file": rel_path,
            "risk_level": "ERROR",
            "categories": [],
            "lines": [],
            "summary": f"审查执行失败：{exc}",
        }


batches = [files[i : i + BATCH_SIZE] for i in range(0, len(files), BATCH_SIZE)]
total_batches = len(batches)
batch_index = 0


async def run_batch(batch: list[str]) -> list[dict]:
    global batch_index
    batch_index += 1
    log(f"正在并行审查第 {batch_index}/{total_batches} 批（{len(batch)} 个文件）...")
    batch_results = await parallel(batch, audit_one)
    high_cnt = sum(1 for r in batch_results if r.get("risk_level") == "HIGH")
    med_cnt = sum(1 for r in batch_results if r.get("risk_level") == "MEDIUM")
    log(f"第 {batch_index}/{total_batches} 批完成：高危 {high_cnt}，中危 {med_cnt}")
    return batch_results


nested_results = await pipeline(batches, run_batch)
all_results = [item for group in nested_results for item in group]


phase("Aggregate")
all_results.sort(key=lambda r: (RISK_ORDER.get(r.get("risk_level", "ERROR"), 99), r.get("file", "")))

counts = {lvl: 0 for lvl in ["HIGH", "MEDIUM", "LOW", "NONE", "ERROR"]}
cat_counts = {cat: 0 for cat in ["UNCLOSED_RESOURCE", "SWALLOWED_EXCEPTION", "HIDDEN_NPE"]}
for r in all_results:
    lvl = r.get("risk_level", "ERROR")
    counts[lvl] = counts.get(lvl, 0) + 1
    for c in r.get("categories") or []:
        if c in cat_counts:
            cat_counts[c] += 1

log(
    f"汇总完成：共审查 {len(all_results)} 个文件 | "
    f"高危 {counts['HIGH']} | 中危 {counts['MEDIUM']} | 低危 {counts['LOW']} | "
    f"无风险 {counts['NONE']} | 异常 {counts['ERROR']}"
)

md_lines = [
    "# 核心业务源码风险排查清单",
    "",
    f"- 扫描目录：`{', '.join(TARGET_DIRS)}`",
    f"- 审查文件数：{len(all_results)}（高危 {counts['HIGH']} / 中危 {counts['MEDIUM']} / 低危 {counts['LOW']} / 无风险 {counts['NONE']} / 异常 {counts['ERROR']}）",
    f"- 风险类型分布：未关闭资源 {cat_counts['UNCLOSED_RESOURCE']} 处文件、吞掉异常 {cat_counts['SWALLOWED_EXCEPTION']} 处文件、隐蔽空指针 {cat_counts['HIDDEN_NPE']} 处文件",
    "",
]

for lvl in ["HIGH", "MEDIUM", "LOW", "ERROR"]:
    group = [r for r in all_results if r.get("risk_level") == lvl]
    if not group:
        continue
    md_lines.append(f"## {RISK_LABEL[lvl]}（{len(group)}）")
    md_lines.append("")
    md_lines.append("| 文件 | 风险类型 | 行号 | 一句话结论 |")
    md_lines.append("| --- | --- | --- | --- |")
    for r in group:
        cats = "、".join(CATEGORY_LABEL.get(c, c) for c in (r.get("categories") or [])) or "-"
        lines_str = ", ".join(str(x) for x in (r.get("lines") or [])) or "-"
        summary = str(r.get("summary", "")).replace("|", "\\|").replace("\n", " ")
        md_lines.append(f"| `{r['file']}` | {cats} | {lines_str} | {summary} |")
    md_lines.append("")

none_group = [r for r in all_results if r.get("risk_level") == "NONE"]
if none_group:
    md_lines.append(f"## {RISK_LABEL['NONE']}（{len(none_group)}）")
    md_lines.append("")
    for r in none_group:
        md_lines.append(f"- `{r['file']}`：{r.get('summary', '')}")
    md_lines.append("")

markdown_report = "\n".join(md_lines)

if OUTPUT_REPORT:
    report_path = Path(OUTPUT_REPORT)
    if not report_path.is_absolute():
        report_path = root / report_path
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(markdown_report, encoding="utf-8")
    log(f"排查清单已保存至: {report_path}")

payload = {
    "target_dirs": TARGET_DIRS,
    "total": len(all_results),
    "counts": counts,
    "category_counts": cat_counts,
    "results": all_results,
}

print("=== JSON_SUMMARY_START ===")
print(json.dumps(payload, ensure_ascii=False, indent=2))
print("=== JSON_SUMMARY_END ===")
print()
print("=== MARKDOWN_REPORT_START ===")
print(markdown_report)
print("=== MARKDOWN_REPORT_END ===")
