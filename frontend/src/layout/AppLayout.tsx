import { NavLink, Outlet } from 'react-router'
import { PAGES } from './pages.ts'

export function AppLayout({ onLogout }: { onLogout: () => void }) {
  return (
    <div className="app">
      <aside className="sidebar">
        <strong className="brand">Omnia</strong>
        <nav>
          {PAGES.map((page) => (
            <NavLink key={page.path} to={page.path} className="nav-link">
              {page.title}
            </NavLink>
          ))}
        </nav>
        <button type="button" className="button button-secondary" onClick={onLogout}>
          로그아웃
        </button>
      </aside>
      <main className="content">
        <Outlet />
      </main>
    </div>
  )
}
