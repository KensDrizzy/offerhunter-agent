"use client"

import { useConfigLoader } from "@/hooks/useConfigLoader"
import { QueryFeedback } from "@/components/ui/query-feedback"
import { useEffect, useState } from "react"
import { JobCareerActions } from "@/components/career/JobCareerActions"
import Link from "next/link"
import { useRouter } from "next/navigation"
import {
  ArrowUpRight,
  BriefcaseBusiness,
  Building2,
  CalendarClock,
  ChevronDown,
  GraduationCap,
  LayoutList,
  ListFilter,
  LockKeyhole,
  MapPin,
  RotateCcw,
  Search,
  Table2,
  X,
} from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { TablePagination } from "@/components/ui/table-pagination"
import { fetchJobList, type GlobalConfigItemValue } from "@/lib/api"
import { getConfigValue } from "@/lib/config"
import { useLoginModal } from "@/hooks/useLoginModal"
import { RecruitmentHero } from "./RecruitmentHero"
import { OPEN_JOB_ASSISTANT_EVENT } from "@/lib/chat-events"
import { RECRUITMENT_BATCHES } from "@/lib/recruitment-batches"
import { useLoginUser } from "@/hooks/useLoginUser"

interface Recruitment {
  id: number
  companyName: string
  companyType: string
  companyIndustry: string
  jobLocation: string
  recruitmentType: string
  recruitmentTarget: string
  position: string
  lastUpdatedTime: string
  deadline: string
}

interface Filters {
  companyName: string
  jobLocation: string
  position: string
  companyType: string
  batch: string
  companyIndustry: string
}

interface JobBoardProps {
  internship?: boolean
}

interface FilterOption {
  value: string
  label: string
}

const EMPTY: Filters = {
  companyName: "",
  jobLocation: "",
  position: "",
  companyType: "",
  batch: "",
  companyIndustry: "",
}

const MONOGRAM_PALETTES = [
  "bg-blue-50 text-blue-700 ring-blue-200/70",
  "bg-indigo-50 text-indigo-700 ring-indigo-200/70",
  "bg-teal-50 text-teal-700 ring-teal-200/70",
  "bg-sky-50 text-sky-700 ring-sky-200/70",
  "bg-slate-100 text-slate-700 ring-slate-200/80",
] as const

const PROTECTED_SLASH_TERMS = [
  "C/C++",
  "B/S",
  "C/S",
  "UI/UX",
  "AI/ML",
  "AR/VR",
  "CI/CD",
  "I/O",
  "TCP/IP",
]

function getCompanyPalette(name?: string) {
  if (!name) return MONOGRAM_PALETTES[0]
  let hash = 0
  for (let i = 0; i < name.length; i++) {
    hash = (hash * 31 + name.charCodeAt(i)) >>> 0
  }
  return MONOGRAM_PALETTES[hash % MONOGRAM_PALETTES.length]
}

// AI-GENERATED AIDEV-NOTE: 保护常见复合技术词后再拆分多岗位字符串，避免误拆 C/C++ 等名称。
function parsePositions(raw?: string): string[] {
  if (!raw) return []
  let masked = raw.trim()
  if (!masked) return []
  PROTECTED_SLASH_TERMS.forEach((term, index) => {
    masked = masked.replaceAll(term, `__TERM_${index}__`)
  })
  const parts = masked
    .split(/[,，、;；|\n/]+/)
    .map(token => {
      let restored = token.trim()
      PROTECTED_SLASH_TERMS.forEach((term, index) => {
        restored = restored.replaceAll(`__TERM_${index}__`, term)
      })
      return restored
    })
    .filter(Boolean)
  return Array.from(new Set(parts))
}

const dateLabel = (value?: string) =>
  value?.replace(/年|月/g, ".").replace(/日/g, "").split("T")[0] || "日期待补充"

/** AI-GENERATED AIDEV-NOTE: 批次支持快捷切换，文本筛选提交生效，保留旧实习入口。 */
export function JobBoard({ internship = false }: JobBoardProps) {
  const initialFilters: Filters = { ...EMPTY, batch: internship ? "2028-summer" : "" }
  const [draft, setDraft] = useState<Filters>(initialFilters)
  const [query, setQuery] = useState<Filters>(initialFilters)
  const [page, setPage] = useState<number>(1)
  const [size, setSize] = useState<number>(10)
  const [rows, setRows] = useState<Recruitment[]>([])
  const [total, setTotal] = useState<number>(0)
  const [baseTotal, setBaseTotal] = useState<number | null>(null)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>("")
  const [locked, setLocked] = useState<boolean>(false)
  const [advanced, setAdvanced] = useState<boolean>(false)
  const [view, setView] = useState<"list" | "table">("list")
  const [companyTypes, setCompanyTypes] = useState<GlobalConfigItemValue[]>([])
  const { userInfo } = useLoginUser()
  const { setLoginOpen } = useLoginModal()
  const router = useRouter()
  const configState = useConfigLoader(() => getConfigValue("oc", "CompanyTypeEnum").then(setCompanyTypes))

  useEffect(() => {
    let active = true
    setLoading(true)
    setError("")
    const { batch, ...fields } = query
    const selectedBatch = RECRUITMENT_BATCHES.find(item => item.value === batch)
    const params = Object.fromEntries(Object.entries(fields).filter(([, value]) => value && value !== "all"))
    fetchJobList({
      ...params,
      ...(selectedBatch
        ? { recruitmentTarget: selectedBatch.graduationYear, recruitmentType: selectedBatch.recruitmentType }
        : {}),
      page,
      size,
    })
      .then(data => {
        if (!active) return
        // AI-GENERATED AIDEV-NOTE: 岗位减少导致页码越界时，重新读取最后一个有效页。
        const lastPage = Math.max(1, Math.ceil(data.total / size))
        if (page > lastPage) {
          setPage(lastPage)
          return
        }
        setRows(data.list)
        setTotal(data.total)
        setLocked(data.locked)
        if (!batch && Object.keys(params).length === 0) {
          setBaseTotal(data.total)
        }
      })
      .catch(err => {
        if (active) setError(err instanceof Error ? err.message : "暂时无法加载招聘信息")
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [query, page, size])

  const reset = () => {
    setDraft(EMPTY)
    setQuery({ ...EMPTY })
    setPage(1)
  }

  const selectBatch = (nextBatch: string) => {
    const normalized = nextBatch === "all" ? "" : nextBatch
    setDraft(prev => ({ ...prev, batch: normalized }))
    setQuery(prev => ({ ...prev, batch: normalized }))
    setPage(1)
  }

  const removeFilter = (key: keyof Filters) => {
    setDraft(prev => ({ ...prev, [key]: "" }))
    setQuery(prev => ({ ...prev, [key]: "" }))
    setPage(1)
  }

  const changePage = (nextPage: number) => {
    setPage(nextPage)
    document.getElementById("job-results")?.scrollIntoView({ block: "start" })
  }

  const openMembership = () => (userInfo ? router.push("/user?tab=vip") : setLoginOpen(true))

  const hasAdvancedFilters = [draft.companyType, draft.companyIndustry].some(value => value && value !== "all")

  const activeFilterTags: { key: keyof Filters; label: string }[] = []
  if (query.batch) {
    const found = RECRUITMENT_BATCHES.find(item => item.value === query.batch)
    if (found) activeFilterTags.push({ key: "batch", label: found.label })
  }
  if (query.companyName) activeFilterTags.push({ key: "companyName", label: `公司：${query.companyName}` })
  if (query.position) activeFilterTags.push({ key: "position", label: `岗位：${query.position}` })
  if (query.jobLocation) activeFilterTags.push({ key: "jobLocation", label: `地点：${query.jobLocation}` })
  if (query.companyType && query.companyType !== "all") {
    activeFilterTags.push({ key: "companyType", label: `类型：${query.companyType}` })
  }
  if (query.companyIndustry) activeFilterTags.push({ key: "companyIndustry", label: `行业：${query.companyIndustry}` })

  const select = (key: "companyType" | "batch", label: string, options: FilterOption[]) => (
    <Select
      disabled={key === "companyType" && (configState.loading || Boolean(configState.error))}
      value={draft[key] || "all"}
      onValueChange={value => setDraft(prev => ({ ...prev, [key]: value === "all" ? "" : value }))}
    >
      <SelectTrigger
        aria-label={label}
        className="h-10 rounded-xl border-slate-200/85 bg-slate-50/55 text-slate-700 transition-colors hover:bg-white focus:bg-white"
      >
        <SelectValue />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value="all">全部{label}</SelectItem>
        {options.map(option => (
          <SelectItem key={option.value} value={option.value}>
            {option.label}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  )

  return (
    <div className="job-board mx-auto max-w-7xl px-4 py-6 sm:px-8 sm:py-8">
      <RecruitmentHero
        activeBatch={query.batch}
        onSelectBatch={selectBatch}
        totalJobs={baseTotal ?? (!loading && !error ? total : null)}
        onOpenAssistant={() => {
          if (!userInfo) {
            setLoginOpen(true)
            return
          }
          window.dispatchEvent(new Event(OPEN_JOB_ASSISTANT_EVENT))
        }}
      />

      {configState.error && <QueryFeedback {...configState} />}

      <form
        id="recruitment-search"
        className="scroll-mt-24 mb-5 rounded-2xl border border-slate-200/85 bg-white p-4 shadow-[0_1px_3px_rgba(15,23,42,0.03),0_10px_28px_-18px_rgba(15,23,42,0.08)] sm:p-5"
        onSubmit={e => {
          e.preventDefault()
          setQuery({ ...draft })
          setPage(1)
        }}
      >
        <div className="mb-3.5 flex flex-wrap items-center justify-between gap-3">
          <div
            role="group"
            aria-label="招聘批次筛选"
            className="inline-flex max-w-full flex-wrap items-center gap-1 rounded-xl border border-slate-200/75 bg-slate-100/75 p-1"
          >
            <button
              type="button"
              aria-pressed={!query.batch}
              onClick={() => selectBatch("")}
              className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                !query.batch
                  ? "bg-white text-slate-900 shadow-[0_1px_2px_rgba(15,23,42,0.06)] ring-1 ring-slate-900/5"
                  : "text-slate-600 hover:text-slate-900"
              }`}
            >
              全部机会
            </button>
            {RECRUITMENT_BATCHES.map(batch => {
              const active = query.batch === batch.value
              return (
                <button
                  key={batch.value}
                  type="button"
                  aria-pressed={active}
                  onClick={() => selectBatch(batch.value)}
                  className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                    active
                      ? "bg-white text-blue-700 shadow-[0_1px_2px_rgba(15,23,42,0.06)] ring-1 ring-slate-900/5"
                      : "text-slate-600 hover:text-slate-900"
                  }`}
                >
                  {batch.label}
                </button>
              )
            })}
          </div>

          <span className="text-xs tabular-nums text-slate-500">
            {loading ? "正在加载…" : error ? "—" : `共 ${total} 条招聘`}
          </span>
        </div>

        <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-[minmax(0,1.15fr)_minmax(0,1.25fr)_minmax(0,0.85fr)_auto]">
          <div className="relative">
            <Building2 className="pointer-events-none absolute left-3.5 top-3 h-4 w-4 text-slate-400" />
            <Input
              aria-label="公司名称"
              className="h-10 rounded-xl border-slate-200/85 bg-slate-50/55 pl-10 transition-colors hover:bg-white focus:bg-white"
              placeholder="搜索公司名称"
              value={draft.companyName}
              onChange={e => setDraft({ ...draft, companyName: e.target.value })}
            />
          </div>
          <div className="relative">
            <BriefcaseBusiness className="pointer-events-none absolute left-3.5 top-3 h-4 w-4 text-slate-400" />
            <Input
              aria-label="岗位名称"
              className="h-10 rounded-xl border-slate-200/85 bg-slate-50/55 pl-10 transition-colors hover:bg-white focus:bg-white"
              placeholder="岗位关键词，如 Java、产品、算法"
              value={draft.position}
              onChange={e => setDraft({ ...draft, position: e.target.value })}
            />
          </div>
          <div className="relative">
            <MapPin className="pointer-events-none absolute left-3.5 top-3 h-4 w-4 text-slate-400" />
            <Input
              aria-label="工作地点"
              className="h-10 rounded-xl border-slate-200/85 bg-slate-50/55 pl-10 transition-colors hover:bg-white focus:bg-white"
              placeholder="工作地点，如 杭州、全国"
              value={draft.jobLocation}
              onChange={e => setDraft({ ...draft, jobLocation: e.target.value })}
            />
          </div>
          <div className="flex items-center gap-1.5 sm:col-span-2 lg:col-span-1">
            <Button
              type="submit"
              className="h-10 flex-1 rounded-xl bg-blue-600 px-5 shadow-sm shadow-blue-600/15 hover:bg-blue-700 sm:flex-none"
            >
              <Search className="h-4 w-4" />
              搜索
            </Button>
            <Button
              type="button"
              variant="outline"
              className="h-10 rounded-xl border-slate-200/85 bg-white px-3 text-slate-600 hover:bg-slate-50 hover:text-slate-900"
              onClick={() => setAdvanced(!advanced)}
              aria-expanded={advanced}
              aria-controls="advanced-recruitment-filters"
            >
              <ListFilter className="hidden h-4 w-4 sm:block" />
              更多筛选
              {hasAdvancedFilters && (
                <span className="h-1.5 w-1.5 rounded-full bg-blue-600" aria-label="有更多筛选条件" />
              )}
              <ChevronDown className={`h-4 w-4 transition-transform ${advanced ? "rotate-180" : ""}`} />
            </Button>
            <Button
              type="button"
              variant="ghost"
              className="h-10 rounded-xl px-2.5 text-slate-500 hover:bg-slate-100 hover:text-slate-900"
              onClick={reset}
            >
              <RotateCcw className="h-3.5 w-3.5 sm:hidden" />
              <span>重置</span>
            </Button>
          </div>
        </div>

        {advanced && (
          <div
            id="advanced-recruitment-filters"
            className="mt-3.5 grid gap-2.5 border-t border-slate-100 pt-3.5 sm:grid-cols-2 lg:grid-cols-3"
          >
            {select("batch", "招聘批次", RECRUITMENT_BATCHES)}
            {select(
              "companyType",
              "公司类型",
              companyTypes.map(option => ({ value: String(option.intro), label: String(option.intro) }))
            )}
            <Input
              aria-label="所属行业"
              className="h-10 rounded-xl border-slate-200/85 bg-slate-50/55 transition-colors hover:bg-white focus:bg-white"
              placeholder="所属行业，如 互联网、金融、新能源"
              value={draft.companyIndustry}
              onChange={e => setDraft({ ...draft, companyIndustry: e.target.value })}
            />
          </div>
        )}
      </form>

      <div id="job-results" className="mb-3.5 flex scroll-mt-20 flex-wrap items-center justify-between gap-3">
        <div className="flex min-w-0 flex-1 flex-wrap items-center gap-2">
          {activeFilterTags.map(tag => (
            <button
              key={tag.key}
              type="button"
              onClick={() => removeFilter(tag.key)}
              aria-label={`移除筛选 ${tag.label}`}
              className="inline-flex items-center gap-1 rounded-full border border-blue-200/80 bg-blue-50/80 px-2.5 py-1 text-xs font-medium text-blue-700 transition-colors hover:bg-blue-100/80"
            >
              <span className="max-w-44 truncate">{tag.label}</span>
              <X className="h-3 w-3 shrink-0" />
            </button>
          ))}

          {locked && !loading && !error && rows.length > 0 && (
            <div className="inline-flex flex-wrap items-center gap-x-2 gap-y-1 rounded-full border border-slate-200/85 bg-white px-3 py-1 text-xs text-slate-600 shadow-2xs">
              <LockKeyhole className="h-3.5 w-3.5 text-amber-600" />
              <span>
                当前预览 {rows.length} 条，完整招聘需会员权限
              </span>
              <button
                type="button"
                onClick={openMembership}
                className="font-semibold text-blue-600 hover:text-blue-700 hover:underline"
              >
                {userInfo ? "查看权益" : "登录查看"}
              </button>
            </div>
          )}
        </div>

        <div
          role="group"
          aria-label="岗位显示方式"
          className="ml-auto inline-flex items-center gap-0.5 rounded-xl border border-slate-200/85 bg-white p-1 shadow-[0_1px_2px_rgba(15,23,42,0.03)]"
        >
          <Button
            type="button"
            size="sm"
            variant="ghost"
            className={
              view === "list"
                ? "h-7 rounded-lg bg-blue-50 px-2.5 text-xs font-medium text-blue-700 hover:bg-blue-100/80"
                : "h-7 rounded-lg px-2.5 text-xs text-slate-500 hover:text-slate-900"
            }
            aria-pressed={view === "list"}
            onClick={() => setView("list")}
          >
            <LayoutList className="h-3.5 w-3.5" />
            列表
          </Button>
          <Button
            type="button"
            size="sm"
            variant="ghost"
            className={
              view === "table"
                ? "h-7 rounded-lg bg-blue-50 px-2.5 text-xs font-medium text-blue-700 hover:bg-blue-100/80"
                : "h-7 rounded-lg px-2.5 text-xs text-slate-500 hover:text-slate-900"
            }
            aria-pressed={view === "table"}
            onClick={() => setView("table")}
          >
            <Table2 className="h-3.5 w-3.5" />
            表格
          </Button>
        </div>
      </div>

      {error ? (
        <div role="alert" className="empty-panel">
          <p>{error}</p>
          <Button className="mt-4 rounded-xl" onClick={() => setQuery({ ...query })}>
            重新加载
          </Button>
        </div>
      ) : loading ? (
        <div aria-label="正在加载招聘信息" className="space-y-3">
          {[0, 1, 2].map(i => (
            <div key={i} className="h-40 animate-pulse rounded-2xl border border-slate-200/70 bg-white" />
          ))}
        </div>
      ) : !rows.length ? (
        <div className="empty-panel">
          <Search className="mx-auto mb-3 h-8 w-8 text-slate-300" />
          <h3 className="font-medium text-slate-800">暂未找到匹配的招聘</h3>
          <Button variant="outline" onClick={reset} className="mt-5 rounded-xl">
            清除筛选
          </Button>
        </div>
      ) : (
        <>
          {view === "list" ? (
            <div className="space-y-3">
              {rows.map(job => {
                const positions = parsePositions(job.position)
                const isInternship = job.recruitmentType?.includes("实习")
                return (
                  <article
                    key={job.id}
                    className="group relative overflow-clip rounded-2xl border border-slate-200/85 bg-white shadow-[0_1px_2px_rgba(15,23,42,0.03)] transition-[border-color,box-shadow] hover:border-blue-300/85 hover:shadow-[0_12px_30px_-16px_rgba(37,99,235,0.18)] before:pointer-events-none before:absolute before:inset-y-4 before:left-0 before:w-[3px] before:rounded-r-full before:bg-blue-600 before:opacity-0 before:transition-opacity hover:before:opacity-100"
                  >
                    <div className="grid gap-4 p-5 sm:p-6 lg:grid-cols-[minmax(0,0.95fr)_minmax(0,1.45fr)_auto] lg:items-center lg:gap-8">
                      <header className="flex min-w-0 items-start gap-3.5">
                        <div
                          className={`flex h-12 w-12 shrink-0 items-center justify-center rounded-xl text-lg font-semibold ring-1 ring-inset ${getCompanyPalette(
                            job.companyName
                          )}`}
                        >
                          {job.companyName?.slice(0, 1) || <Building2 className="h-5 w-5" />}
                        </div>
                        <div className="min-w-0 flex-1">
                          <h2 className="break-words text-[16px] font-semibold leading-6 tracking-tight text-slate-950">
                            {locked ? (
                              <button
                                type="button"
                                onClick={openMembership}
                                className="text-left transition-colors hover:text-blue-600"
                              >
                                {job.companyName}
                              </button>
                            ) : (
                              <Link href={`/job?id=${job.id}`} className="transition-colors hover:text-blue-600">
                                {job.companyName}
                              </Link>
                            )}
                          </h2>
                          <div className="balance-wrap mt-2 flex gap-1.5">
                            <span
                              className={`inline-flex items-center rounded-md px-2 py-0.5 text-[11px] font-medium ring-1 ring-inset ${
                                isInternship
                                  ? "bg-teal-50/90 text-teal-700 ring-teal-200/70"
                                  : "bg-blue-50/90 text-blue-700 ring-blue-200/70"
                              }`}
                            >
                              {job.recruitmentType || "招聘中"}
                            </span>
                            {job.companyType && <span className="soft-tag">{job.companyType}</span>}
                            {job.companyIndustry && (
                              <span className="soft-tag max-w-full truncate" title={job.companyIndustry}>
                                {job.companyIndustry}
                              </span>
                            )}
                          </div>
                        </div>
                      </header>

                      <div className="min-w-0">
                        {positions.length > 1 ? (
                          <div className="balance-wrap flex gap-1.5" title={job.position}>
                            {positions.slice(0, 5).map(role => (
                              <span
                                key={role}
                                className="max-w-full truncate rounded-lg border border-slate-200/75 bg-slate-50/85 px-2.5 py-1 text-xs font-medium text-slate-700"
                              >
                                {role}
                              </span>
                            ))}
                            {positions.length > 5 && (
                              <span className="inline-flex items-center rounded-lg bg-slate-100 px-2 py-1 text-xs font-medium text-slate-500">
                                +{positions.length - 5} 个岗位
                              </span>
                            )}
                          </div>
                        ) : (
                          <p
                            className="line-clamp-2 break-words text-sm font-medium leading-6 text-slate-800"
                            title={job.position}
                          >
                            {job.position || "岗位信息待补充"}
                          </p>
                        )}

                        <div className="mt-2.5 flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-slate-500">
                          <span className="inline-flex min-w-0 max-w-full items-center gap-1.5">
                            <MapPin className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                            <span className="truncate" title={job.jobLocation}>
                              {job.jobLocation || "地点待补充"}
                            </span>
                          </span>
                          <span className="inline-flex items-center gap-1.5 break-words">
                            <GraduationCap className="h-3.5 w-3.5 shrink-0 text-slate-400" />
                            {job.recruitmentTarget || "招聘对象待补充"}
                          </span>
                        </div>
                      </div>

                      <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs lg:flex-col lg:items-end">
                        <span className="inline-flex items-center gap-1.5 rounded-full bg-slate-100/85 px-2.5 py-1 font-medium text-slate-600">
                          <CalendarClock className="h-3.5 w-3.5 text-slate-400" />
                          {job.deadline ? `${job.deadline} 截止` : "截止时间待确认"}
                        </span>
                        <span className="tabular-nums text-slate-400">{dateLabel(job.lastUpdatedTime)} 更新</span>
                      </div>
                    </div>

                    <footer className="grid grid-cols-2 items-center gap-2 border-t border-slate-100 bg-slate-50/55 px-3.5 py-2.5 sm:flex sm:flex-wrap sm:gap-1.5 sm:px-5">
                      <JobCareerActions job={job} compact />
                      {locked ? (
                        <Button
                          variant="default"
                          size="sm"
                          className="h-8 w-full min-w-24 rounded-lg bg-blue-600 text-xs shadow-xs hover:bg-blue-700 sm:ml-auto sm:w-auto"
                          onClick={openMembership}
                        >
                          解锁
                          <span className="sr-only">：{job.companyName}</span>
                          <LockKeyhole className="h-3.5 w-3.5" />
                        </Button>
                      ) : (
                        <Button
                          asChild
                          size="sm"
                          className="h-8 w-full min-w-24 rounded-lg bg-blue-600 text-xs shadow-xs hover:bg-blue-700 sm:ml-auto sm:w-auto"
                        >
                          <Link href={`/job?id=${job.id}`}>
                            查看招聘
                            <span className="sr-only">：{job.companyName}</span>
                            <ArrowUpRight className="h-3.5 w-3.5" />
                          </Link>
                        </Button>
                      )}
                    </footer>
                  </article>
                )
              })}
            </div>
          ) : (
            <div className="overflow-clip rounded-2xl border border-slate-200/85 bg-white shadow-[0_1px_2px_rgba(15,23,42,0.03)]">
              <div
                className="overflow-x-auto overscroll-x-contain"
                role="region"
                aria-label="招聘表格，可横向滚动"
                tabIndex={0}
              >
                <table className="w-full min-w-[980px] table-fixed text-left text-sm">
                  <caption className="sr-only">招聘信息与岗位操作</caption>
                  <colgroup>
                    <col className="w-[22%]" />
                    <col className="w-[28%]" />
                    <col className="w-[13%]" />
                    <col className="w-[12%]" />
                    <col className="w-[11%]" />
                    <col className="w-[14%]" />
                  </colgroup>
                  <thead className="border-b border-slate-200/80 bg-slate-50/90 text-xs text-slate-500">
                    <tr>
                      {["公司 / 招聘类型", "岗位", "工作地点", "招聘对象", "更新时间", "操作"].map(label => (
                        <th
                          key={label}
                          scope="col"
                          className={`px-4 py-3.5 font-semibold ${label === "操作" ? "text-right" : ""}`}
                        >
                          {label}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {rows.map(job => (
                      <tr key={job.id} className="transition-colors hover:bg-blue-50/35">
                        <td className="px-4 py-4 align-middle">
                          <div className="flex min-w-0 items-center gap-3">
                            <span
                              className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-sm font-semibold ring-1 ring-inset ${getCompanyPalette(
                                job.companyName
                              )}`}
                            >
                              {job.companyName?.slice(0, 1) || <Building2 className="h-4 w-4" />}
                            </span>
                            <div className="min-w-0">
                              <p
                                className="line-clamp-2 break-words text-[13px] font-semibold leading-5 text-slate-900"
                                title={job.companyName}
                              >
                                {job.companyName}
                              </p>
                              <span
                                className={`mt-1 inline-flex rounded-md px-1.5 py-0.5 text-[10px] font-medium ring-1 ring-inset ${
                                  job.recruitmentType?.includes("实习")
                                    ? "bg-teal-50 text-teal-700 ring-teal-200/70"
                                    : "bg-blue-50 text-blue-700 ring-blue-200/70"
                                }`}
                              >
                                {job.recruitmentType || "招聘中"}
                              </span>
                            </div>
                          </div>
                        </td>
                        <td className="px-4 py-4 align-middle">
                          <p className="line-clamp-2 break-words text-[13px] leading-5 text-slate-700" title={job.position}>
                            {job.position || "岗位信息待补充"}
                          </p>
                        </td>
                        <td className="px-4 py-4 align-middle">
                          <p className="line-clamp-2 break-words text-xs leading-5 text-slate-600" title={job.jobLocation}>
                            {job.jobLocation || "地点待补充"}
                          </p>
                        </td>
                        <td className="px-4 py-4 align-middle">
                          <p
                            className="line-clamp-2 break-words text-xs leading-5 text-slate-600"
                            title={job.recruitmentTarget}
                          >
                            {job.recruitmentTarget || "待补充"}
                          </p>
                        </td>
                        <td className="px-4 py-4 align-middle text-xs tabular-nums leading-5 text-slate-500">
                          {dateLabel(job.lastUpdatedTime)}
                        </td>
                        <td className="px-4 py-4 align-middle">
                          <div className="flex items-center justify-end gap-1.5">
                            {locked ? (
                              <Button
                                type="button"
                                size="sm"
                                className="h-8 gap-1.5 rounded-lg px-3 text-xs"
                                onClick={openMembership}
                              >
                                解锁
                                <span className="sr-only">：{job.companyName}</span>
                                <LockKeyhole className="h-3.5 w-3.5" />
                              </Button>
                            ) : (
                              <Button asChild size="sm" className="h-8 gap-1.5 rounded-lg px-3 text-xs">
                                <Link href={`/job?id=${job.id}`}>
                                  详情
                                  <span className="sr-only">：{job.companyName}</span>
                                  <ArrowUpRight className="h-3.5 w-3.5" />
                                </Link>
                              </Button>
                            )}
                            <JobCareerActions job={job} menu />
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {locked && total > rows.length && (
            <div className="mt-4 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-blue-200/75 bg-gradient-to-r from-blue-50/85 via-white to-sky-50/75 px-5 py-4 shadow-[0_1px_2px_rgba(15,23,42,0.03)]">
              <div className="flex items-center gap-3 text-xs sm:text-sm text-slate-700">
                <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-blue-100/80 text-blue-700">
                  <LockKeyhole className="h-4 w-4" />
                </span>
                <span>
                  本页展示前 <strong className="font-semibold text-slate-900">{rows.length}</strong> 条预览，共{" "}
                  <strong className="font-semibold text-slate-900">{total}</strong> 条招聘机会
                </span>
              </div>
              <Button size="sm" className="h-9 rounded-xl bg-blue-600 px-4 text-xs hover:bg-blue-700" onClick={openMembership}>
                {userInfo ? "查看会员权益" : "登录解锁完整招聘"}
                <ArrowUpRight className="h-3.5 w-3.5" />
              </Button>
            </div>
          )}
        </>
      )}

      {!error && total > 0 && (
        <div className="mt-5 py-4">
          <TablePagination
            loading={loading}
            page={page}
            pageSize={size}
            total={total}
            currentCount={rows.length}
            totalLabel="条招聘"
            onPageChange={changePage}
            onPageSizeChange={value => {
              setSize(value)
              changePage(1)
            }}
          />
        </div>
      )}
    </div>
  )
}
