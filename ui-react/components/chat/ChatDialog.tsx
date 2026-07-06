"use client";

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
    <div className="fixed bottom-24 right-6 z-50 w-[400px] h-[560px] bg-white rounded-xl shadow-2xl border flex flex-col overflow-hidden">
      {/* Header */}
      <div className="bg-blue-600 text-white px-4 py-3 flex items-center justify-between">
        <div className="flex items-center gap-2 min-w-0">
          <div className="w-2 h-2 rounded-full bg-green-400 animate-pulse shrink-0" />
          <span className="font-medium truncate">求职派助手</span>
          <span className="text-xs opacity-75 bg-blue-500 px-1.5 py-0.5 rounded shrink-0">
            {agentLabel}
          </span>
          {!connected && (
            <span className="text-xs opacity-75 shrink-0">(连接中...)</span>
          )}
        </div>
        <div className="flex items-center gap-1 shrink-0">
          <button onClick={() => setMinimized(true)} className="hover:bg-blue-700 rounded p-1 text-sm">
            ─
          </button>
          <button onClick={onClose} className="hover:bg-blue-700 rounded p-1 text-sm">
            ✕
          </button>
        </div>
      </div>

      {/* Messages */}
      <div className="flex-1 overflow-hidden">
        <ChatMessageList messages={messages} />
      </div>

      {/* Agent Tags */}
      <div className="border-t px-3 py-2 flex gap-1.5 overflow-x-auto">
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
