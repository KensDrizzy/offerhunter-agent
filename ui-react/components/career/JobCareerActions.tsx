"use client"

import { useState } from "react"
import Link from "next/link"
import { BookmarkPlus, Check, Mic, MoreHorizontal, Target } from "lucide-react"
import { Button } from "@/components/ui/button"
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu"
import { cn } from "@/lib/utils"
import { useLoginUser } from "@/hooks/useLoginUser"
import { useLoginModal } from "@/hooks/useLoginModal"
import { useToast } from "@/hooks/use-toast"
import { saveJobApplication } from "@/lib/api"
import { careerError, type CareerJob, type CareerMode } from "@/lib/career"
import { openCareerAssistant } from "@/lib/chat-events"

interface JobCareerActionsProps {
  job: CareerJob
  onSaved?: () => void
  hideSave?: boolean
  compact?: boolean
  menu?: boolean
}

export function JobCareerActions({ job, onSaved, hideSave = false, compact = false, menu = false }: JobCareerActionsProps) {
  const { userInfo } = useLoginUser()
  const { setLoginOpen } = useLoginModal()
  const { toast } = useToast()
  const [saving, setSaving] = useState<boolean>(false)
  const [savedFor, setSavedFor] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const saved = savedFor === `${userInfo?.userId}:${job.id}`
  const actionClass = compact ? "w-full justify-center px-2 sm:w-auto sm:px-3" : undefined

  const start = (mode: CareerMode) => {
    if (!userInfo) { setLoginOpen(true); return }
    openCareerAssistant({ mode, job })
  }

  // AIDEV-NOTE: AI-GENERATED 收藏成功才更新反馈，失败保留重试入口。
  const save = async () => {
    if (!userInfo) { setLoginOpen(true); return }
    setSaving(true)
    setError(null)
    try {
      await saveJobApplication(job.id)
      setSavedFor(`${userInfo.userId}:${job.id}`)
      onSaved?.()
    } catch (cause) {
      const message = careerError(cause)
      if (menu) toast({ title: "加入看板失败", description: message, variant: "destructive" })
      else setError(message)
    }
    finally { setSaving(false) }
  }

  // AI-GENERATED AIDEV-NOTE: 表格将辅助操作收进菜单，复用相同登录、收藏与助手逻辑。
  if (menu) return <div className="relative">
    <DropdownMenu>
      <DropdownMenuTrigger asChild><Button type="button" variant="ghost" size="icon" className="h-8 w-8 text-slate-500 hover:bg-blue-50 hover:text-blue-700" aria-label={`${job.companyName}的更多操作`} title="更多操作"><MoreHorizontal className="h-4 w-4" /></Button></DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-48">
        <DropdownMenuLabel className="truncate text-xs text-slate-500">{job.companyName}</DropdownMenuLabel>
        <DropdownMenuSeparator />
        <DropdownMenuItem onSelect={() => start("match")}><Target className="text-blue-600" />岗位匹配</DropdownMenuItem>
        <DropdownMenuItem onSelect={() => start("interview")}><Mic className="text-indigo-600" />模拟面试<span className="ml-auto rounded-full bg-amber-50 px-1.5 py-0.5 text-[10px] font-semibold text-amber-700 ring-1 ring-inset ring-amber-200/80">VIP</span></DropdownMenuItem>
        {!hideSave && <><DropdownMenuSeparator />{saved ? <DropdownMenuItem asChild><Link href="/career?view=applications"><Check className="text-teal-600" />已在看板</Link></DropdownMenuItem> : <DropdownMenuItem disabled={saving} onSelect={() => { void save() }}><BookmarkPlus className="text-teal-600" />{saving ? "添加中…" : "加入看板"}</DropdownMenuItem>}</>}
      </DropdownMenuContent>
    </DropdownMenu>
  </div>

  return <div className={compact ? "contents" : "space-y-2"}>
    <div className={compact ? "contents" : "flex flex-wrap gap-2"}>
      <Button size="sm" className={cn(actionClass, "h-8 rounded-lg text-xs font-medium text-blue-700 hover:bg-blue-50/90 hover:text-blue-800")} variant={compact ? "ghost" : "outline"} onClick={() => start("match")}><Target className="h-3.5 w-3.5" />岗位匹配</Button>
      <Button size="sm" className={cn(actionClass, "h-8 rounded-lg text-xs font-medium text-slate-700 hover:bg-slate-100/80 hover:text-slate-900")} variant={compact ? "ghost" : "outline"} onClick={() => start("interview")}><Mic className="h-3.5 w-3.5 text-indigo-600" />模拟面试<span className="rounded-full bg-amber-50 px-1.5 py-0.5 text-[10px] font-semibold leading-none text-amber-700 ring-1 ring-inset ring-amber-200/80">VIP</span></Button>
      {!hideSave && (saved ? <Button asChild size="sm" variant="ghost" className={cn(actionClass, "h-8 rounded-lg text-xs font-medium text-teal-700 hover:bg-teal-50/80")}><Link href="/career?view=applications"><Check className="h-3.5 w-3.5" />已在看板</Link></Button> : <Button size="sm" variant="ghost" className={cn(actionClass, "h-8 rounded-lg text-xs font-medium text-slate-600 hover:bg-slate-100/80 hover:text-slate-900")} disabled={saving} onClick={save}><BookmarkPlus className="h-3.5 w-3.5" />{saving ? "添加中…" : "加入看板"}</Button>)}
    </div>
    {error && <p role="alert" className="col-span-full basis-full text-xs text-red-600">{error}</p>}
  </div>
}
