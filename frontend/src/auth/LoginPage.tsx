import { useState, type SubmitEvent } from 'react'
import { login, type Session } from './session.ts'

export function LoginPage({ onLogin }: { onLogin: (session: Session) => void }) {
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)

  async function submit(event: SubmitEvent) {
    event.preventDefault()
    setPending(true)
    setError('')
    try {
      onLogin(await login(password))
    } catch (e) {
      setError((e as Error).message)
      setPending(false)
    }
  }

  return (
    <main className="centered">
      <div className="panel">
        <header>
          <h1>Omnia</h1>
          <p>관리자 비밀번호를 입력하세요.</p>
        </header>
        <form onSubmit={submit}>
          <label className="field">
            비밀번호
            <input
              className="input"
              type="password"
              autoComplete="current-password"
              autoFocus
              required
              value={password}
              aria-invalid={error !== ''}
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button className="button button-primary" disabled={pending}>
            {pending ? '로그인 중…' : '로그인'}
          </button>
        </form>
      </div>
    </main>
  )
}
