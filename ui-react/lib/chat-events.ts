import type { CareerJob, CareerMode } from "@/lib/career"

// AI-GENERATED AIDEV-NOTE: 带目标岗位打开助手，用户点击开始后才发送任务。
export const OPEN_JOB_ASSISTANT_EVENT = "jobclaw:open-assistant"

export interface AssistantTask {
  mode: CareerMode
  job: CareerJob
}

export function openCareerAssistant(task: AssistantTask): void {
  window.dispatchEvent(new CustomEvent<AssistantTask>(OPEN_JOB_ASSISTANT_EVENT, { detail: task }))
}
