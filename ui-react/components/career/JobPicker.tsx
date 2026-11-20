"use client"

import { useEffect, useState } from "react"
import { Check, MapPin, Search } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { searchCareerJobs } from "@/lib/api"
import { careerError, type CareerJob } from "@/lib/career"
import { cn } from "@/lib/utils"

interface JobPickerProps {
  selected: CareerJob | null
  onSelect: (job: CareerJob) => void
}

export function JobPicker({ selected, onSelect }: JobPickerProps) {
  const [draft, setDraft] = useState<string>("")
  const [query, setQuery] = useState<string>("")
  const [page, setPage] = useState<number>(1)
  const [jobs, setJobs] = useState<CareerJob[]>([])
  const [hasMore, setHasMore] = useState<boolean>(false)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string | null>(null)
  const [refresh, setRefresh] = useState<number>(0)

  // AIDEV-NOTE: AI-GENERATED 搜索翻页仅接受当前请求结果，防止慢响应覆盖新选择。
  useEffect(() => {
    let active = true
    setLoading(true)
    setError(null)
    searchCareerJobs(query, page).then(data => {
      if (active) { setJobs(data.list); setHasMore(data.hasMore) }
    }).catch(cause => { if (active) setError(careerError(cause)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [query, page, refresh])

  return <div className="space-y-4">
    <form className="flex gap-2" onSubmit={event => { event.preventDefault(); setQuery(draft.trim()); setPage(1); setRefresh(value => value + 1) }}>
      <Input aria-label="搜索目标岗位" placeholder="岗位关键词，如 Java、产品" value={draft} onChange={event => setDraft(event.target.value)} />
      <Button type="submit" variant="outline" disabled={loading}><Search className="h-4 w-4" />搜索</Button>
    </form>
    {error ? <div role="alert" className="rounded-xl bg-red-50 p-4 text-sm text-red-700"><p>{error}</p><Button variant="outline" size="sm" className="mt-3" onClick={() => setRefresh(value => value + 1)}>重新加载岗位</Button></div>
      : loading ? <p role="status" className="py-10 text-center text-sm text-slate-500">正在加载岗位…</p>
      : !jobs.length ? <div className="py-10 text-center text-sm text-slate-500"><p>没有找到符合条件的岗位</p><Button variant="ghost" className="mt-2" onClick={() => { setDraft(""); setQuery(""); setPage(1); setRefresh(value => value + 1) }}>查看全部岗位</Button></div>
      : <div className="grid gap-3 sm:grid-cols-2">{jobs.map(job => <button key={job.id} type="button" aria-pressed={selected?.id === job.id} onClick={() => onSelect(job)} className={cn("min-w-0 rounded-xl border p-4 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500", selected?.id === job.id ? "border-blue-500 bg-blue-50 ring-1 ring-blue-500" : "border-slate-200 bg-white hover:border-blue-300")}>
        <div className="flex items-start justify-between gap-2"><span className="truncate text-sm font-semibold text-slate-900">{job.companyName}</span>{selected?.id === job.id && <Check className="h-4 w-4 shrink-0 text-blue-600" />}</div>
        <p className="mt-2 line-clamp-2 break-words text-sm leading-6 text-slate-700">{job.position}</p>
        <p className="mt-3 flex items-center gap-1 text-xs text-slate-500"><MapPin className="h-3 w-3 shrink-0" /><span className="truncate">{job.jobLocation || "地点待补充"}</span>{job.recruitmentType && <span className="ml-auto shrink-0">{job.recruitmentType}</span>}</p>
      </button>)}</div>}
    {!error && !loading && (page > 1 || hasMore) && <div className="flex items-center justify-center gap-4 text-xs text-slate-500"><Button size="sm" variant="outline" disabled={page === 1} onClick={() => setPage(value => value - 1)}>上一页</Button><span>第 {page} 页</span><Button size="sm" variant="outline" disabled={!hasMore} onClick={() => setPage(value => value + 1)}>下一页</Button></div>}
  </div>
}
