"use client"

import Link from "next/link"
import { ArrowDown, ArrowUpRight, Bot, Braces, Code2, GitBranch, LayoutDashboard, Mic, Search, Sparkles, Target, Users } from "lucide-react"
import { Button } from "@/components/ui/button"
import { RECRUITMENT_BATCHES } from "@/lib/recruitment-batches"
import styles from "./RecruitmentHero.module.css"

interface RecruitmentHeroProps {
  onOpenAssistant: () => void
  activeBatch?: string
  onSelectBatch?: (batch: string) => void
  totalJobs?: number | null
}

const SERVICES = [
  { title: "岗位匹配", detail: "优势分析 · 差距诊断", href: "/career?view=match", icon: Target, tone: "blue" },
  { title: "模拟面试", detail: "岗位追问 · 回答复盘", href: "/career?view=interview", icon: Mic, tone: "indigo", vip: true },
  { title: "投递看板", detail: "收藏机会 · 跟进进度", href: "/career?view=applications", icon: LayoutDashboard, tone: "teal" },
  { title: "内推资源", detail: "企业内推 · 招聘机会", href: "/internal", icon: Users, tone: "cyan" },
] as const

const PRACTICES = [
  { title: "Agent 与 AI SaaS", detail: "SpringAI · LangGraph4J · OpenClaw 多租户 · AI SaaS", icon: Code2, tone: "blue" },
  { title: "检索与推理优化", detail: "Apache Lucene · RRF · Rerank · Prefix Cache", icon: Braces, tone: "cyan" },
  { title: "可靠性与评测", detail: "TCC 三阶段幂等 · OpenTelemetry GenAI 可观测 · Eval-Driven 离线基准评测", icon: GitBranch, tone: "slate" },
] as const

/** AI-GENERATED AIDEV-NOTE: 服务入口连接真实功能；技术成长展示项目已有实战方向。 */
export function RecruitmentHero({ onOpenAssistant, activeBatch = "", onSelectBatch, totalJobs }: RecruitmentHeroProps) {
  const jumpToBatch = (batchValue: string) => {
    const nextValue = activeBatch === batchValue ? "" : batchValue
    onSelectBatch?.(nextValue)
    document.getElementById("recruitment-search")?.scrollIntoView({ block: "start" })
  }

  return (
    <section className={styles.hero} aria-labelledby="recruitment-heading">
      <div className={styles.backdrop} aria-hidden="true" />
      <div className={styles.dotGrid} aria-hidden="true" />

      <div className={styles.main}>
        <div className={styles.copy}>
          <div className={styles.eyebrow}>
            <span className={styles.aiMark}>
              <Sparkles size={12} />
              AI 求职伙伴
            </span>
            <span>求职服务 × 技术成长</span>
          </div>

          <h1 id="recruitment-heading" className={styles.title} aria-label="你的未来，求职派会和你一起努力。">
            你的未来，
            <span>求职派会和你一起努力。</span>
          </h1>

          <p className={styles.subtitle}>
            校招与实习机会检索，串联岗位匹配、模拟面试与投递看板。
          </p>

          <div className={styles.actions}>
            <Button
              onClick={onOpenAssistant}
              className="h-11 gap-2 rounded-xl bg-gradient-to-b from-blue-600 to-blue-700 px-5 text-white shadow-[0_1px_2px_rgba(15,23,42,0.08),0_8px_20px_-6px_rgba(37,99,235,0.45)] hover:from-blue-700 hover:to-blue-800"
            >
              <Sparkles className="h-4 w-4" />
              求职助手
              <ArrowUpRight className="h-4 w-4" />
            </Button>
            <Button
              asChild
              variant="outline"
              className="h-11 gap-2 rounded-xl border-slate-200/90 bg-white/90 px-4 text-slate-700 shadow-[0_1px_2px_rgba(15,23,42,0.04)] hover:border-blue-200 hover:bg-white hover:text-blue-700"
            >
              <a href="#recruitment-search">
                浏览岗位
                {typeof totalJobs === "number" && totalJobs > 0 && (
                  <span className={styles.countBadge}>{totalJobs}</span>
                )}
                <ArrowDown className="h-4 w-4" />
              </a>
            </Button>
          </div>
        </div>

        <div className={styles.services}>
          <div className={styles.serviceHeading}>
            <span className={styles.bot}>
              <Bot size={21} />
            </span>
            <div>
              <h2>求职服务</h2>
              <span>JobClaw Multi-Agent</span>
            </div>
            <span className={styles.serviceMark}>
              <span className={styles.statusDot} aria-hidden="true" />
              陪你走好每一步
            </span>
          </div>

          <div className={styles.discovery}>
            <a href="#recruitment-search" className={styles.discoveryLead}>
              <span className={`${styles.icon} ${styles.blue}`}>
                <Search size={18} />
              </span>
              <div>
                <strong>
                  发现适合你的机会
                  <ArrowUpRight size={14} />
                </strong>
                <span className={styles.discoverySub}>校园招聘 · 暑期与日常实习</span>
              </div>
            </a>
            <div className={styles.batchPills} role="group" aria-label="快捷届别筛选">
              {RECRUITMENT_BATCHES.map(batch => {
                const isSelected = activeBatch === batch.value
                return (
                  <button
                    key={batch.value}
                    type="button"
                    aria-pressed={isSelected}
                    onClick={() => jumpToBatch(batch.value)}
                    className={`${styles.batchPill} ${isSelected ? styles.batchPillActive : ""}`}
                  >
                    {batch.label}
                  </button>
                )
              })}
            </div>
          </div>

          <div className={styles.serviceGrid}>
            {SERVICES.map(({ title, detail, href, icon: Icon, tone, ...service }) => (
              <Link key={title} href={href} className={`${styles.service} ${styles[tone]}`}>
                <span className={`${styles.icon} ${styles[tone]}`}>
                  <Icon size={18} />
                </span>
                <div className="min-w-0">
                  <strong>
                    {title}
                    {"vip" in service && <small>VIP</small>}
                  </strong>
                  <span>{detail}</span>
                </div>
                <ArrowUpRight className={styles.serviceArrow} size={14} />
              </Link>
            ))}
          </div>
        </div>
      </div>

      <div className={styles.growth}>
        <div className={styles.growthHeading}>
          <span>技术成长</span>
          <strong>从源码到实战</strong>
        </div>
        <div className={styles.practices}>
          {PRACTICES.map(({ title, detail, icon: Icon, tone }) => (
            <div key={title} className={styles.practice}>
              <span className={`${styles.practiceIcon} ${styles[tone]}`}>
                <Icon size={16} />
              </span>
              <div className="min-w-0">
                <h3>{title}</h3>
                <p>{detail}</p>
              </div>
            </div>
          ))}
        </div>
      </div>
    </section>
  )
}
