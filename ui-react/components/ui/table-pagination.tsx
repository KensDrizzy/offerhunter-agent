"use client"

import { useEffect, useId, useState } from "react"
import { ChevronLeft, ChevronRight, MoreHorizontal } from "lucide-react"

import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { cn } from "@/lib/utils"

type PageItem = number | "left-ellipsis" | "right-ellipsis"

interface TablePaginationProps {
  page: number
  pageSize: number
  total: number
  currentCount: number
  loading?: boolean
  totalLabel?: string
  pageSizeOptions?: number[]
  onPageChange: (page: number) => void
  onPageSizeChange: (pageSize: number) => void
}

const DEFAULT_PAGE_SIZE_OPTIONS = [10, 20, 50, 100]

function clampPage(page: number, totalPages: number) {
  return Math.min(totalPages, Math.max(1, page))
}

function buildPageItems(page: number, totalPages: number): PageItem[] {
  if (totalPages <= 7) {
    return Array.from({ length: totalPages }, (_, index) => index + 1)
  }

  if (page <= 4) {
    return [1, 2, 3, 4, 5, "right-ellipsis", totalPages]
  }

  if (page >= totalPages - 3) {
    return [1, "left-ellipsis", totalPages - 4, totalPages - 3, totalPages - 2, totalPages - 1, totalPages]
  }

  return [1, "left-ellipsis", page - 1, page, page + 1, "right-ellipsis", totalPages]
}

export function TablePagination({
  page,
  pageSize,
  total,
  loading = false,
  totalLabel = "条任务",
  pageSizeOptions = DEFAULT_PAGE_SIZE_OPTIONS,
  onPageChange,
  onPageSizeChange,
}: TablePaginationProps) {
  const totalPages = Math.max(1, Math.ceil(total / pageSize))
  const currentPage = clampPage(page, totalPages)
  const pageItems = buildPageItems(currentPage, totalPages)

  const [jumpValue, setJumpValue] = useState<string>("")
  const [jumpError, setJumpError] = useState<string>("")
  const errorId = useId()

  useEffect(() => { setJumpValue(""); setJumpError("") }, [page, pageSize, total])

  const handleJump = () => {
    const value = jumpValue.trim()
    const nextPage = Number(value)
    if (!/^\d+$/.test(value) || !Number.isSafeInteger(nextPage) || nextPage < 1 || nextPage > totalPages) {
      setJumpError(`请输入 1–${totalPages} 之间的整数`)
      return
    }
    setJumpError("")
    setJumpValue("")
    if (nextPage !== currentPage) onPageChange(nextPage)
  }

  // AI-GENERATED AIDEV-NOTE: 单页保留页码状态；多页支持显式跳转，失焦不触发翻页。
  return (
    <nav aria-label="分页" className="flex flex-wrap items-center justify-between gap-x-6 gap-y-4">
      <div className="flex flex-wrap items-center gap-2 text-xs text-slate-500">
        <span>共 {total} {totalLabel}</span>
        <span aria-hidden="true" className="mx-1 text-slate-300">·</span>
        <Select value={String(pageSize)} onValueChange={value => onPageSizeChange(Number(value))} disabled={loading}>
          <SelectTrigger aria-label="每页条数" className="h-8 w-[100px] bg-white px-2 text-xs">
            <SelectValue />
          </SelectTrigger>
          <SelectContent align="start">
            {pageSizeOptions.map(option => <SelectItem key={option} value={String(option)}>{option} 条 / 页</SelectItem>)}
          </SelectContent>
        </Select>
      </div>
      <div className="flex min-w-0 flex-wrap items-center gap-x-4 gap-y-3">
        <div className="flex items-center gap-1">
          <Button type="button" size="icon" variant="outline" aria-label="上一页" className="h-8 w-8" disabled={currentPage === 1 || loading} onClick={() => onPageChange(currentPage - 1)}><ChevronLeft className="h-4 w-4" /></Button>
          <div className="hidden items-center gap-1 sm:flex">
            {pageItems.map(item => typeof item !== "number"
              ? <span key={item} aria-hidden="true" className="flex h-8 w-6 items-center justify-center text-slate-400"><MoreHorizontal className="h-4 w-4" /></span>
              : <Button type="button" key={item} aria-label={`第 ${item} 页`} aria-current={item === currentPage ? "page" : undefined} size="icon" variant={item === currentPage ? "default" : "ghost"} className={cn("h-8 w-8", item === currentPage && "pointer-events-none")} disabled={loading} onClick={() => onPageChange(item)}>{item}</Button>)}
          </div>
          <span className="px-3 text-xs tabular-nums text-slate-600 sm:hidden">{currentPage} / {totalPages}</span>
          <Button type="button" size="icon" variant="outline" aria-label="下一页" className="h-8 w-8" disabled={currentPage >= totalPages || loading} onClick={() => onPageChange(currentPage + 1)}><ChevronRight className="h-4 w-4" /></Button>
          <span className="ml-2 hidden text-xs text-slate-500 sm:inline">共 {totalPages} 页</span>
        </div>
        {totalPages > 1 && <div className="relative flex items-center gap-2 text-xs text-slate-500">
          <label htmlFor={`${errorId}-input`}>跳至</label>
          <Input id={`${errorId}-input`} aria-label="跳转页码" aria-invalid={Boolean(jumpError)} aria-describedby={jumpError ? errorId : undefined} inputMode="numeric" value={jumpValue} onChange={event => { setJumpValue(event.target.value); setJumpError("") }} className="h-8 w-14 bg-white px-2 text-center text-xs" disabled={loading} onKeyDown={event => { if (event.key === "Enter") { event.preventDefault(); handleJump() } }} />
          <span>页</span>
          <Button type="button" size="sm" variant="outline" className="h-8 px-3 text-xs" disabled={loading || !jumpValue.trim()} onClick={handleJump}>跳转</Button>
          {jumpError && <p id={errorId} role="alert" className="absolute right-0 top-full mt-1 whitespace-nowrap text-xs text-red-600">{jumpError}</p>}
        </div>}
      </div>
    </nav>
  )
}
