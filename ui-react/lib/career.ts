export const APPLICATION_STAGES = [
  { value: "SAVED", label: "已收藏" },
  { value: "TO_APPLY", label: "待投递" },
  { value: "APPLIED", label: "已投递" },
  { value: "WRITTEN_TEST", label: "笔试" },
  { value: "INTERVIEW_1", label: "一面" },
  { value: "INTERVIEW_2", label: "二面" },
  { value: "INTERVIEW_HR", label: "HR 面" },
  { value: "OFFER", label: "已获 Offer" },
  { value: "REJECTED", label: "已结束" },
] as const

export type ApplicationStage = typeof APPLICATION_STAGES[number]["value"]
export type CareerMode = "match" | "interview"

export interface CareerJob {
  id: number
  companyName: string
  position: string
  jobLocation?: string
  recruitmentType?: string
}

export interface JobApplication {
  id: number
  userId: number
  ocId: number
  companyName: string
  position: string
  stage: ApplicationStage
  matchScore: number | null
  gapSummary: string
  nextActionTime: string | null
  notes: string
}

export function applicationJob(item: JobApplication): CareerJob {
  return { id: item.ocId, companyName: item.companyName, position: item.position }
}

export function stageLabel(stage: string): string {
  return APPLICATION_STAGES.find(item => item.value === stage)?.label ?? stage
}

export function careerError(error: unknown): string {
  if (error instanceof Error && error.message === "Network Error") return "连接失败，请检查网络后重试。当前内容已保留。"
  return error instanceof Error ? error.message : "操作失败，请稍后重试。"
}
