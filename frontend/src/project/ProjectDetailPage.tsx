import './project.css'
import { Pencil } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams, useSearchParams } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { Tabs } from '../components/Tabs.tsx'
import { DocumentsTab } from './DocumentsTab.tsx'
import { EditProjectDialog } from './ProjectDialogs.tsx'
import { ProjectOverview } from './ProjectOverview.tsx'
import { ProjectStatusBadge } from './ProjectStatusBadge.tsx'
import { TasksTab } from './TasksTab.tsx'
import type { Project, Task } from './types.ts'

const TABS = ['개요', '작업', '문서'] as const
type Tab = (typeof TABS)[number]

export function ProjectDetailPage() {
  const { projectId = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const tab = TABS.find((name) => name === params.get('tab')) ?? '개요'
  const [editing, setEditing] = useState(false)
  const project = useResource<Project>(`/api/admin/projects/${projectId}`)
  const tasks = useResource<Task[]>(`/api/admin/projects/${projectId}/tasks`)

  function selectTab(next: Tab) {
    setParams(next === '개요' ? {} : { tab: next }, { replace: true })
  }

  return (
    <div className="panel-page project-detail-page">
      <p className="crumbs">
        <Link to="/projects">Projects</Link>
      </p>

      {project.loading && <p className="note">불러오는 중…</p>}
      {project.error && (
        <p className="error" role="alert">
          {project.error}
        </p>
      )}

      {project.data && (
        <>
          <header className="page-header project-header">
            <h1>{project.data.name}</h1>
            <span className="actions">
              <ProjectStatusBadge status={project.data.status} />
              <button type="button" className="button button-secondary" onClick={() => setEditing(true)}>
                <Pencil size={16} aria-hidden />
                수정
              </button>
            </span>
          </header>

          <div className="document-tabs">
            <Tabs options={TABS} value={tab} onChange={selectTab} />
          </div>

          {tab === '개요' && <ProjectOverview project={project.data} tasks={tasks.data} error={tasks.error} />}
          {tab === '작업' && tasks.data && <TasksTab projectId={projectId} tasks={tasks.data} reload={tasks.reload} />}
          {tab === '작업' && tasks.error && (
            <p className="error" role="alert">
              {tasks.error}
            </p>
          )}
          {tab === '작업' && tasks.loading && <p className="note">불러오는 중…</p>}
          {tab === '문서' && <DocumentsTab projectId={projectId} />}

          {editing && <EditProjectDialog project={project.data} onSaved={project.reload} onClose={() => setEditing(false)} />}
        </>
      )}
    </div>
  )
}
