import { Button } from "@/components/ui/button"

interface QueryFeedbackProps {
  loading?: boolean
  error?: string | null
  onRetry: () => void
  empty?: string
}

export function QueryFeedback({ loading, error, onRetry, empty }: QueryFeedbackProps) {
  return <div className="flex min-h-32 flex-col items-center justify-center gap-3 p-4 text-center text-sm">
    {loading ? <p role="status" className="text-muted-foreground">加载中…</p>
      : error ? <><p role="alert" className="max-w-full break-words text-destructive">{error}</p><Button variant="outline" onClick={onRetry}>重试</Button></>
      : <p role="status" className="text-muted-foreground">{empty}</p>}
  </div>
}
