"use client"
import React from "react"
import { usePathname, useSearchParams } from "next/navigation"
import { SidebarProvider, Sidebar, SidebarMenu, SidebarMenuItem, SidebarMenuButton, SidebarContent } from "@/components/ui/sidebar"
import Link from "next/link"
import {
    Activity,
    BookOpenText,
    Bot,
    BriefcaseBusiness,
    ClipboardList,
    Database,
    FilePlus2,
    Files,
    ListChecks,
    ServerCog,
    TicketPercent,
    Users,
    type LucideIcon,
} from "lucide-react"

interface AdminMenuItem {
    label: string
    path: string
    icon: LucideIcon
    match?: (pathname: string, searchParams: SearchParamsLike) => boolean
}

interface SearchParamsLike {
    get(name: string): string | null
}

const collectMenu: AdminMenuItem[] = [
    {
        label: "新建投料",
        path: "/admin/entry",
        icon: FilePlus2,
        match: (pathname, searchParams) => pathname === "/admin/entry" && searchParams.get("tab") !== "tasks",
    },
    {
        label: "采集任务",
        path: "/admin/entry?tab=tasks",
        icon: ListChecks,
        match: (pathname, searchParams) => pathname === "/admin/entry" && searchParams.get("tab") === "tasks" && searchParams.get("runnerType") !== "agent",
    },
    { label: "草稿审核", path: "/admin/drafts", icon: Files },
    { label: "职位库", path: "/admin/jobs", icon: BriefcaseBusiness },
]

const agentMenu: AdminMenuItem[] = [
    { label: "作业链", path: "/admin/progress", icon: Bot },
    {
        label: "Agent任务",
        path: "/admin/entry?tab=tasks&runnerType=agent",
        icon: ListChecks,
        match: (pathname, searchParams) => pathname === "/admin/entry" && searchParams.get("runnerType") === "agent",
    },
    {
        label: "Agent草稿",
        path: "/admin/drafts?runnerType=agent",
        icon: Files,
        match: (pathname, searchParams) => pathname === "/admin/drafts" && searchParams.get("runnerType") === "agent",
    },
    {
        label: "Agent职位",
        path: "/admin/jobs?runnerType=agent",
        icon: BriefcaseBusiness,
        match: (pathname, searchParams) => pathname === "/admin/jobs" && searchParams.get("runnerType") === "agent",
    },
]

const sourceMenu: AdminMenuItem[] = [
    { label: "来源列表", path: "/admin/sources", icon: Database },
    {
        label: "来源任务",
        path: "/admin/entry?tab=tasks",
        icon: ClipboardList,
        match: (pathname, searchParams) => pathname === "/admin/entry" && searchParams.get("sourceId") !== null,
    },
]

const configMenu: AdminMenuItem[] = [
    { label: "LLM供应商", path: "/admin/llm-providers", icon: ServerCog },
    { label: "大模型监控", path: "/admin/llm-monitor", icon: Activity },
    { label: "字典管理", path: "/admin/dict", icon: BookOpenText },
    { label: "用户管理", path: "/admin/users", icon: Users },
    { label: "券码管理", path: "/admin/coupon", icon: TicketPercent },
]

function getMenu(pathname: string, searchParams: SearchParamsLike) {
    if (pathname === "/admin/progress" || searchParams.get("runnerType") === "agent") {
        return agentMenu
    }
    if (pathname === "/admin/sources" || searchParams.get("sourceId")) {
        return sourceMenu
    }
    if (pathname === "/admin/llm-providers" || pathname === "/admin/llm-monitor" || pathname === "/admin/dict" || pathname === "/admin/users" || pathname === "/admin/coupon" || pathname === "/admin/user-config") {
        return configMenu
    }
    return collectMenu
}

export default function AdminLayout({ children }: { children: React.ReactNode }) {
    const pathname = usePathname()
    const searchParams = useSearchParams()
    const menu = getMenu(pathname, searchParams)
    return (
        <SidebarProvider
            className="h-[calc(100svh-4rem)] min-h-0 overflow-hidden"
            style={{ "--sidebar-width": "12rem" } as React.CSSProperties}
        >
            <div className="flex h-full min-h-0 w-full">
                <Sidebar className="!top-16 !bottom-0 !h-auto border-r border-surface-border bg-white text-content-primary">
                    <div className="w-full border-b border-surface-border" />
                    <SidebarContent className="px-3 py-4">
                        <SidebarMenu className="gap-1.5">
                            {menu.map((item) => {
                                const Icon = item.icon
                                const active = item.match ? item.match(pathname, searchParams) : pathname === item.path.split("?")[0]
                                return (
                                    <SidebarMenuItem key={item.path}>
                                        <SidebarMenuButton
                                            asChild
                                            isActive={active}
                                            className={`h-10 justify-start rounded-md px-3 text-sm transition-all ${active
                                                ? "!bg-blue-50 font-semibold !text-blue-600 shadow-sm"
                                                : "font-medium text-content-secondary hover:bg-surface-hover hover:text-content-primary"
                                                }`}
                                        >
                                            <Link href={item.path}>
                                                <Icon className="h-4 w-4" />
                                                <span>{item.label}</span>
                                            </Link>
                                        </SidebarMenuButton>
                                    </SidebarMenuItem>
                                )
                            })}
                        </SidebarMenu>
                    </SidebarContent>
                </Sidebar>
                <main className="min-h-0 min-w-0 flex-grow overflow-y-auto bg-surface-muted">{children}</main>
            </div>
        </SidebarProvider>
    )
}
