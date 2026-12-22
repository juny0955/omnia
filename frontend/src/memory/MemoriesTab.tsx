import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { MemoryFields, readDraft } from './MemoryFields.tsx'
import { useScopeKey } from './projects.tsx'
import { MemoryDialog } from './MemoryDialog.tsx'
import { SCOPE_LABELS, STATUS_LABELS, type Memory } from './types.ts'

const OPEN_STATUSES = ['ACTIVE', 'SUSPENDED']

export function MemoriesTab() {
  const scopeKey = useScopeKey()
  const memories = useResource<Memory[]>('/api/admin/memory')
  const [filter, setFilter] = useState('OPEN')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)
  const selected = memories.data?.find((memory) => memory.id === selectedId)
  const visible = memories.data?.filter((memory) =>
    filter === 'ALL' ? true : filter === 'OPEN' ? OPEN_STATUSES.includes(memory.status) : memory.status === filter,
  )

  return (
    <>
      <div className="inbox-toolbar filter-toolbar">
        <select className="input pill" aria-label="상태" value={filter} onChange={(event) => setFilter(event.target.value)}>
          <option value="OPEN">활성·중지</option>
          <option value="ARCHIVED">{STATUS_LABELS.ARCHIVED}</option>
          <option value="ALL">전체 상태</option>
        </select>
        <button type="button" className="button button-primary" onClick={() => setCreating(true)}>
          새 규칙
        </button>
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
      {creating && (
        <FormDialog
          title="새 규칙"
          submitLabel="만들기"
          onClose={() => setCreating(false)}
          onSubmit={async (form) => {
            await api('/api/admin/memory', {
              method: 'POST',
              body: { draft: readDraft(form), experienceIds: [], approve: form.has('approve') },
            })
            memories.reload()
          }}
        >
          <MemoryFields />
          <label className="check">
            <input type="checkbox" name="approve" defaultChecked />
            즉시 승인 (끄면 제안 탭에서 검토)
          </label>
        </FormDialog>
      )}
      {selected && <MemoryDialog memory={selected} onChanged={memories.reload} onClose={() => setSelectedId(null)} />}
    </>
  )
}
