"use client"

import { useCallback, useEffect, useState } from "react"
import Link from "next/link"
import { CalendarDays, LayoutDashboard, Pencil, Plus, RefreshCw, Trash2 } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Textarea } from "@/components/ui/textarea"
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@/components/ui/sheet"
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { AlertDialog, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog"
import { deleteJobApplication, getJobApplications, saveJobApplication, updateJobApplication } from "@/lib/api"
import { APPLICATION_STAGES, applicationJob, careerError, stageLabel, type ApplicationStage, type CareerJob, type JobApplication } from "@/lib/career"
import { JobPicker } from "./JobPicker"
import { JobCareerActions } from "./JobCareerActions"

const COLUMNS = [
  { title: "准备投递", stages: ["SAVED", "TO_APPLY"], color: "bg-slate-400" },
  { title: "投递与笔试", stages: ["APPLIED", "WRITTEN_TEST"], color: "bg-blue-500" },
  { title: "面试进行中", stages: ["INTERVIEW_1", "INTERVIEW_2", "INTERVIEW_HR"], color: "bg-violet-500" },
  { title: "结果与复盘", stages: ["OFFER", "REJECTED"], color: "bg-emerald-500" },
] as const

interface StageSelectProps {
  value: ApplicationStage
  onChange: (stage: ApplicationStage) => void
  label: string
  disabled?: boolean
}

function StageSelect({ value, onChange, label, disabled }: StageSelectProps) {
  return <select aria-label={label} disabled={disabled} value={value} onChange={event => onChange(event.target.value as ApplicationStage)} className="h-9 w-full rounded-md border border-slate-200 bg-white px-2 text-sm disabled:opacity-50">{APPLICATION_STAGES.map(stage => <option key={stage.value} value={stage.value}>{stage.label}</option>)}</select>
}

export function ApplicationBoard() {
  const [items, setItems] = useState<JobApplication[]>([])
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [busy, setBusy] = useState<boolean>(false)
  const [query, setQuery] = useState<string>("")
  const [filter, setFilter] = useState<string>("ALL")
  const [editing, setEditing] = useState<JobApplication | null>(null)
  const [editStage, setEditStage] = useState<ApplicationStage>("SAVED")
  const [notes, setNotes] = useState<string>("")
  const [removing, setRemoving] = useState<JobApplication | null>(null)
  const [adding, setAdding] = useState<boolean>(false)
  const [selected, setSelected] = useState<CareerJob | null>(null)
  const [formError, setFormError] = useState<string | null>(null)

  const reload = useCallback(async () => {
    setLoading(true)
    setError(null)
    try { setItems(await getJobApplications()) }
    catch (cause) { setError(careerError(cause)) }
    finally { setLoading(false) }
  }, [])

  useEffect(() => {
    let active = true
    getJobApplications().then(data => { if (active) setItems(data) })
      .catch(cause => { if (active) setError(careerError(cause)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [])

  // AIDEV-NOTE: AI-GENERATED 写请求成功后刷新真实列表；失败保留表单和原记录。
  const mutate = async (work: () => Promise<unknown>, success: string, close?: () => void) => {
    if (busy) return
    setBusy(true)
    setFormError(null)
    setNotice(null)
    try { await work(); close?.(); setNotice(success); await reload() }
    catch (cause) { setFormError(careerError(cause)) }
    finally { setBusy(false) }
  }

  const visible = items.filter(item => (filter === "ALL" || item.stage === filter) && `${item.companyName} ${item.position}`.toLowerCase().includes(query.trim().toLowerCase()))
  const startEdit = (item: JobApplication) => { setEditing(item); setEditStage(item.stage); setNotes(item.notes || ""); setFormError(null) }
  const openAdd = () => { setSelected(null); setFormError(null); setAdding(true) }

  return <section aria-label="投递看板" className="space-y-5">
    <div className="flex flex-wrap items-center justify-between gap-3"><div><h2 className="text-lg font-semibold">我的投递</h2>{!loading && !error && <p className="mt-1 text-sm text-slate-500">共 {items.length} 个岗位 · {items.filter(item => item.stage === "OFFER").length} 个 Offer</p>}</div><div className="flex gap-2"><Button variant="outline" size="sm" disabled={loading || busy} onClick={reload}><RefreshCw className="h-4 w-4" />刷新</Button><Button size="sm" onClick={openAdd}><Plus className="h-4 w-4" />添加岗位</Button></div></div>
    <div className="flex flex-col gap-3 sm:flex-row"><Input aria-label="筛选我的投递" placeholder="搜索已添加的公司或岗位" className="sm:max-w-sm" value={query} onChange={event => setQuery(event.target.value)} /><select aria-label="筛选投递阶段" value={filter} onChange={event => setFilter(event.target.value)} className="h-10 rounded-md border border-slate-200 bg-white px-3 text-sm"><option value="ALL">全部阶段</option>{APPLICATION_STAGES.map(stage => <option key={stage.value} value={stage.value}>{stage.label}</option>)}</select></div>
    {notice && <p role="status" className="text-sm text-emerald-700">{notice}</p>}
    {formError && !editing && !adding && !removing && <p role="alert" className="text-sm text-red-600">{formError}</p>}
    {error ? <div role="alert" className="rounded-xl border border-red-100 bg-red-50 p-5 text-sm text-red-700"><p>{error}</p><Button className="mt-3" variant="outline" onClick={reload}>重新加载看板</Button></div>
      : loading ? <p role="status" className="py-16 text-center text-slate-500">正在加载投递记录…</p>
      : !items.length ? <div className="rounded-2xl border border-dashed border-slate-300 bg-white px-5 py-16 text-center"><LayoutDashboard className="mx-auto h-9 w-9 text-blue-400" /><h3 className="mt-4 font-semibold">暂无投递记录</h3><Button className="mt-5" onClick={openAdd}>添加岗位</Button></div>
      : !visible.length ? <div className="py-16 text-center"><p className="text-sm text-slate-500">没有符合当前筛选的投递记录</p><Button variant="ghost" onClick={() => { setQuery(""); setFilter("ALL") }}>清除筛选</Button></div>
      : <div className="grid items-start gap-4 md:grid-cols-2 xl:grid-cols-4">{COLUMNS.map(column => {
        const rows = visible.filter(item => (column.stages as readonly string[]).includes(item.stage))
        return <section key={column.title} aria-label={column.title} className="min-w-0 rounded-2xl bg-slate-100/80 p-3"><h3 className="mb-4 flex items-center gap-2 px-1 text-sm font-semibold text-slate-700"><span className={`h-2 w-2 rounded-full ${column.color}`} />{column.title}<span className="ml-auto rounded bg-white px-2 py-0.5 text-xs text-slate-500">{rows.length}</span></h3><div className="space-y-3">{rows.map(item => <article key={item.id} className="min-w-0 rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
          <h4 className="break-words font-semibold text-slate-900">{item.companyName || "岗位已下架"}</h4><p className="mt-2 line-clamp-2 break-words text-sm leading-6 text-slate-600">{item.position || "暂无岗位信息"}</p>
          <div className="mt-4"><StageSelect label={`${item.companyName}的投递阶段`} value={item.stage} disabled={busy} onChange={stage => mutate(() => updateJobApplication(item.id, { stage }), `已更新为${stageLabel(stage)}`)} /></div>
          {item.matchScore !== null && <p className="mt-3 text-xs text-blue-700">最近匹配评分 <strong>{item.matchScore}</strong> / 100</p>}
          {item.gapSummary && <p className="mt-2 line-clamp-3 break-words text-xs leading-5 text-slate-500">{item.gapSummary}</p>}
          {item.notes && <p className="mt-3 line-clamp-3 whitespace-pre-wrap break-words border-l-2 border-slate-200 pl-2 text-xs leading-5 text-slate-600">{item.notes}</p>}
          {item.nextActionTime && <p className="mt-3 flex gap-1 text-xs text-slate-500"><CalendarDays className="h-3 w-3 shrink-0" />{item.nextActionTime.replace("T", " ").slice(0, 16)}</p>}
          <div className="mt-4 border-t border-slate-100 pt-3"><JobCareerActions job={applicationJob(item)} hideSave /></div>
          <div className="mt-3 flex items-center justify-between gap-1"><Button variant="ghost" size="sm" className="px-1 text-xs" disabled={busy} onClick={() => startEdit(item)}><Pencil className="h-3 w-3" />记录进展</Button><Link href={`/job?id=${item.ocId}`} className="text-xs text-slate-500 hover:text-blue-600">岗位详情</Link><Button variant="ghost" size="icon" aria-label={`移除${item.companyName}`} disabled={busy} onClick={() => { setRemoving(item); setFormError(null) }}><Trash2 className="h-4 w-4 text-slate-400" /></Button></div>
        </article>)}{!rows.length && <p className="py-8 text-center text-xs text-slate-400">暂无此阶段的岗位</p>}</div></section>
      })}</div>}

    <Sheet open={Boolean(editing)} onOpenChange={open => { if (!open && !busy) setEditing(null) }}><SheetContent className="w-full overflow-y-auto sm:max-w-md"><SheetHeader><SheetTitle>记录投递进展</SheetTitle><SheetDescription className="break-words">{editing?.companyName} · {editing?.position}</SheetDescription></SheetHeader><form className="mt-6 space-y-5" onSubmit={event => { event.preventDefault(); if (editing) void mutate(() => updateJobApplication(editing.id, { stage: editStage, notes }), "投递进展已保存", () => setEditing(null)) }}>
      <div className="space-y-2"><Label>当前阶段</Label><StageSelect label="编辑投递阶段" value={editStage} onChange={setEditStage} disabled={busy} /></div>
      <div className="space-y-2"><Label htmlFor="application-notes">备注与面试复盘</Label><Textarea id="application-notes" rows={8} maxLength={2000} value={notes} disabled={busy} onChange={event => setNotes(event.target.value)} placeholder="记录投递时间、面试问题，以及下一步准备。" /><p className="text-right text-xs text-slate-400">{notes.length} / 2000</p></div>
      {formError && <p role="alert" className="text-sm text-red-600">{formError}</p>}<Button type="submit" disabled={busy} className="w-full">{busy ? "保存中…" : "保存进展"}</Button>
    </form></SheetContent></Sheet>

    <Dialog open={adding} onOpenChange={open => { if (!busy) setAdding(open) }}><DialogContent aria-describedby={undefined} className="max-h-[85dvh] overflow-y-auto sm:max-w-2xl"><DialogHeader><DialogTitle>添加目标岗位</DialogTitle></DialogHeader><JobPicker selected={selected} onSelect={setSelected} />{formError && <p role="alert" className="text-sm text-red-600">{formError}</p>}<Button disabled={!selected || busy} onClick={() => { if (selected) void mutate(() => saveJobApplication(selected.id), "岗位已加入看板", () => setAdding(false)) }}>{busy ? "添加中…" : "加入投递看板"}</Button></DialogContent></Dialog>

    <AlertDialog open={Boolean(removing)} onOpenChange={open => { if (!open && !busy) setRemoving(null) }}><AlertDialogContent><AlertDialogHeader><AlertDialogTitle>移除这条投递记录？</AlertDialogTitle><AlertDialogDescription>将“{removing?.companyName}”从你的看板移除，不影响职位本身。</AlertDialogDescription></AlertDialogHeader>{formError && <p role="alert" className="text-sm text-red-600">{formError}</p>}<AlertDialogFooter><AlertDialogCancel disabled={busy}>取消</AlertDialogCancel><Button variant="destructive" disabled={busy} onClick={() => { if (removing) void mutate(() => deleteJobApplication(removing.id), "投递记录已移除", () => setRemoving(null)) }}>{busy ? "移除中…" : "确认移除"}</Button></AlertDialogFooter></AlertDialogContent></AlertDialog>
  </section>
}
