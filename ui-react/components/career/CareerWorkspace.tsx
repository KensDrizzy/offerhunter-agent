"use client"

import { useState } from "react"
import Link from "next/link"
import { useRouter, useSearchParams } from "next/navigation"
import { ArrowRight, BriefcaseBusiness, Crown, LayoutDashboard, LockKeyhole, Mic, Target } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { useLoginUser } from "@/hooks/useLoginUser"
import { useLoginModal } from "@/hooks/useLoginModal"
import { openCareerAssistant } from "@/lib/chat-events"
import type { CareerJob, CareerMode } from "@/lib/career"
import { ApplicationBoard } from "./ApplicationBoard"
import { JobPicker } from "./JobPicker"
import { useIsMobile } from "@/components/ui/use-mobile"

interface AgentPreparationProps { mode: CareerMode }

// AIDEV-NOTE: AI-GENERATED 岗位选择与启动操作同区展示，权限和未选择状态直接反馈。
function AgentPreparation({ mode }: AgentPreparationProps) {
  const { userInfo } = useLoginUser()
  const [selected, setSelected] = useState<CareerJob | null>(null)
  const locked = mode === "interview" && userInfo?.role !== 2 && userInfo?.role !== 3

  return <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-7">
    <h2 className="mb-5 font-semibold">目标岗位</h2>
    <JobPicker selected={selected} onSelect={setSelected} />
    <div className="mt-6 flex flex-wrap items-center justify-between gap-4 border-t border-slate-100 pt-5">
      <p className="min-w-0 flex-1 break-words text-sm text-slate-600" role="status">
        {selected ? `${selected.companyName} · ${selected.position}` : "未选择岗位"}
      </p>
      {locked ? <div className="flex flex-wrap items-center gap-3">
        <span className="text-sm text-amber-800">模拟面试需 VIP 权限</span>
        <Button asChild><Link href="/user?tab=vip"><Crown className="h-4 w-4" />查看会员权益</Link></Button>
      </div> : <Button disabled={!selected} onClick={() => { if (selected) openCareerAssistant({ mode, job: selected }) }}>
        {mode === "match" ? "开始匹配" : "开始面试"}<ArrowRight className="h-4 w-4" />
      </Button>}
    </div>
  </section>
}

type WorkspaceView = "match" | "interview" | "applications"

const WORKSPACE_VIEWS = [
  { value: "match", label: "岗位匹配", icon: Target },
  { value: "interview", label: "模拟面试", icon: Mic },
  { value: "applications", label: "投递看板", icon: LayoutDashboard },
] as const

// AIDEV-NOTE: AI-GENERATED 未登录只展示登录入口及必要权限，不堆叠教程与宣传。
function WorkspaceWelcome({ view, onLogin }: { view: WorkspaceView; onLogin: () => void }) {
  return <section className="flex flex-col items-center gap-4 rounded-2xl border border-slate-200 bg-white px-5 py-14">
    <LockKeyhole className="h-8 w-8 text-slate-400" />
    <p className="text-sm text-slate-500">{view === "interview" ? "模拟面试需登录并开通 VIP" : "请登录后继续"}</p>
    <Button onClick={onLogin}>登录<ArrowRight className="h-4 w-4" /></Button>
  </section>
}

// AIDEV-NOTE: AI-GENERATED 导航与任务区分层；按账号挂载，防止切换用户后残留数据。
export function CareerWorkspace() {
  const { userInfo } = useLoginUser()
  const { setLoginOpen } = useLoginModal()
  const router = useRouter()
  const searchParams = useSearchParams()
  const isMobile = useIsMobile()
  const requested = searchParams.get("view")
  const view: WorkspaceView = requested === "interview" || requested === "applications" ? requested : "match"

  return <div className="mx-auto max-w-7xl px-4 pb-16 pt-6 sm:px-8 sm:pt-8">
    <Tabs orientation={isMobile ? "horizontal" : "vertical"} value={view} onValueChange={value => router.replace(`/career?view=${value}`, { scroll: false })} className="grid gap-6 md:grid-cols-[184px_minmax(0,1fr)] md:gap-8">
      <aside className="min-w-0 md:border-r md:border-slate-200 md:pr-5">
        <p className="mb-4 hidden px-3 text-xs font-medium text-slate-400 md:block">求职准备</p>
        <TabsList aria-label="求职功能" className="grid h-auto w-full grid-cols-3 gap-1 rounded-xl bg-slate-200/50 p-1 md:flex md:flex-col md:items-stretch md:gap-2 md:bg-transparent md:p-0">
          {WORKSPACE_VIEWS.map(({ value, label, icon: Icon }) => <TabsTrigger key={value} value={value} className="justify-center gap-2 rounded-lg px-2 py-3 text-xs text-slate-500 data-[state=active]:bg-white data-[state=active]:text-blue-700 md:justify-start md:px-3 md:text-sm md:data-[state=active]:bg-blue-50 md:data-[state=active]:shadow-none">
            <Icon className="h-4 w-4 shrink-0" /><span className="text-left">{label}</span>
          </TabsTrigger>)}
        </TabsList>
        <div className="mt-8 hidden border-t border-slate-200 px-3 pt-5 md:block">
          <Link href="/" className="mt-3 inline-flex items-center gap-2 text-sm font-medium text-slate-600 hover:text-blue-600"><BriefcaseBusiness className="h-4 w-4" />浏览招聘机会<ArrowRight className="h-3.5 w-3.5" /></Link>
        </div>
      </aside>
      <div key={userInfo?.userId ?? "guest"} className="min-w-0">
        {WORKSPACE_VIEWS.map(item => <TabsContent key={item.value} value={item.value} className="mt-0 focus-visible:ring-blue-600">
          <header className="mb-6">
            <h1 className="text-xl font-semibold tracking-tight text-slate-950 sm:text-2xl">{item.label}</h1>
          </header>
          {!userInfo ? <WorkspaceWelcome view={item.value} onLogin={() => setLoginOpen(true)} />
            : item.value === "applications" ? <ApplicationBoard /> : <AgentPreparation mode={item.value} />}
          <p className="mt-5 text-xs leading-6 text-slate-500 md:hidden"><Link href="/" className="ml-1 font-medium text-blue-600 hover:underline">浏览招聘机会 →</Link></p>
        </TabsContent>)}
      </div>
    </Tabs>
  </div>
}
