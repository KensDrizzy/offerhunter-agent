import { Suspense } from "react"
import { CareerWorkspace } from "@/components/career/CareerWorkspace"

export default function CareerPage() {
  return <Suspense fallback={<p className="p-8 text-center text-slate-500">正在打开求职工作台…</p>}><CareerWorkspace /></Suspense>
}
