"use client";

import { OPEN_JOB_ASSISTANT_EVENT, type AssistantTask } from "@/lib/chat-events";
import Link from "next/link";
import { Button } from "@/components/ui/button";
import { careerError } from "@/lib/career";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { Maximize, Minimize, Minus, Scaling, Shrink, X } from "lucide-react";
import { useLoginUser } from "@/hooks/useLoginUser";
import { useLoginModal } from "@/hooks/useLoginModal";
import { useWebSocket } from "@/hooks/useWebSocket";
import { ChatMessageList } from "./ChatMessageList";
import { ChatInput } from "./ChatInput";
import styles from "./ChatDialog.module.css";

const QUICK_AGENTS = [
  { id: "default", label: "通用问答", icon: "💬", adminOnly: false },
  { id: "JobRecommendAgent", label: "岗位推荐", icon: "🎯", adminOnly: false },
  { id: "JobMatchAgent", label: "岗位匹配", icon: "◎", adminOnly: false },
  { id: "MockInterviewAgent", label: "模拟面试 · VIP", icon: "🎙", adminOnly: false },
  { id: "JobFetchAgent", label: "岗位采集", icon: "🕷️", adminOnly: true },
  { id: "preferenceAgent", label: "偏好设置", icon: "⚙️", adminOnly: false },
];

interface ChatDialogProps {
  onClose: () => void;
  task: AssistantTask | null;
  onTaskHandled: () => void;
}

export function ChatDialog({ onClose, task, onTaskHandled }: ChatDialogProps) {
  const { userInfo } = useLoginUser();
  const { setLoginOpen } = useLoginModal();
  const { connected, connectionState, currentAgent, waiting, messages, connect, disconnect, sendMessage, clearMessages } =
    useWebSocket(userInfo?.userId);
  const [minimized, setMinimized] = useState<boolean>(false);
  const [expanded, setExpanded] = useState<boolean>(false);
  const [fullscreen, setFullscreen] = useState<boolean>(false);
  const panelRef = useRef<HTMLDialogElement>(null);
  const restoreRef = useRef<HTMLButtonElement>(null);
  const [taskContext, setTaskContext] = useState<string>("");
  const [taskError, setTaskError] = useState<string | null>(null);
  useEffect(() => { setTaskContext(""); setTaskError(null); setMinimized(false); }, [task]);

  useEffect(() => {
    const restore = () => setMinimized(false);
    window.addEventListener(OPEN_JOB_ASSISTANT_EVENT, restore);
    return () => window.removeEventListener(OPEN_JOB_ASSISTANT_EVENT, restore);
  }, []);

  // AIDEV-NOTE: AI-GENERATED 复用同一对话节点，保留草稿、附件和流式回复。
  useLayoutEffect(() => {
    const panel = panelRef.current;
    if (!panel) return;
    if (minimized) {
      panel.close();
      restoreRef.current?.focus({ preventScroll: true });
      return;
    }
    const focused = document.activeElement;
    if (panel.open && panel.matches(":modal") !== fullscreen) panel.close();
    if (!panel.open) {
      if (fullscreen) panel.showModal();
      else panel.show();
      if (focused instanceof HTMLElement && panel.contains(focused)) {
        focused.focus({ preventScroll: true });
      }
    }
  }, [fullscreen, minimized]);

  useEffect(() => {
    if (userInfo) {
      const token = localStorage.getItem("oc-token");
      if (token) {
        connect(token, String(userInfo.userId));
      }
    }
    return () => { disconnect(); };
  }, [userInfo?.userId, connect, disconnect]);

  const handleSend = async (message: string, files?: File[]) => {
    if (!userInfo) return;
    let fileIds: string[] | undefined;
    let mediaIds: string[] | undefined;
    if (files && files.length > 0) {
      const { uploadFile } = await import("@/lib/ws");
      const uploaded = await Promise.all(
        files.map((f) => uploadFile(f, String(userInfo.userId)))
      );
      fileIds = uploaded.filter((_, index) => !/\.(png|jpe?g|gif|webp)$/i.test(files[index].name)).map((f) => f!.fileId);
      mediaIds = uploaded.filter((_, index) => /\.(png|jpe?g|gif|webp)$/i.test(files[index].name)).map((f) => f!.fileId);
    }
    sendMessage(message, fileIds, mediaIds);
  };

  const switchAgent = (agentId: string) => {
    if (!connected || waiting) return;
    try { sendMessage(`/agent ${agentId}`); onTaskHandled(); }
    catch (cause) { setTaskError(careerError(cause)); }
  };

  const isAdmin = userInfo?.role === 3;
  const canInterview = userInfo?.role === 2 || isAdmin;
  const visibleAgents = QUICK_AGENTS.filter((a) => (!a.adminOnly || isAdmin) && (a.id !== "MockInterviewAgent" || canInterview));
  // AIDEV-NOTE: AI-GENERATED 仅点击开始才发送带岗位 ID 的命令，重连和重渲染不重复启动。
  const startTask = () => {
    if (!task || !connected || waiting || (task.mode === "interview" && !canInterview)) return;
    setTaskError(null);
    try {
      const context = taskContext.trim();
      sendMessage(`/${task.mode} ${task.job.id}${context ? ` ${context}` : ""}`);
      onTaskHandled();
    } catch (cause) { setTaskError(careerError(cause)); }
  };
  const agentLabel = visibleAgents.find((a) => a.id === currentAgent)?.label || currentAgent;
  const statusLabel = !userInfo ? "请先登录" : ({
    disconnected: "未连接", connecting: "连接中…", connected: "已连接",
    reconnecting: "连接已断开，正在重连…", "auth-error": "登录已失效，请重新登录",
  } as const)[connectionState];

  const sizeLabel = expanded ? "缩小窗口" : "放大窗口";
  const fullscreenLabel = fullscreen ? "退出全屏" : "全屏";
  return (
    <>
    {minimized && (
      <div className="fixed bottom-24 right-6 z-50">
        <button
          ref={restoreRef}
          aria-label="还原求职派助手"
          onClick={() => setMinimized(false)}
          className="bg-white rounded-lg shadow-lg border px-4 py-2 text-sm font-medium hover:bg-gray-50"
        >
          💬 求职派助手
        </button>
      </div>
    )}
    <dialog ref={panelRef} aria-label="求职派助手" data-expanded={expanded}
      onCancel={event => { event.preventDefault(); setFullscreen(false); }}
      className={styles.panel}>
      {/* Header */}
      <div className="flex shrink-0 items-center justify-between gap-2 bg-slate-900 px-3 py-2 text-white sm:px-4">
        <div className="flex items-center gap-2 min-w-0">
          <div className={`w-2 h-2 rounded-full shrink-0 ${connected ? "bg-emerald-400" : "bg-amber-300"}`} />
          <span className="shrink-0 font-medium">求职派助手</span>
          <span className="truncate rounded bg-white/15 px-1.5 py-0.5 text-xs" title={agentLabel}>
            {agentLabel}
          </span>
        </div>
        <div className={styles.controls}>
          <button aria-label="最小化聊天" title="最小化聊天" onClick={() => setMinimized(true)}>
            <Minus />
          </button>
          {!fullscreen && <button className={styles.resize} aria-label={sizeLabel} title={sizeLabel} onClick={() => setExpanded(!expanded)}>
            {expanded ? <Shrink /> : <Scaling />}
          </button>}
          <button aria-label={fullscreenLabel} title={fullscreen ? "退出全屏（Esc）" : "全屏"} onClick={() => setFullscreen(!fullscreen)}>
            {fullscreen ? <Minimize /> : <Maximize />}
          </button>
          <button aria-label="关闭聊天" title="关闭聊天" onClick={onClose}>
            <X />
          </button>
        </div>
      </div>

      <div className={styles.body}>
      <div role="status" className="px-4 py-2 text-xs text-slate-600 bg-slate-50 flex items-center justify-between gap-2">
        <span>{statusLabel}</span>
        {(!userInfo || connectionState === "auth-error") && (
          <button onClick={() => { setFullscreen(false); setLoginOpen(true); }} className="text-blue-600 font-medium">登录</button>
        )}
      </div>

      {task && <section aria-label="求职任务准备" className="shrink-0 border-b border-blue-100 bg-blue-50/60 px-4 py-3">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0"><p className="text-sm font-semibold text-blue-900">{task.mode === "match" ? "岗位匹配" : "模拟面试"} · {task.job.companyName}</p><p className="mt-1 line-clamp-2 break-words text-xs text-slate-600">{task.job.position}</p></div>
          <button aria-label="取消当前求职任务" onClick={onTaskHandled} className="text-slate-500">✕</button>
        </div>
        {task.mode === "interview" && !canInterview ? <div className="mt-3 space-y-2"><p className="text-xs leading-5 text-slate-600">模拟面试需 VIP 权限</p><Button asChild size="sm"><Link href="/user?tab=vip" onClick={onClose}>查看会员权益</Link></Button></div> : <>
          <label htmlFor="career-context" className="mt-3 block text-xs text-slate-600">{task.mode === "match" ? "补充经历或简历摘要（选填）" : "希望重点练习的内容（选填）"}</label>
          <textarea id="career-context" value={taskContext} onChange={e => setTaskContext(e.target.value)} maxLength={4000} rows={2} className="mt-1 w-full resize-none rounded-lg border border-blue-100 bg-white p-2 text-sm" placeholder="留空则结合已有个人画像开始" />
          <Button size="sm" className="mt-2" disabled={!connected || waiting} onClick={startTask}>{waiting ? "请等待当前任务结束" : !connected ? "等待连接…" : task.mode === "match" ? "开始匹配" : "开始面试"}</Button>
        </>}
      </section>}
      {taskError && <p role="alert" className="px-4 py-2 text-xs text-red-600">{taskError}</p>}

      {/* Messages */}
      <div className="min-h-0 flex-1 overflow-hidden">
        <ChatMessageList messages={messages} />
      </div>
      {waiting && <p role="status" className="px-4 py-2 text-xs text-slate-500">处理中…</p>}

      {/* Agent Tags */}
      <div className="border-t border-slate-100 px-3 py-2 flex flex-wrap gap-1.5">
        {visibleAgents.map((agent) => (
          <button
            key={agent.id}
            onClick={() => switchAgent(agent.id)}
            disabled={!connected || waiting}
            aria-pressed={currentAgent === agent.id}
            className={`shrink-0 px-2.5 py-1 rounded-full text-xs font-medium transition-colors disabled:opacity-50 ${
              currentAgent === agent.id
                ? "bg-blue-100 text-blue-700 ring-1 ring-blue-300"
                : "bg-gray-100 text-gray-600 hover:bg-gray-200"
            }`}
          >
            <span className="mr-1">{agent.icon}</span>
            {agent.label}
          </button>
        ))}
      </div>

      {/* Input */}
      <ChatInput
        onSend={handleSend}
        disabled={!connected || waiting || Boolean(task)}
        placeholder={!userInfo ? "登录后发送消息" : connected ? "输入消息…" : "连接恢复后即可发送消息"}
        onClear={clearMessages}
      />
      </div>
    </dialog>
    </>
  );
}
