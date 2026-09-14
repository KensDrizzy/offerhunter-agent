"use client";

import { OPEN_JOB_ASSISTANT_EVENT } from "@/lib/chat-events";
import { useEffect, useState } from "react";
import { useLoginUser } from "@/hooks/useLoginUser";
import { useWebSocket } from "@/hooks/useWebSocket";
import { ChatMessageList } from "./ChatMessageList";
import { ChatInput } from "./ChatInput";

const QUICK_AGENTS = [
  { id: "default", label: "通用问答", icon: "💬", adminOnly: false },
  { id: "JobRecommendAgent", label: "岗位推荐", icon: "🎯", adminOnly: false },
  { id: "JobFetchAgent", label: "岗位采集", icon: "🕷️", adminOnly: true },
  { id: "profile", label: "个人画像", icon: "👤", adminOnly: true },
  { id: "subscribe", label: "岗位订阅", icon: "🔔", adminOnly: true },
  { id: "preferenceAgent", label: "偏好设置", icon: "⚙️", adminOnly: false },
];

interface ChatDialogProps {
  onClose: () => void;
}

export function ChatDialog({ onClose }: ChatDialogProps) {
  const { userInfo } = useLoginUser();
  const { connected, messages, connect, disconnect, sendMessage, clearMessages } =
    useWebSocket();
  const [minimized, setMinimized] = useState(false);
  const [currentAgent, setCurrentAgent] = useState("default");

  useEffect(() => {
    const restore = () => setMinimized(false);
    window.addEventListener(OPEN_JOB_ASSISTANT_EVENT, restore);
    return () => window.removeEventListener(OPEN_JOB_ASSISTANT_EVENT, restore);
  }, []);

  useEffect(() => {
    if (userInfo) {
      const token = localStorage.getItem("oc-token");
      if (token) {
        connect(token, String(userInfo.userId));
      }
    }
    return () => { disconnect(); };
  }, [userInfo, connect, disconnect]);

  // 监听消息列表中的 /current 响应，提取当前 Agent
  useEffect(() => {
    if (messages.length === 0) return;
    const last = messages[messages.length - 1];
    if (last.role !== "assistant") return;
    // 匹配后端返回的当前 Agent 信息
    const match = last.content.match(/当前.*?[【\[]([a-zA-Z_]+)[】\]]/);
    if (match) setCurrentAgent(match[1]);
  }, [messages]);

  const handleSend = async (message: string, files?: File[]) => {
    if (!userInfo) return;
    let fileIds: string[] | undefined;
    if (files && files.length > 0) {
      const { uploadFile } = await import("@/lib/ws");
      const uploaded = await Promise.all(
        files.map((f) => uploadFile(f, String(userInfo.userId)))
      );
      fileIds = uploaded.map((f) => f?.fileId).filter(Boolean) as string[];
    }
    sendMessage(message, fileIds);
  };

  const switchAgent = (agentId: string) => {
    setCurrentAgent(agentId);
    sendMessage(`/agent ${agentId}`);
  };

  const isAdmin = userInfo?.role === 3;
  const visibleAgents = QUICK_AGENTS.filter((a) => !a.adminOnly || isAdmin);
  const agentLabel = visibleAgents.find((a) => a.id === currentAgent)?.label || currentAgent;

  if (minimized) {
    return (
      <div className="fixed bottom-24 right-6 z-50">
        <button
          onClick={() => setMinimized(false)}
          className="bg-white rounded-lg shadow-lg border px-4 py-2 text-sm font-medium hover:bg-gray-50"
        >
          💬 求职派助手
        </button>
      </div>
    );
  }

  return (
    <div className="fixed bottom-24 right-4 sm:right-6 z-50 w-[460px] max-w-[calc(100vw-2rem)] h-[600px] max-h-[calc(100dvh-8rem)] bg-white rounded-2xl shadow-2xl shadow-slate-900/15 border border-slate-200 flex flex-col overflow-hidden">
      {/* Header */}
      <div className="bg-slate-900 text-white px-4 py-4 flex items-center justify-between">
        <div className="flex items-center gap-2 min-w-0">
          <div className="w-2 h-2 rounded-full bg-emerald-400 shrink-0" />
          <span className="font-medium truncate">求职派助手</span>
          <span className="text-xs opacity-75 bg-white/15 px-1.5 py-0.5 rounded shrink-0">
            {agentLabel}
          </span>
          {!connected && (
            <span className="text-xs opacity-75 shrink-0">(连接中...)</span>
          )}
        </div>
        <div className="flex items-center gap-1 shrink-0">
          <button aria-label="最小化聊天" onClick={() => setMinimized(true)} className="hover:bg-white/10 rounded p-1 text-sm">
            ─
          </button>
          <button aria-label="关闭聊天" onClick={onClose} className="hover:bg-white/10 rounded p-1 text-sm">
            ✕
          </button>
        </div>
      </div>

      {/* Messages */}
      <div className="flex-1 overflow-hidden">
        <ChatMessageList messages={messages} />
      </div>

      {/* Agent Tags */}
      <div className="border-t border-slate-100 px-3 py-2 flex flex-wrap gap-1.5">
        {visibleAgents.map((agent) => (
          <button
            key={agent.id}
            onClick={() => switchAgent(agent.id)}
            className={`shrink-0 px-2.5 py-1 rounded-full text-xs font-medium transition-colors ${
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
        disabled={!connected}
        onClear={clearMessages}
      />
    </div>
  );
}
