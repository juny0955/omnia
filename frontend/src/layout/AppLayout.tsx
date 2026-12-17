import { ChevronsUpDown, CircleUser, LogOut, Menu, Search } from 'lucide-react'
import { useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { NAV_GROUPS } from './pages.ts'

export function AppLayout({ onLogout }: { onLogout: () => void }) {
  const [open, setOpen] = useState(false)

  return (
    <div className="app">
      <aside className="sidebar" data-open={open}>
        <div className="brand">
          <span className="brand-mark">O</span>
          <strong>Omnia</strong>
          <ChevronsUpDown className="brand-chevron" size={16} aria-hidden />
          <button
            type="button"
            className="menu-toggle"
            aria-label="메뉴"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
          >
            <Menu size={18} aria-hidden />
          </button>
        </div>

        <div className="sidebar-body">
          <button type="button" className="search" disabled>
            <Search size={16} aria-hidden />
            <span>Search anything</span>
            <kbd>⌘ K</kbd>
          </button>

          <nav>
            {NAV_GROUPS.map((group) => (
              <div
                key={group.label ?? 'top'}
                className={group.separated ? 'nav-group separated' : 'nav-group'}
              >
                {group.label && <p className="nav-label">{group.label}</p>}
                {group.pages.map((page) => (
                  <NavLink
                    key={page.path}
                    to={page.path}
                    end={page.path === '/'}
                    className="nav-link"
                    onClick={() => setOpen(false)}
                  >
                    <page.icon size={16} aria-hidden />
                    {page.title}
                    {page.experimental && <span className="badge">실험</span>}
                  </NavLink>
                ))}
              </div>
            ))}
          </nav>

          <details className="account">
            <summary>
              <CircleUser size={20} aria-hidden />
              <span>
                <strong>Admin</strong>
                <small>Personal Workspace</small>
              </span>
              <ChevronsUpDown size={16} aria-hidden />
            </summary>
            <button type="button" className="account-item" onClick={onLogout}>
              <LogOut size={16} aria-hidden />
              로그아웃
            </button>
          </details>
        </div>
      </aside>
      <main className="content">
        <Outlet />
      </main>
    </div>
  )
}
