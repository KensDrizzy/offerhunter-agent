"use client";

import { OPEN_JOB_ASSISTANT_EVENT, type AssistantTask } from "@/lib/chat-events";
import { useEffect, useState } from "react";
import { MessageCircle, Sparkles, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { ChatDialog } from "./ChatDialog";
import { useLoginUser } from "@/hooks/useLoginUser";

interface FloatingChatButtonProps {
  hasUnread?: boolean;
}

export function FloatingChatButton({ hasUnread }: FloatingChatButtonProps) {
  const { userInfo } = useLoginUser();
  const [open, setOpen] = useState<boolean>(false);
  const [task, setTask] = useState<AssistantTask | null>(null);
  useEffect(() => { setTask(null); }, [userInfo?.userId]);
  useEffect(() => {
    const openAssistant = (event: Event) => {
      const detail = (event as CustomEvent<AssistantTask>).detail;
      setTask(detail ?? null);
      setOpen(true);
    };
    window.addEventListener(OPEN_JOB_ASSISTANT_EVENT, openAssistant);
    return () => window.removeEventListener(OPEN_JOB_ASSISTANT_EVENT, openAssistant);
  }, []);

  return (
    <>
      {open && <ChatDialog key={userInfo?.userId ?? "anonymous"} task={task} onTaskHandled={() => setTask(null)} onClose={() => { setOpen(false); setTask(null); }} />}

      <div className="fixed bottom-4 right-4 z-50 sm:bottom-6 sm:right-6">
        <Button
          aria-label={open ? "收起求职助手" : "打开求职助手"}
          onClick={() => setOpen(!open)}
          className={
            open
              ? "h-11 w-11 rounded-full bg-slate-900 p-0 text-white shadow-[0_8px_24px_-4px_rgba(15,23,42,0.35)] ring-4 ring-white/90 hover:bg-slate-800"
              : "h-11 w-11 rounded-full bg-gradient-to-b from-blue-600 to-indigo-600 p-0 text-white shadow-[0_8px_24px_-4px_rgba(37,99,235,0.42)] ring-4 ring-white/90 hover:from-blue-700 hover:to-indigo-700 sm:w-auto sm:gap-2 sm:px-4"
          }
        >
          {open ? (
            <X className="h-5 w-5" />
          ) : (
            <>
              <Sparkles className="hidden h-4 w-4 sm:block" />
              <MessageCircle className="h-5 w-5 sm:hidden" />
              <span className="hidden text-[13px] font-medium tracking-wide sm:inline">求职助手</span>
            </>
          )}
        </Button>

        {hasUnread && !open && (
          <Badge
            variant="destructive"
            className="absolute -top-1 -right-1 h-5 w-5 rounded-full p-0 flex items-center justify-center text-xs"
          >
            1
          </Badge>
        )}
      </div>
    </>
  );
}
