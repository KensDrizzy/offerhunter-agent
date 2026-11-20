import Link from "next/link"
import { ArrowUpRight } from "lucide-react"
import { PiLogo } from "@/components/brand/PiLogo"

const FOOTER_GROUPS = [
  { title: "发现机会", links: [{ label: "找岗位", href: "/" }, { label: "内推广场", href: "/internal" }] },
  { title: "求职准备", links: [{ label: "岗位匹配", href: "/career?view=match" }, { label: "模拟面试", href: "/career?view=interview" }, { label: "投递看板", href: "/career?view=applications" }] },
]

// AI-GENERATED AIDEV-NOTE: 页脚仅提供真实产品入口，不放占位的关于、联系或社交链接。
export function SiteFooter() {
  return <footer className="site-footer mt-auto border-t border-slate-200/75">
    <div className="mx-auto max-w-7xl px-4 pb-20 pt-10 sm:px-8 sm:pb-10">
      <div className="grid grid-cols-2 gap-8 sm:grid-cols-[1fr_auto_auto] sm:gap-16">
        <div className="col-span-2 sm:col-span-1">
          <Link href="/" aria-label="求职派首页" className="inline-flex items-center transition-opacity hover:opacity-85">
            <PiLogo
              markClassName="h-8 w-8 rounded-full shadow-sm shadow-blue-600/15"
              wordmarkClassName="text-lg font-bold tracking-tight bg-gradient-to-r from-blue-600 to-indigo-600 bg-clip-text text-transparent"
            />
          </Link>
          <p className="mt-3 text-xs leading-5 text-slate-500">校园招聘 · 实习机会 · AI 求职工作台</p>
        </div>
        {FOOTER_GROUPS.map(group => <nav key={group.title} aria-label={group.title}>
          <h2 className="mb-3 text-xs font-semibold tracking-wide text-slate-800">{group.title}</h2>
          <ul className="flex flex-col gap-2">
            {group.links.map(link => <li key={link.href}><Link href={link.href} className="group inline-flex items-center gap-1 text-xs leading-6 text-slate-500 transition-colors hover:text-blue-600">{link.label}<ArrowUpRight className="h-3 w-3 opacity-0 transition-opacity group-hover:opacity-100" /></Link></li>)}
          </ul>
        </nav>)}
      </div>
      <div className="mt-8 flex flex-wrap items-center justify-between gap-3 border-t border-slate-200/60 pt-5 text-[11px] text-slate-400 sm:pr-28">
        <span>© {new Date().getFullYear()} 求职派 JobClaw</span>
        <span>你的 AI 求职伙伴</span>
      </div>
    </div>
  </footer>
}
