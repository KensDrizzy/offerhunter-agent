"use client";

import { useConfigLoader } from "@/hooks/useConfigLoader";
import { QueryFeedback } from "@/components/ui/query-feedback";
import { Suspense, useState, useCallback, useEffect } from "react";
import { useLoginModal } from "@/hooks/useLoginModal";
import Link from "next/link";
import { User, ChevronDown } from "lucide-react";
import { Button } from "@/components/ui/button";
import { PiLogo } from "@/components/brand/PiLogo";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog";
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
} from "@/components/ui/dropdown-menu";
import { useRouter, usePathname, useSearchParams } from "next/navigation";
import { useLoginUser } from "@/hooks/useLoginUser";
import { useToast } from "@/hooks/use-toast";
import { getConfigValue } from "@/lib/config";
import { getWxSseUrl, postWxCallback, GlobalConfigItemValue, getUserDetail, devWxLogin } from "@/lib/api";
import { useSSE } from "@/hooks/useSSE";
import { FloatingChatButton } from "@/components/chat/FloatingChatButton";
import { SiteFooter } from "./SiteFooter";

const adminDomains = [
  { label: "Agent作业台", href: "/admin/progress", paths: ["/admin/progress"] },
  { label: "采集工作台", href: "/admin/entry", paths: ["/admin/entry", "/admin/drafts", "/admin/jobs"] },
  { label: "采集源管理", href: "/admin/sources", paths: ["/admin/sources"] },
  { label: "平台配置", href: "/admin/llm-providers", paths: ["/admin/llm-providers", "/admin/llm-monitor", "/admin/dict", "/admin/users", "/admin/coupon", "/admin/user-config"] },
];

function AdminDomainNav({ pathname }: { pathname: string | null }) {
  const searchParams = useSearchParams();
  const agentScoped =
    searchParams.get("runnerType") === "agent" ||
    pathname === "/admin/progress" ||
    Boolean(pathname?.startsWith("/admin/progress/"));
  const sourceScoped =
    !agentScoped &&
    Boolean(searchParams.get("sourceId") || searchParams.get("sourceTaskId")) &&
    ["/admin/entry", "/admin/drafts", "/admin/jobs"].some((path) => pathname === path || pathname?.startsWith(`${path}/`));

  return <AdminDomainNavContent pathname={pathname} agentScoped={agentScoped} sourceScoped={sourceScoped} />;
}

function AdminDomainNavFallback({ pathname }: { pathname: string | null }) {
  return <AdminDomainNavContent pathname={pathname} agentScoped={false} sourceScoped={false} />;
}

function AdminDomainNavContent({ pathname, agentScoped, sourceScoped }: { pathname: string | null; agentScoped: boolean; sourceScoped: boolean }) {
  return (
    <nav className="flex min-w-0 items-center gap-1 overflow-x-auto whitespace-nowrap rounded-xl bg-slate-100/70 p-1">
      {adminDomains.map((domain) => {
        const active = agentScoped
          ? domain.href === "/admin/progress"
          : sourceScoped
          ? domain.href === "/admin/sources"
          : domain.paths.some((path) => pathname === path || pathname?.startsWith(`${path}/`));
        return (
          <a
            key={domain.href}
            href={domain.href}
            className={`rounded-md px-3 py-1.5 text-sm font-medium transition-colors ${
              active
                ? "bg-white text-blue-600 shadow-sm"
                : "text-gray-600 hover:bg-white hover:text-blue-600"
            }`}
          >
            {domain.label}
          </a>
        );
      })}
    </nav>
  );
}

export default function AppLayout({ children }: { children: React.ReactNode }) {
  const { toast } = useToast();
  const router = useRouter();
  const pathname = usePathname();
  const { loginOpen, setLoginOpen } = useLoginModal();
  const [qrError, setQrError] = useState<string>("");
  const [qrAttempt, setQrAttempt] = useState<number>(0);
  const [qr, setQr] = useState("");
  const [code, setCode] = useState("");
  const [session, setSession] = useState("");
  const [mounted, setMounted] = useState(false);
  const [localHost, setLocalHost] = useState(false);
  const [loginLoading, setLoginLoading] = useState(false);
  const [adminLoading, setAdminLoading] = useState(false);
  const { userInfo, setUserInfo, logout } = useLoginUser();
  const [sseUrl, setSseUrl] = useState("");
  const [env, setEnv] = useState<GlobalConfigItemValue[]>([]);

  useEffect(() => {
    setMounted(true);
    setLocalHost(
      ["localhost", "127.0.0.1", "::1"].includes(window.location.hostname)
    );
  }, []);

  const loginConfig = useConfigLoader(() => getConfigValue("site", "env").then(setEnv));

  const isDevEnv = env.some(
    (item) => String(item.value).toLowerCase() === "dev"
  );
  const localLoginEnabled = mounted && (localHost || isDevEnv);

  useEffect(() => {
    setQr(""); setCode(""); setQrError("");
    if (loginOpen && !localLoginEnabled && !loginConfig.loading && !loginConfig.error) {
      setSseUrl(`${getWxSseUrl()}?retry=${qrAttempt}`);
    } else {
      setSseUrl("");
    }
  }, [loginOpen, localLoginEnabled, loginConfig.loading, loginConfig.error, qrAttempt]);

  const handleSSE = useCallback(
    (type: string, payload: string) => {
      if (type === "qr") setQr(payload);
      if (type === "init") setCode(payload);
      if (type === "login") {
        setSession(payload);
        setLoginOpen(false);
        if (payload) {
          document.cookie = payload;
          const token = payload.substring(
            payload.indexOf("=") + 1,
            payload.indexOf(";")
          );
          // 解析 jwt 并设置全局用户信息
          const jwt = (() => {
            try {
              const base64Url = token.split(".")[1];
              const base64 = base64Url.replace(/-/g, "+").replace(/_/g, "/");
              const jsonPayload = decodeURIComponent(
                atob(base64)
                  .split("")
                  .map(function (c) {
                    return (
                      "%" + ("00" + c.charCodeAt(0).toString(16)).slice(-2)
                    );
                  })
                  .join("")
              );
              return JSON.parse(jsonPayload);
            } catch {
              return null;
            }
          })();
          if (jwt) {
            const info = {
              userId: jwt.uid,
              role: jwt.r,
              nickname: jwt.un,
              avatar: jwt.av,
              timestamp: Date.now(),
            };
            setUserInfo(info);
            if (typeof window !== "undefined") {
              localStorage.setItem("oc-user", JSON.stringify(info));
              localStorage.setItem("oc-token", token);
            }

            // 自动刷新当前页面
            window.location.reload();
          }
        }
      }
    },
    [setUserInfo]
  );

  // AIDEV-NOTE: AI-GENERATED 扫码连接失败不再永久停留加载态。
  const handleQrError = useCallback(() => setQrError("扫码登录连接失败"), []);
  useSSE(sseUrl, handleSSE, handleQrError);

  const handleWxLogin = async (type: "user" | "admin", code: String) => {
    const content = type === "user" ? "login" : "admin";
    const xml = `<xml><URL><![CDATA[https://hhui.top]]></URL><ToUserName><![CDATA[一灰灰blog]]></ToUserName><FromUserName><![CDATA[demoUser-${content}]]></FromUserName><CreateTime>${Math.floor(
      Date.now() / 1000
    )}</CreateTime><MsgType><![CDATA[text]]></MsgType><Content><![CDATA[${code}]]></Content><MsgId>${Date.now()}</MsgId></xml>`;
    try {
      if (type === "user") setLoginLoading(true);
      else setAdminLoading(true);
      await postWxCallback(xml);
    } catch (err) {
      toast({
        title: "登录提醒",
        description: "登录失败，请刷新后重试",
        variant: "destructive",
      });
    } finally {
      setLoginLoading(false);
      setAdminLoading(false);
    }
  };

  const handleDevLogin = async (type: "user" | "admin") => {
    try {
      if (type === "user") setLoginLoading(true);
      else setAdminLoading(true);

      const data = await devWxLogin(type);
      const info = {
        userId: data.user.userId,
        role: data.user.role,
        nickname: data.user.displayName,
        avatar: data.user.avatar,
        timestamp: Date.now(),
      };
      setUserInfo(info);
      localStorage.setItem("oc-user", JSON.stringify(info));
      localStorage.setItem("oc-token", data.token);
      setLoginOpen(false);
      window.location.reload();
    } catch (err) {
      toast({
        title: "登录提醒",
        description: err instanceof Error ? err.message : "本地登录失败，请检查后端服务和数据库初始化情况",
        variant: "destructive",
      });
    } finally {
      setLoginLoading(false);
      setAdminLoading(false);
    }
  };

  // Periodically check user info validity (5 minutes)
  useEffect(() => {
    const checkUserInfoValidity = async () => {
      if (userInfo && userInfo.timestamp) {
        const now = Date.now();
        const fiveMinutes = 5 * 60 * 1000; // 5分钟有效期
        if (now - userInfo.timestamp > fiveMinutes) {
          try {
            const updatedUser = await getUserDetail();
            if (updatedUser) {
              const info = {
                userId: updatedUser.userId,
                role: updatedUser.role,
                nickname: updatedUser.displayName,
                avatar: updatedUser.avatar,
                timestamp: now,
              };
              setUserInfo(info);
              if (typeof window !== "undefined") {
                localStorage.setItem("oc-user", JSON.stringify(info));
              }
            }
          } catch (error) {
            console.error("Failed to update user info:", error);
          }
        }
      }
    };

    // Check immediately on mount
    checkUserInfoValidity();

    // Then check every 30 seconds
    const interval = setInterval(checkUserInfoValidity, 30000);

    return () => clearInterval(interval);
  }, [userInfo, setUserInfo]);

  return (
    <div className={`min-h-screen flex flex-col ${pathname?.startsWith("/admin") ? "bg-[#f7f8fa]" : "public-site"}`}>
      {/* 顶部导航栏 */}
      <header className="fixed top-0 left-0 right-0 z-30 border-b border-slate-200/75 bg-white/85 backdrop-blur-xl supports-[backdrop-filter]:bg-white/75">
        <div className={pathname?.startsWith("/admin") ? "px-4 sm:px-8" : "mx-auto w-full max-w-7xl px-4 sm:px-8"}>
          <div className="flex h-16 items-center justify-between gap-2">
            <div className="flex min-w-0 items-center gap-2.5 sm:gap-8">
              <div className="flex shrink-0 items-center">
                {pathname?.startsWith("/admin") ? (
                  <div className="h-16 flex items-center justify-center font-bold text-xl tracking-wide mb-0 select-none">
                    <a
                      href="/"
                      className="inline-flex items-center rounded-md transition-opacity hover:opacity-80 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2"
                      title="返回用户端"
                    >
                      <PiLogo wordmarkClassName="hidden sm:inline whitespace-nowrap" />
                    </a>
                  </div>
                ) : (
                  <Link
                    href="/"
                    className="inline-flex items-center rounded-lg transition-opacity hover:opacity-85 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-600 focus-visible:ring-offset-2"
                  >
                    <PiLogo
                      markClassName="h-8 w-8 sm:h-9 sm:w-9 shadow-sm shadow-blue-600/15 rounded-full"
                      wordmarkClassName="hidden sm:inline whitespace-nowrap text-[21px] font-bold tracking-tight bg-gradient-to-r from-blue-600 to-indigo-600 bg-clip-text text-transparent"
                    />
                  </Link>
                )}
              </div>
              {pathname?.startsWith("/admin") ? (
                <Suspense fallback={<AdminDomainNavFallback pathname={pathname} />}>
                  <AdminDomainNav pathname={pathname} />
                </Suspense>
              ) : (
                <nav
                  aria-label="主导航"
                  className="flex min-w-0 items-center gap-0.5 whitespace-nowrap rounded-full border border-slate-200/75 bg-slate-100/75 p-1 sm:gap-1"
                >
                  {[
                    { href: "/", label: "找岗位", active: pathname === "/" || pathname === "/internship" || pathname === "/job" },
                    { href: "/internal", label: "内推广场", active: pathname === "/internal" },
                    { href: "/career", label: "求职工作台", active: pathname === "/career" },
                  ].map(item => (
                    <Link
                      key={item.href}
                      href={item.href}
                      aria-current={item.active ? "page" : undefined}
                      className={`rounded-full px-2.5 py-1.5 text-xs font-medium transition-colors sm:px-4 sm:text-[13px] ${
                        item.active
                          ? "bg-white text-blue-700 shadow-[0_1px_2px_rgba(15,23,42,0.06)] ring-1 ring-slate-900/5"
                          : "text-slate-600 hover:text-slate-950"
                      }`}
                    >
                      {item.label}
                    </Link>
                  ))}
                </nav>
              )}
            </div>
            <div className="ml-2 flex shrink-0 items-center gap-3">
              {userInfo ? (
                <DropdownMenu>
                  <DropdownMenuTrigger asChild>
                    <button
                      type="button"
                      aria-label="账户菜单"
                      className="flex cursor-pointer items-center gap-1 rounded-full border border-slate-200/90 bg-white p-1 pr-1.5 shadow-xs transition-colors hover:border-slate-300 sm:pr-2.5"
                    >
                      <img
                        src={userInfo.avatar}
                        alt="avatar"
                        className="h-7 w-7 rounded-full object-cover sm:h-8 sm:w-8"
                        title={userInfo.nickname || `用户${userInfo.userId}`}
                      />
                      <ChevronDown className="hidden h-3.5 w-3.5 text-slate-500 sm:block" />
                    </button>
                  </DropdownMenuTrigger>
                  <DropdownMenuContent align="end">
                    <div className="px-3 py-2">
                      <div className="font-medium">
                        {userInfo.nickname || `用户${userInfo.userId}`}
                      </div>
                      <div className="text-xs text-gray-500">
                        {userInfo.role === 1
                          ? "普通用户"
                          : userInfo.role === 2
                          ? "VIP用户"
                          : userInfo.role === 3
                          ? "管理员"
                          : "未知"}
                      </div>
                    </div>
                    <DropdownMenuSeparator />
                    <DropdownMenuItem
                      onClick={() => {
                        router.push("/user");
                      }}
                    >
                      个人信息
                    </DropdownMenuItem>
                    <DropdownMenuItem onClick={() => router.push("/career?view=applications")}>投递看板</DropdownMenuItem>
                    {userInfo.role === 3 && (
                      <DropdownMenuItem onClick={() => router.push("/admin")}>
                        管理后台
                      </DropdownMenuItem>
                    )}
                    <DropdownMenuSeparator />
                    <DropdownMenuItem onClick={logout}>退出</DropdownMenuItem>
                  </DropdownMenuContent>
                </DropdownMenu>
              ) : (
                mounted && (
                  <Dialog open={loginOpen} onOpenChange={setLoginOpen}>
                    <DialogTrigger asChild>
                      <Button
                        variant="outline"
                        size="sm"
                        className="h-9 rounded-full border-slate-200/90 bg-white px-3.5 text-xs font-medium text-slate-700 shadow-[0_1px_2px_rgba(15,23,42,0.04)] hover:border-blue-200 hover:bg-blue-50/50 hover:text-blue-700 sm:px-4 sm:text-[13px]"
                      >
                        <User className="hidden h-3.5 w-3.5 sm:block" />
                        登录
                      </Button>
                    </DialogTrigger>
                    <DialogContent aria-describedby={undefined}>
                      <DialogHeader>
                        <DialogTitle>{localLoginEnabled ? "本地登录" : "扫码登录"}</DialogTitle>
                      </DialogHeader>
                      {localLoginEnabled ? (
                        <div className="flex flex-col gap-4">
                          <div className="flex gap-4">
                            <Button
                              onClick={() => handleDevLogin("user")}
                              disabled={loginLoading || adminLoading}
                            >
                              {loginLoading ? "登录中..." : "普通用户登录"}
                            </Button>
                            <Button
                              onClick={() => handleDevLogin("admin")}
                              disabled={loginLoading || adminLoading}
                              variant="secondary"
                            >
                              {adminLoading ? "登录中..." : "管理员登录"}
                            </Button>
                          </div>
                        </div>
                      ) : loginConfig.loading || loginConfig.error ? <QueryFeedback {...loginConfig} />
                      : qrError ? <QueryFeedback error={qrError} onRetry={() => setQrAttempt(value => value + 1)} />
                      : qr ? (
                        <div className="flex flex-col items-center">
                          <div className="text-gray text-sm py-1">
                            微信扫码关注后，发送下方验证码
                          </div>
                          <img
                            className="pt-2"
                            src={qr}
                            alt="登录二维码"
                            width={180}
                            height={180}
                          />
                          <div className="mt-2 text-lg font-bold">
                            验证码：{code}
                          </div>
                          {isDevEnv && !localHost && (
                            <div className="flex gap-4 mt-6">
                              <Button
                                onClick={() => handleWxLogin("user", code)}
                                disabled={loginLoading}
                              >
                                {loginLoading ? "登录中..." : "普通用户登录"}
                              </Button>
                              <Button
                                onClick={() => handleWxLogin("admin", code)}
                                disabled={adminLoading}
                                variant="secondary"
                              >
                                {adminLoading ? "登录中..." : "管理员登录"}
                              </Button>
                            </div>
                          )}
                        </div>
                      ) : (
                        <div>二维码加载中…</div>
                      )}
                    </DialogContent>
                  </Dialog>
                )
              )}
            </div>
          </div>
        </div>
      </header>

      {/* 正文内容 */}
      <main className="flex-grow pt-16">{children}</main>

      {!pathname?.startsWith("/admin") && <SiteFooter />}

      {/* 悬浮对话按钮 */}
      <FloatingChatButton />
    </div>
  );
}
