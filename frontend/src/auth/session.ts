export type Session = { token: string; expiresAt: string }

const KEY = 'omnia.session'

export function loadSession(): Session | null {
  try {
    const session: Session | null = JSON.parse(sessionStorage.getItem(KEY) ?? 'null')
    return session && Date.parse(session.expiresAt) > Date.now() ? session : null
  } catch {
    return null
  }
}

export function saveSession(session: Session) {
  sessionStorage.setItem(KEY, JSON.stringify(session))
}

export function clearSession() {
  sessionStorage.removeItem(KEY)
}

export async function login(password: string): Promise<Session> {
  const response = await fetch('/api/admin/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ password }),
  }).catch(() => null)

  if (response?.ok) return response.json()
  if (response?.status === 401) throw new Error('비밀번호가 올바르지 않습니다.')
  if (response?.status === 429) {
    const seconds = Number(response.headers.get('Retry-After'))
    throw new Error(`로그인 시도가 잠겼습니다. ${seconds}초 뒤에 다시 시도하세요.`)
  }
  throw new Error('서버에 연결할 수 없습니다.')
}
