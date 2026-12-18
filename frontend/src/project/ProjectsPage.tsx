import './project.css'
import { Pencil, Plus } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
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

      <ListStatus loading={projects.loading} error={projects.error} empty={projects.data?.length === 0} emptyText={'프로젝트가 없습니다.'} />
      <ul className="project-grid">
        {projects.data?.map((project) => {
          const { todo, inProgress, blocked, done, cancelled } = project.taskCounts
          const counted = todo + inProgress + blocked + done
          const progress = counted === 0 ? 0 : Math.round((done / counted) * 100)
          return (
            <li key={project.id} className="project-card dense-row">
              <div className="project-card-head">
                <h3>
                  <Link className="link-plain" to={`/projects/${project.id}`}>
                    {project.name}
                  </Link>
                </h3>
                <ProjectStatusBadge status={project.status} />
              </div>
              <p className="project-card-description">{project.description || '설명 없음'}</p>
              {project.goal && <p className="project-card-goal">목표 · {project.goal}</p>}
              <div
                className="progress"
                role="progressbar"
                aria-label="진행률"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={progress}
              >
                <span style={{ width: `${progress}%` }} />
              </div>
              <p className="note project-card-counts">
                진행률 {progress}% · 진행 중 {inProgress} · 막힘 {blocked} · 할 일 {todo} · 완료 {done}
                {cancelled > 0 && ` · 취소 ${cancelled}`}
              </p>
              <div className="project-card-foot">
                <span className="note">
                  수정 {formatDate(project.updatedAt)}
                  {project.repositoryUrl && (
                    <>
                      {' · '}
                      <a href={project.repositoryUrl} target="_blank" rel="noreferrer">
                        저장소
                      </a>
                    </>
                  )}
                </span>
                <button
                  type="button"
                  className="icon-button"
                  aria-label={`${project.name} 수정`}
                  onClick={() => setEditing(project)}
                >
                  <Pencil size={16} aria-hidden />
                </button>
              </div>
            </li>
          )
        })}
      </ul>

      {creating && <CreateProjectDialog onSaved={projects.reload} onClose={() => setCreating(false)} />}
      {editing && <EditProjectDialog project={editing} onSaved={projects.reload} onClose={() => setEditing(null)} />}
    </div>
  )
}
