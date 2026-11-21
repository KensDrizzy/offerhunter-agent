"use client";

import { useEffect, useState } from "react";
import { RotateCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { QueryFeedback } from "@/components/ui/query-feedback";
import { getPersonalQuota } from "@/lib/api";

const format = new Intl.NumberFormat("zh-CN");
const phases: Record<string, string> = { RESERVE: "预占", SETTLE: "结算", RELEASE: "释放", GRANT: "发放" };

export function TokenQuotaSection() {
  const [quota, setQuota] = useState<Awaited<ReturnType<typeof getPersonalQuota>> | null>(null);
  const [error, setError] = useState<string>("");
  const [loading, setLoading] = useState<boolean>(true);
  const [revision, setRevision] = useState<number>(0);
  const refresh = () => setRevision(value => value + 1);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    getPersonalQuota().then(result => { if (active) setQuota(result); })
      .catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : "额度查询失败"); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [revision]);

  const b = quota?.balance;
  // AIDEV-NOTE: AI-GENERATED 预占从三类余额的合计中扣除，结算前免费余额不变。
  const available = b ? Math.max(0, b.dailyRemaining + b.vipRemaining + b.addonRemaining - b.frozenTokens) : 0;

  return <section aria-label="Token 额度" aria-busy={loading} className="rounded-2xl border border-slate-200 bg-white p-4 sm:p-5">
    <div className="flex items-center justify-between gap-2">
      <h3 className="font-semibold text-slate-900">Token 额度</h3>
      <Button size="sm" variant="ghost" disabled={loading} onClick={refresh} aria-label="刷新额度"><RotateCw className="mr-1 h-4 w-4" />刷新</Button>
    </div>
    {error || !quota || !b ? <QueryFeedback loading={loading} error={error} onRetry={refresh} /> : <>
      <dl className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-4">
        <Amount label="当前可用" value={available} accent />
        <Amount label="预占中" value={b.frozenTokens} />
        <Amount label="今日免费余额" value={b.dailyRemaining} />
        <Amount label="每日免费赠额" value={b.dailyFreeTokens} />
        {b.vipRemaining > 0 && <Amount label="会员包余额" value={b.vipRemaining} />}
        {b.addonRemaining > 0 && <Amount label="加油包余额" value={b.addonRemaining} />}
      </dl>
      <h4 className="mb-1 mt-5 text-sm font-medium">最近额度流水</h4>
      {quota.entries.length === 0 ? <p className="text-sm text-slate-500">暂无额度流水</p> :
        <ul className="divide-y divide-slate-100">{quota.entries.map(entry => <li key={entry.id} className="flex items-center gap-3 py-2 text-sm">
          <span className="w-11 shrink-0 font-medium">{phases[entry.phase] ?? entry.phase}</span>
          <time className="text-xs text-slate-500">{new Date(entry.createTime).toLocaleTimeString("zh-CN", { hour12: false })}</time>
          <span className="truncate text-xs text-slate-500" title={entry.bizId}>{entry.bizId.slice(-8)}</span>
          <span className="ml-auto text-right tabular-nums">{entry.status !== "SUCCESS" ? entry.status : format.format(
            entry.phase === "RESERVE" || entry.phase === "RELEASE" ? entry.reservedTokens : entry.actualTokens)}</span>
        </li>)}</ul>}
    </>}
  </section>;
}

function Amount({ label, value, accent }: { label: string; value: number; accent?: boolean }) {
  return <div className={accent ? "rounded-xl bg-blue-50 p-3 text-blue-800" : "rounded-xl bg-slate-50 p-3 text-slate-900"}>
    <dt className="text-xs">{label}</dt>
    <dd className="mt-1 text-xl font-semibold tabular-nums">{value == null ? "—" : format.format(value)}</dd>
  </div>;
}
