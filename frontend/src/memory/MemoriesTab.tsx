import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { useScopeKey } from './projects.tsx'
import { MemoryDialog } from './MemoryDialog.tsx'
import { SCOPE_LABELS, STATUS_LABELS, type Memory } from './types.ts'

const OPEN_STATUSES = ['CANDIDATE', 'ACTIVE', 'SUSPENDED']

export function MemoriesTab() {
  const scopeKey = useScopeKey()
  const memories = useResource<Memory[]>('/api/admin/memory')
  const [filter, setFilter] = useState('OPEN')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const selected = memories.data?.find((memory) => memory.id === selectedId)
  const visible = memories.data?.filter((memory) =>
    filter === 'ALL' ? true : filter === 'OPEN' ? OPEN_STATUSES.includes(memory.status) : memory.status === filter,
  )

  return (
    <>
      <div className="inbox-toolbar filter-toolbar">
        <select className="input pill" aria-label="상태" value={filter} onChange={(event) => setFilter(event.target.value)}>
          <option value="OPEN">후보·활성·중지</option>
          <option value="REJECTED">{STATUS_LABELS.REJECTED}</option>
          <option value="ARCHIVED">{STATUS_LABELS.ARCHIVED}</option>
          <option value="ALL">전체 상태</option>
        </select>
      </div>
      <ListStatus
        loading={memories.loading}
        error={memories.error}
        empty={visible?.length === 0}
        emptyText="메모리가 없습니다."
      />
      <ul className="card-list">
        {visible?.map((memory) => (
          <li key={memory.id} className="inbox-item dense-row">
            <div className="inbox-row">
              <h3>{memory.title}</h3>
              <span className="badge">{STATUS_LABELS[memory.status] ?? memory.status}</span>
            </div>
            <p className="preview">{memory.content}</p>
            <div className="inbox-row">
              <p>
                {SCOPE_LABELS[memory.scope] ?? memory.scope}
                {memory.scopeKey && ` · ${scopeKey(memory.scope, memory.scopeKey)}`}
              </p>
              <button type="button" className="button button-secondary pill" onClick={() => setSelectedId(memory.id)}>
                상세 보기
              </button>
            </div>
          </li>
        ))}
      </ul>
      {selected && <MemoryDialog memory={selected} onChanged={memories.reload} onClose={() => setSelectedId(null)} />}
    </>
  )
}
