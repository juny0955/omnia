import { clearSession, loadSession } from '../auth/session.ts'

export const UNAUTHORIZED = 'omnia:unauthorized'

export class ApiError extends Error {
  status: number

  constructor(message: string, status: number) {
    super(message)
    this.status = status
  }
}

export async function api<T = void>(path: string, options: { method?: string; body?: unknown } = {}): Promise<T> {
  const headers: Record<string, string> = {}
  const session = loadSession()
  if (session) headers.Authorization = `Bearer ${session.token}`
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'

  const response = await fetch(path, {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  }).catch(() => null)

  if (!response) throw new Error('서버에 연결할 수 없습니다.')
  if (response.status === 401) {
    clearSession()
    window.dispatchEvent(new Event(UNAUTHORIZED))
    throw new Error('로그인이 만료되었습니다.')
  }
  const text = await response.text()
  if (!response.ok) throw new ApiError(problemDetail(text) ?? `요청에 실패했습니다. (${response.status})`, response.status)
  return (text ? JSON.parse(text) : undefined) as T
}

function problemDetail(text: string): string | undefined {
  try {
    return JSON.parse(text).detail
  } catch {
    return undefined
  }
}
