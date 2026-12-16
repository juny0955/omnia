import { summarize } from './summary.ts'
import { formatDate, type Project, type Task } from './types.ts'

type Props = { project: Project; tasks?: Task[]; error?: string }

export function ProjectOverview({ project, tasks, error }: Props) {
  const summary = tasks && summarize(tasks)
  const stats = [
    { label: '전체 작업', value: summary?.total },
    { label: '진행 중', value: summary?.inProgress },
    { label: '완료', value: summary?.done },
    { label: '진행률', value: summary && `${summary.progress}%` },
  ]

  return (
    <div className="project-overview">
      <dl className="stats stat-cards overview-stats">
        {stats.map((stat) => (
          <div key={stat.label}>
            <dt>{stat.label}</dt>
            <dd className="summary-number">{stat.value ?? '-'}</dd>
          </div>
        ))}
      </dl>
      {summary && (
        <div
          className="progress"
          role="progressbar"
          aria-label="진행률"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={summary.progress}
        >
          <span style={{ width: `${summary.progress}%` }} />
        </div>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      <div className="content-with-aside project-overview-content">
      <div className="project-overview-main">
      <section className="document-section">
        <h2>목표</h2>
        <p className={project.goal ? 'break' : 'note'}>{project.goal || '목표가 없습니다.'}</p>
      </section>
      <section className="document-section">
        <h2>설명</h2>
        <p className={project.description ? 'break' : 'note'}>{project.description || '설명이 없습니다.'}</p>
      </section>
      </div>
      <section className="document-section project-info">
        <h2>정보</h2>
        <dl className="info-list">
          <dt>저장소</dt>
          <dd>
            {project.repositoryUrl ? (
              <a href={project.repositoryUrl} target="_blank" rel="noreferrer">
                {project.repositoryUrl}
              </a>
            ) : (
              '-'
            )}
          </dd>
          <dt>생성</dt>
          <dd>{formatDate(project.createdAt)}</dd>
          <dt>수정</dt>
          <dd>{formatDate(project.updatedAt)}</dd>
        </dl>
      </section>
      </div>
    </div>
  )
}
