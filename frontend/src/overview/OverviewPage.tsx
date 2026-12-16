import { Link } from 'react-router'
import { PageHeader } from '../components/PageHeader.tsx'
import './overview.css'
import { useResource } from '../api/useResource.ts'
import { formatTime } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Run } from '../executions/types.ts'
import type { InboxStats } from '../inbox/types.ts'
import { formatDate, type DocumentSummary, type KnowledgeStats } from '../knowledge/types.ts'

export function OverviewPage() {
  const inbox = useResource<InboxStats>('/api/admin/inbox/stats')
  const knowledge = useResource<KnowledgeStats>('/api/admin/knowledge/stats')
  const documents = useResource<DocumentSummary[]>('/api/admin/knowledge/documents?limit=5')
  const runs = useResource<Run[]>('/api/admin/runtime/runs?limit=200')
  // 스케줄이 잦으면 빈 실행이 대부분이라, 무언가 처리했거나 문제가 난 실행만 고른다.
  const notable = runs.data
    ?.filter((run) => run.succeededItems + run.failedItems > 0 || run.status === 'FAILED' || run.status === 'ABORTED')
    .slice(0, 5)
  const error = inbox.error || knowledge.error || documents.error || runs.error

  const stats = [
    { label: 'Inbox 처리 대기', value: inbox.data?.pending, to: '/inbox' },
    { label: 'Inbox 처리 실패', value: inbox.data?.failed, to: '/inbox' },
    { label: '전체 문서', value: knowledge.data?.documents, to: '/knowledge' },
    { label: '최근 7일 수정', value: knowledge.data?.recentlyUpdated, to: '/knowledge' },
  ]

  return (
    <div className="panel-page overview-page">
      <PageHeader title="Overview" />
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}

      <div className="overview-grid">
        {[stats.slice(0, 2), stats.slice(2)].map((group) => (
          <dl className="stats stat-cards overview-stats" key={group[0].label}>
            {group.map((stat) => (
              <div key={stat.label}>
                <dt><Link to={stat.to}>{stat.label}</Link></dt>
                <dd className={stat.label === 'Inbox 처리 실패' && (stat.value ?? 0) > 0 ? 'overview-danger' : undefined}>{stat.value ?? '-'}</dd>
              </div>
            ))}
          </dl>
        ))}
      </div>

      <div className="overview-grid">
      <section className="overview-section">
        <header>
          <h2>최근 실행</h2>
          <Link to="/executions">모두 보기</Link>
        </header>
        {notable?.length === 0 && <p className="note">처리하거나 실패한 실행이 없습니다.</p>}
        {notable?.map((run) => (
          <div key={run.id} className="overview-row">
            <span>
              <RunBadge status={run.status} /> 성공 {run.succeededItems} · 실패 {run.failedItems}
            </span>
            <small>{formatTime(run.startedAt)}</small>
          </div>
        ))}
      </section>
      <section className="overview-section">
        <header>
          <h2>최근 문서</h2>
          <Link to="/knowledge">모두 보기</Link>
        </header>
        {documents.data?.length === 0 && <p className="note">문서가 없습니다.</p>}
        {documents.data?.map((document) => (
          <Link key={document.id} className="overview-row" to={`/knowledge/${document.id}`}>
            <span>{document.title}</span>
            <small>{formatDate(document.updatedAt)}</small>
          </Link>
        ))}
      </section>

      </div>
    </div>
  )
}
