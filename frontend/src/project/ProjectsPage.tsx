import './project.css'
import { Pencil, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { PageHeader } from '../components/PageHeader.tsx'
import { CreateProjectDialog, EditProjectDialog } from './ProjectDialogs.tsx'
import { ProjectStatusBadge } from './ProjectStatusBadge.tsx'
import { formatDate, PROJECT_STATUSES, PROJECT_STATUS_LABELS, type Project } from './types.ts'

export function ProjectsPage() {
  const [status, setStatus] = useState('')
  const [creating, setCreating] = useState(false)
  const [editing, setEditing] = useState<Project | null>(null)
  const projects = useResource<Project[]>(`/api/admin/projects${status ? `?status=${status}` : ''}`)

  return (
    <div className="panel-page project-list-page">
      <PageHeader title="Projects">
        <div className="filter-toolbar">
          <select
            className="input pill"
            aria-label="상태"
            value={status}
            onChange={(event) => setStatus(event.target.value)}
          >
            <option value="">전체 상태</option>
            {PROJECT_STATUSES.map((value) => (
              <option key={value} value={value}>
                {PROJECT_STATUS_LABELS[value]}
              </option>
            ))}
          </select>
          <button type="button" className="button button-primary" onClick={() => setCreating(true)}>
            <Plus size={16} aria-hidden />
            프로젝트 생성
          </button>
        </div>
      </PageHeader>

      {projects.loading && <p className="note">불러오는 중…</p>}
      {projects.error && (
        <p className="error" role="alert">
          {projects.error}
        </p>
      )}
      {projects.data?.length === 0 && <p className="note">프로젝트가 없습니다.</p>}
      <ul className="card-list project-list">
        {projects.data?.map((project) => (
          <li key={project.id} className="inbox-item project-item dense-row">
            <div className="inbox-row project-item-main">
              <h3>
                <Link className="link-plain" to={`/projects/${project.id}`}>
                  {project.name}
                </Link>
              </h3>
              <span className="actions">
                <ProjectStatusBadge status={project.status} />
                <button
                  type="button"
                  className="icon-button"
                  aria-label={`${project.name} 수정`}
                  onClick={() => setEditing(project)}
                >
                  <Pencil size={16} aria-hidden />
                </button>
              </span>
            </div>
            {project.description && <p className="preview">{project.description}</p>}
            <p className="note">수정 {formatDate(project.updatedAt)}</p>
          </li>
        ))}
      </ul>

      {creating && <CreateProjectDialog onSaved={projects.reload} onClose={() => setCreating(false)} />}
      {editing && <EditProjectDialog project={editing} onSaved={projects.reload} onClose={() => setEditing(null)} />}
    </div>
  )
}
