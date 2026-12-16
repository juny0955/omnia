import {
  Activity,
  BookOpen,
  Bot,
  Brain,
  FolderKanban,
  History,
  Inbox,
  LayoutDashboard,
  Library,
  Monitor,
  Settings,
  Sparkles,
  Tags,
  Workflow,
  type LucideIcon,
} from 'lucide-react'

export type Page = { path: string; title: string; icon: LucideIcon }

export const NAV_GROUPS: { label?: string; separated?: boolean; pages: Page[] }[] = [
  { pages: [{ path: '/', title: 'Overview', icon: LayoutDashboard }] },
  {
    label: 'Workspace',
    pages: [
      { path: '/projects', title: 'Projects', icon: FolderKanban },
      { path: '/inbox', title: 'Inbox', icon: Inbox },
      { path: '/curation', title: 'Curation', icon: Sparkles },
      { path: '/knowledge', title: 'Knowledge', icon: BookOpen },
      { path: '/tags', title: 'Tags', icon: Tags },
    ],
  },
  {
    label: 'AI Platform',
    pages: [
      { path: '/registry', title: 'Registry', icon: Library },
      { path: '/machines', title: 'Machines', icon: Monitor },
      { path: '/agents', title: 'Agents', icon: Bot },
      { path: '/runtime', title: 'Runtime', icon: Workflow },
      { path: '/executions', title: 'Executions', icon: History },
      { path: '/models', title: 'Models', icon: Brain },
    ],
  },
  {
    label: 'System',
    separated: true,
    pages: [
      { path: '/monitoring', title: 'Monitoring', icon: Activity },
      { path: '/settings', title: 'Settings', icon: Settings },
    ],
  },
]

export const PAGES = NAV_GROUPS.flatMap((group) => group.pages)
