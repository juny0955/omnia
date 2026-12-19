import { lazy, Suspense, useEffect, useState, type ReactNode } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { UNAUTHORIZED } from './api/client.ts'
import { LoginPage } from './auth/LoginPage.tsx'
import { clearSession, loadSession, saveSession, type Session } from './auth/session.ts'
import { PageHeader } from './components/PageHeader.tsx'
import { CurationPage } from './curation/CurationPage.tsx'
import { ExecutionsPage } from './executions/ExecutionsPage.tsx'
import { InboxPage } from './inbox/InboxPage.tsx'
import { DocumentPage } from './knowledge/DocumentPage.tsx'
import { KnowledgePage } from './knowledge/KnowledgePage.tsx'
import { TagsPage } from './knowledge/TagsPage.tsx'
import { AppLayout } from './layout/AppLayout.tsx'
import { PAGES } from './layout/pages.ts'
import { MachinesPage } from './machines/MachinesPage.tsx'
import { MemoryPage } from './memory/MemoryPage.tsx'
import { MonitoringPage } from './monitoring/MonitoringPage.tsx'
import { ModelsPage } from './models/ModelsPage.tsx'
import { OverviewPage } from './overview/OverviewPage.tsx'
import { ProjectDocumentPage } from './project/ProjectDocumentPage.tsx'
import { ProjectDetailPage } from './project/ProjectDetailPage.tsx'
import { ProjectsPage } from './project/ProjectsPage.tsx'
import { RegistryPage } from './registry/RegistryPage.tsx'
import { RuntimePage } from './runtime/RuntimePage.tsx'
import { SettingsPage } from './settings/SettingsPage.tsx'

const GraphPage = lazy(() => import('./knowledge/GraphPage.tsx').then((m) => ({ default: m.GraphPage })))

const ELEMENTS: Record<string, ReactNode> = {
  '/': <OverviewPage />,
  '/machines': <MachinesPage />,
  '/inbox': <InboxPage />,
  '/curation': <CurationPage />,
  '/knowledge': <KnowledgePage />,
  '/tags': <TagsPage />,
  '/memory': <MemoryPage />,
  '/projects': <ProjectsPage />,
  '/executions': <ExecutionsPage />,
  '/models': <ModelsPage />,
  '/monitoring': <MonitoringPage />,
  '/runtime': <RuntimePage />,
  '/registry': <RegistryPage />,
  '/settings': <SettingsPage />,
}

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

  useEffect(() => {
    const expire = () => setSession(null)
    window.addEventListener(UNAUTHORIZED, expire)
    return () => window.removeEventListener(UNAUTHORIZED, expire)
  }, [])

  if (!session) return <LoginPage onLogin={signIn} />

  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AppLayout onLogout={signOut} />}>
          {PAGES.map((page) => (
            <Route
              key={page.path}
              path={page.path}
              element={ELEMENTS[page.path] ?? <PageHeader title={page.title} />}
            />
          ))}
          <Route path="/agents" element={<Navigate to="/machines" replace />} />
          <Route path="/projects/:projectId" element={<ProjectDetailPage />} />
          <Route path="/projects/:projectId/documents/:documentId" element={<ProjectDocumentPage />} />
          <Route path="/knowledge/graph" element={<Suspense fallback={<p className="note">불러오는 중…</p>}><GraphPage /></Suspense>} />
          <Route path="/knowledge/:documentId" element={<DocumentPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  )
}

export default App
