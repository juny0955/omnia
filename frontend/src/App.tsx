import { useEffect, useState } from 'react'
import { LoginPage } from './auth/LoginPage.tsx'
import { clearSession, loadSession, saveSession, type Session } from './auth/session.ts'

function App() {
  const [session, setSession] = useState(loadSession)

  function signIn(next: Session) {
    saveSession(next)
    setSession(next)
  }

  function signOut() {
    clearSession()
    setSession(null)
  }

  useEffect(() => {
    if (!session) return
    const timer = setTimeout(signOut, Date.parse(session.expiresAt) - Date.now())
    return () => clearTimeout(timer)
  }, [session])

  if (!session) return <LoginPage onLogin={signIn} />

  return (
    <main className="centered">
      <div className="panel">
        <header>
          <h1>Omnia</h1>
          <p>로그인했습니다.</p>
        </header>
        <button className="button button-secondary" onClick={signOut}>
          로그아웃
        </button>
      </div>
    </main>
  )
}

export default App
