import { useState } from 'react'
import { Link } from 'react-router'
import { PageHeader } from '../components/PageHeader.tsx'
import './overview.css'
import { useResource } from '../api/useResource.ts'
import { formatTime } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Run } from '../executions/types.ts'
import type { InboxStats } from '../inbox/types.ts'
import type { Telemetry } from '../monitoring/types.ts'
import type { Project } from '../project/types.ts'
import { PROPOSAL_ACTION_LABELS, SCOPE_LABELS, type Memory, type Proposal } from '../memory/types.ts'
import { formatDate, type DocumentSummary, type KnowledgeStats } from '../knowledge/types.ts'

const rate = (part: number, total: number) => total ? `${(part / total * 100).toFixed(1)}%` : '—'

function weekQuery() {
  const to = new Date()
  const from = new Date(to.getTime() - 7 * 24 * 60 * 60 * 1000)
  const params = new URLSearchParams({ from: from.toISOString(), to: to.toISOString(), zone: Intl.DateTimeFormat().resolvedOptions().timeZone })
  return `/api/admin/telemetry/mcp?${params}`
}

export function OverviewPage() {
  const [telemetryPath] = useState(weekQuery)
  const telemetry = useResource<Telemetry>(telemetryPath)
  const inbox = useResource<InboxStats>('/api/admin/inbox/stats')
  const knowledge = useResource<KnowledgeStats>('/api/admin/knowledge/stats')
  const documents = useResource<DocumentSummary[]>('/api/admin/knowledge/documents?limit=5')
  const runs = useResource<Run[]>('/api/admin/runtime/runs?limit=200')
  // 스케줄이 잦으면 빈 실행이 대부분이라, 무언가 처리했거나 문제가 난 실행만 고른다.
  const notable = runs.data
    ?.filter((run) => run.succeededItems + run.failedItems > 0 || run.status === 'FAILED' || run.status === 'ABORTED')
    .slice(0, 5)
  const projects = useResource<Project[]>('/api/admin/projects')
  const busy = projects.data?.filter((project) => project.status === 'ACTIVE' && project.taskCounts.inProgress + project.taskCounts.blocked > 0)
  const proposals = useResource<Proposal[]>('/api/admin/memory/proposals')
  const memories = useResource<Memory[]>('/api/admin/memory')
  const projectName = (id: string) => projects.data?.find((project) => project.id === id)?.name ?? id
  const t = telemetry.data
  const topTools = t ? [...t.tools].sort((a, b) => b.calls - a.calls).slice(0, 3) : []
  const error = inbox.error || knowledge.error || documents.error || runs.error || telemetry.error || projects.error || proposals.error || memories.error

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

      <section className="overview-section">
        <header>
          <h2>메모리</h2>
          <Link to="/memory">모두 보기</Link>
        </header>
        <dl className="stats stat-cards overview-stats">
          <div>
            <dt>검토 대기</dt>
            <dd>{proposals.data?.length ?? '-'}</dd>
          </div>
          <div>
            <dt>활성 규칙</dt>
            <dd>{memories.data ? memories.data.filter((memory) => memory.status === 'ACTIVE').length : '-'}</dd>
          </div>
        </dl>
        {proposals.data?.length === 0 && <p className="note">검토할 제안이 없습니다.</p>}
        {proposals.data?.slice(0, 5).map((proposal) => (
          <Link key={proposal.id} className="overview-row" to={`/memory?proposal=${proposal.id}`}>
            <span>{proposal.title}</span>
            <small>
              {PROPOSAL_ACTION_LABELS[proposal.action] ?? proposal.action} ·{' '}
              {proposal.scope === 'PROJECT' && proposal.scopeKey
                ? projectName(proposal.scopeKey)
                : (SCOPE_LABELS[proposal.scope] ?? proposal.scope)}
            </small>
          </Link>
        ))}
      </section>

      <section className="overview-section">
        <header>
          <h2>MCP 모니터링 · 최근 7일</h2>
          <Link to="/monitoring">모두 보기</Link>
        </header>
        {t && (
          <>
            <dl className="stats stat-cards overview-monitoring">
              {[
                ['전체 호출', t.total.toLocaleString('ko-KR')],
                ['실패율', rate(t.failed, t.total)],
                ['거부', t.denied.toLocaleString('ko-KR')],
                ['검색 무결과율', rate(t.search.empty, t.search.calls)],
              ].map(([label, value]) => (
                <div key={label}><dt>{label}</dt><dd>{value}</dd></div>
              ))}
            </dl>
            {topTools.length === 0 && <p className="note">호출 기록이 없습니다.</p>}
            {topTools.map((tool) => (
              <div key={tool.tool} className="overview-row">
                <span>{tool.tool}</span>
                <small>{tool.calls.toLocaleString('ko-KR')}회</small>
              </div>
            ))}
          </>
        )}
      </section>

      <section className="overview-section">
        <header>
          <h2>활성 프로젝트</h2>
          <Link to="/projects">모두 보기</Link>
        </header>
        {busy?.length === 0 && <p className="note">진행 중이거나 막힌 작업이 있는 프로젝트가 없습니다.</p>}
        {busy?.map(({ id, name, taskCounts: c }) => {
          const counted = c.todo + c.inProgress + c.blocked + c.done
          return (
            <Link key={id} className="overview-row" to={`/projects/${id}`}>
              <span>{name}</span>
              <small>진행 중 {c.inProgress} · 막힘 {c.blocked} · 진행률 {counted === 0 ? 0 : Math.round((c.done / counted) * 100)}%</small>
            </Link>
          )
        })}
      </section>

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
