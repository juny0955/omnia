import './InboxPage.css'
import { useState } from 'react'
import type { Agent } from '../agents/types.ts'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { Pager } from '../components/Pager.tsx'
import { InboxBadge } from './InboxBadge.tsx'
import { InboxDialog } from './InboxDialog.tsx'
import { formatShortTime, STATUS_LABELS, type InboxStats, type InboxSummary } from './types.ts'

const PAGE_SIZE = 50

const STATS = [
  { key: 'pending', label: '처리 대기' },
  { key: 'processing', label: '처리 중' },
  { key: 'failed', label: '처리 실패' },
] as const

export function InboxPage() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<string | null>(null)
  const query = new URLSearchParams({ limit: String(PAGE_SIZE), offset: String(page * PAGE_SIZE) })
  if (status) query.set('status', status)
  const items = useResource<InboxSummary[]>(`/api/admin/inbox?${query}`)
  const stats = useResource<InboxStats>('/api/admin/inbox/stats')
  const agents = useResource<Agent[]>('/api/admin/agents')
  const agentName = (id: string) => agents.data?.find((agent) => agent.id === id)?.name ?? '-'

  return (
    <div className="panel-page inbox-page">
      <h1>Inbox</h1>

      <dl className="stats inbox-summary">
        {STATS.map((stat) => (
          <div key={stat.key}>
            <dt>{stat.label}</dt>
            <dd className="summary-number">{stats.data?.[stat.key] ?? '-'}</dd>
          </div>
        ))}
      </dl>

      <div className="inbox-toolbar filter-toolbar">
        <h2>제출 항목</h2>
        <select
          className="input pill"
          aria-label="상태"
          value={status}
          onChange={(event) => {
            setStatus(event.target.value)
            setPage(0)
          }}
        >
          <option value="">전체 상태</option>
          {Object.entries(STATUS_LABELS).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </div>

      <ListStatus loading={items.loading} error={items.error} empty={items.data?.length === 0} emptyText={'항목이 없습니다.'} />
      <ul className="card-list inbox-list">
        {items.data?.map((item) => (
          <li key={item.id} className="inbox-item dense-row">
            <div className="inbox-row">
              <h3>{item.title || '(제목 없음)'}</h3>
              <InboxBadge status={item.status} />
            </div>
            <p className="preview">{item.preview}</p>
            <div className="inbox-row">
              <p>
                {agentName(item.submittedBy)} · {formatShortTime(item.createdAt)}
              </p>
              <button type="button" className="button button-secondary pill" onClick={() => setSelected(item.id)}>
                상세 보기
              </button>
            </div>
          </li>
        ))}
      </ul>
      {items.data && <Pager page={page} hasNext={items.data.length === PAGE_SIZE} onChange={setPage} />}

      {selected && <InboxDialog id={selected} onClose={() => setSelected(null)} />}
    </div>
  )
}
