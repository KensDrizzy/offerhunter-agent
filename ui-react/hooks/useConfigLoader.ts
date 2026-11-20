import { useEffect, useRef, useState } from "react"

// AIDEV-NOTE: AI-GENERATED 配置失败可重试，未就绪时禁止使用默认值编辑。
export function useConfigLoader(load: () => Promise<unknown>) {
  const loader = useRef(load)
  loader.current = load
  const [version, setVersion] = useState<number>(0)
  const [loading, setLoading] = useState<boolean>(true)
  const [error, setError] = useState<string>("")
  useEffect(() => {
    let active = true
    setLoading(true); setError("")
    loader.current().catch(cause => {
      if (active) setError(cause instanceof Error ? cause.message : "加载配置失败")
    }).finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [version])
  return { loading, error, onRetry: () => setVersion(value => value + 1) }
}
