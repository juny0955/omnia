import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { useScopeKey } from './projects.tsx'
import { MemoryDialog } from './MemoryDialog.tsx'
import { SCOPE_LABELS, STATUS_LABELS, type Memory } from './types.ts'

export function MemoriesTab() {
  const scopeKey = useScopeKey()
  const memories = useResource<Memory[]>('/api/admin/memory')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const selected = memories.data?.find((memory) => memory.id === selectedId)

  return (
    <>
      <ListStatus
        loading={memories.loading}
        error={memories.error}
        empty={memories.data?.length === 0}
        emptyText="메모리가 없습니다."
      />
      <ul className="card-list">
        {memories.data?.map((memory) => (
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
