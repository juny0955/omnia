import { useCallback, useEffect, useState } from 'react'
import { api } from './client.ts'

export function useResource<T>(path: string) {
  const [state, setState] = useState<{ path: string; data?: T; error?: string }>({ path })
  const [version, setVersion] = useState(0)

  useEffect(() => {
    let stale = false
    api<T>(path).then(
      (data) => !stale && setState({ path, data }),
      (e: Error) => !stale && setState({ path, error: e.message }),
    )
    return () => {
      stale = true
    }
  }, [path, version])

  const reload = useCallback(() => setVersion((v) => v + 1), [])
  const current = state.path === path ? state : { data: undefined, error: undefined }
  return { data: current.data, error: current.error, loading: !current.data && !current.error, reload }
}
