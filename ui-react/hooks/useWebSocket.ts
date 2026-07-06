"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { wsClient, WsResponseMessage } from "@/lib/ws";

const STORAGE_KEY = "jobclaw_chat_history";
const MAX_MESSAGES = 50;

export interface ChatMessage {
  id: string;
  role: "user" | "assistant";
  content: string;
  thinking?: string;
  tool?: string;
  toolResult?: string;
  timestamp: number;
  streaming?: boolean;
}

function loadHistory(): ChatMessage[] {
  if (typeof window === "undefined") return [];
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const list: ChatMessage[] = JSON.parse(raw);
    return list.filter((m) => !m.streaming).slice(-MAX_MESSAGES);
  } catch {
    return [];
  }
}

function saveHistory(messages: ChatMessage[]) {
  if (typeof window === "undefined") return;
  try {
    const finished = messages.filter((m) => !m.streaming).slice(-MAX_MESSAGES);
    localStorage.setItem(STORAGE_KEY, JSON.stringify(finished));
  } catch { /* ignore */ }
}

export function useWebSocket() {
  const [connected, setConnected] = useState(false);
  const [messages, setMessages] = useState<ChatMessage[]>(loadHistory);

  // 流式消息映射：后端 msgId → 前端 assistant 消息 ID
  const rspIdMapRef = useRef<Map<string, string>>(new Map());

  useEffect(() => { saveHistory(messages); }, [messages]);

  const appendAssistant = useCallback((content: string, extra?: Partial<ChatMessage>) => {
    setMessages((prev) => [
      ...prev,
      {
        id: `asst_${Date.now()}_${Math.random().toString(36).slice(2)}`,
        role: "assistant",
        content,
        timestamp: Date.now(),
        streaming: false,
        ...extra,
      },
    ]);
  }, []);

  const handleMessage = useCallback((msg: WsResponseMessage) => {
    const backendMsgId = msg.msgId;

    // ---- stream_done：结束流式状态 ----
    if (msg.type === "stream_done") {
      const asstId = backendMsgId ? rspIdMapRef.current.get(backendMsgId) : undefined;
      if (asstId) {
        setMessages((prev) =>
          prev.map((m) => (m.id === asstId ? { ...m, streaming: false } : m))
        );
        rspIdMapRef.current.delete(backendMsgId!);
      }
      return;
    }

    // ---- error ----
    if (msg.type === "error") {
      appendAssistant(msg.content || "请求处理出错，请稍后重试");
      return;
    }

    // ---- text：后端同步响应（系统命令、非流式 Agent 等），直接新建消息 ----
    if (msg.type === "text") {
      appendAssistant(msg.content || "");
      return;
    }

    // ---- stream chunk ----
    if (!backendMsgId) return;

    setMessages((prev) => {
      let asstId = rspIdMapRef.current.get(backendMsgId);

      if (!asstId) {
        // 首个 chunk：创建 assistant 消息
        asstId = `asst_${backendMsgId}_${Date.now()}`;
        rspIdMapRef.current.set(backendMsgId, asstId);
        return [
          ...prev,
          {
            id: asstId,
            role: "assistant" as const,
            content: msg.content || "",
            thinking: msg.thinking || undefined,
            tool: msg.tool || undefined,
            toolResult: msg.toolResult || undefined,
            timestamp: Date.now(),
            streaming: true,
          },
        ];
      }

      // 后续 chunk：追加内容
      return prev.map((m) => {
        if (m.id !== asstId) return m;
        return {
          ...m,
          content: m.content + (msg.content || ""),
          thinking: (m.thinking || "") + (msg.thinking || "") || undefined,
          tool: (m.tool || "") + (msg.tool ? msg.tool + "\n" : "") || undefined,
          toolResult: (m.toolResult || "") + (msg.toolResult ? msg.toolResult + "\n" : "") || undefined,
          streaming: true,
        };
      });
    });
  }, [appendAssistant]);

  const connect = useCallback(
    (token: string, userId: string) => {
      wsClient.onMessage(handleMessage);
      wsClient.onConnectionChange(setConnected);
      wsClient.connect(token, userId);
    },
    [handleMessage]
  );

  const disconnect = useCallback(() => {
    wsClient.disconnect();
    setConnected(false);
  }, []);

  const sendMessage = useCallback(
    (message: string, files?: string[], medias?: string[]) => {
      const msgId = `msg_${Date.now()}_${Math.random().toString(36).slice(2)}`;
      setMessages((msgs) => [
        ...msgs,
        { id: msgId, role: "user", content: message, timestamp: Date.now() },
      ]);
      wsClient.sendMessage({ msgId, message, files, medias });
    },
    []
  );

  const clearMessages = useCallback(() => {
    setMessages([]);
    rspIdMapRef.current.clear();
  }, []);

  return { connected, messages, connect, disconnect, sendMessage, clearMessages };
}
