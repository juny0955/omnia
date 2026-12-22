import { useState } from 'react'
import { Link } from 'react-router'
import { ApiError, api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { ExperienceItem } from './ExperienceItem.tsx'
import { useScopeKey } from './projects.tsx'
import { MemoryFields, readDraft } from './MemoryFields.tsx'
import {
  ACTION_LABELS,
  CONFIRM_ACTIONS,
  SCOPE_LABELS,
  STATUS_ACTIONS,
  STATUS_LABELS,
  type Experience,
  type Memory,
  type Proposal,
  type MemoryDraft,
} from './types.ts'

type Props = { memory: Memory; onChanged: () => void; onClose: () => void }

export function MemoryDialog({ memory, onChanged, onClose }: Props) {
  const scopeKey = useScopeKey()
  const [editing, setEditing] = useState(false)
  const [error, setError] = useState('')
  const evidence = useResource<Experience[]>(`/api/admin/memory/${memory.id}/evidence`)
  const pending = useResource<Proposal[]>('/api/admin/memory/proposals').data?.find((p) => p.memoryId === memory.id)

  function fail(e: unknown) {
    if (e instanceof ApiError && e.status === 409) {
      setError('다른 곳에서 이미 변경된 규칙입니다. 목록을 새로 불러왔으니 최신 내용을 확인한 뒤 다시 시도하세요.')
      onChanged()
    } else {
      setError((e as Error).message)
    }
  }

  async function change(action: string, draft?: MemoryDraft) {
    await api(`/api/admin/memory/${memory.id}`, { method: 'POST', body: { version: memory.version, action, draft } })
    onChanged()
  }

  async function act(action: string) {
    if (CONFIRM_ACTIONS.includes(action) && !window.confirm(`${ACTION_LABELS[action]}하시겠습니까?`)) return
    setError('')
    try {
      await change(action)
      onClose()
    } catch (e) {
      fail(e)
    }
  }

  if (editing) {
    return (
      <FormDialog
        title="메모리 수정"
        submitLabel="저장"
        onClose={() => setEditing(false)}
        onSubmit={(form) => change('EDIT', readDraft(form)).then(onClose, (e) => {
            if (e instanceof ApiError && e.status === 409) onChanged()
            throw e
          })
        }
      >
        <MemoryFields draft={memory} />
      </FormDialog>
    )
  }

  return (
    <Dialog title={memory.title} wide onClose={onClose}>
      <p>
        <span className="badge">{STATUS_LABELS[memory.status] ?? memory.status}</span>{' '}
        {SCOPE_LABELS[memory.scope] ?? memory.scope}
        {memory.scopeKey && <span className="mono"> · {scopeKey(memory.scope, memory.scopeKey)}</span>} · v{memory.version}
      </p>
      <pre className="prompt-body mono">{memory.content}</pre>
      {pending && (
        <p className="note">
          검토 중인 제안이 있어 변경할 수 없습니다. <Link to={`/memory?proposal=${pending.id}`}>제안 보기</Link>
        </p>
      )}
      <h3>근거 경험</h3>
      {evidence.loading && <p className="note">불러오는 중…</p>}
      {evidence.error && (
        <p className="error" role="alert">
          {evidence.error}
        </p>
      )}
      {evidence.data?.length === 0 && <p className="note">연결된 경험이 없습니다.</p>}
      {evidence.data?.map((experience) => <ExperienceItem key={experience.id} experience={experience} />)}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
        {memory.status !== 'ARCHIVED' && !pending && (
          <button type="button" className="button button-secondary" onClick={() => setEditing(true)}>
            수정
          </button>
        )}
        {!pending && STATUS_ACTIONS[memory.status]?.map((action) => (
          <button
            key={action}
            type="button"
            className={action === 'RESUME' ? 'button button-primary' : 'button button-secondary'}
            onClick={() => act(action)}
          >
            {ACTION_LABELS[action]}
          </button>
        ))}
      </div>
    </Dialog>
  )
}
