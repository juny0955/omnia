import { useState } from 'react'
import { ApiError, api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { ExperienceItem } from './ExperienceItem.tsx'
import { useScopeKey } from './projects.tsx'
import { MemoryFields, readDraft } from './MemoryFields.tsx'
import {
  ACTION_LABELS,
  HISTORY_EVENT_LABELS,
  PROPOSAL_ACTION_LABELS,
  PROPOSAL_STATUS_LABELS,
  SCOPE_LABELS,
  isUuid,
  type MemoryDraft,
  type ProposalDetail,
} from './types.ts'

type Props = { id: string; onDecided: () => void; onClose: () => void }

function Output({ draft }: { draft: MemoryDraft }) {
  const scopeKey = useScopeKey()
  return (
    <>
      <h4>
        {draft.title} <span className="badge">{SCOPE_LABELS[draft.scope] ?? draft.scope}</span>
        {draft.scopeKey && <span className="mono"> · {scopeKey(draft.scope, draft.scopeKey)}</span>}
      </h4>
      <pre className="prompt-body mono">{draft.content}</pre>
    </>
  )
}

export function ProposalDialog({ id, onDecided, onClose }: Props) {
  // 호출자가 검증했더라도 URL에 넣기 전에 한 번 더 막는다.
  if (!isUuid(id)) {
    return (
      <Dialog title="제안 검토" onClose={onClose}>
        <p className="error" role="alert">
          올바르지 않은 제안 ID입니다.
        </p>
      </Dialog>
    )
  }
  return <ProposalReview id={id} onDecided={onDecided} onClose={onClose} />
}

function ProposalReview({ id, onDecided, onClose }: Props) {
  const proposal = useResource<ProposalDetail>(`/api/admin/memory/proposals/${id}`)
  const scopeKey = useScopeKey()
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(false)
  const p = proposal.data

  function fail(e: unknown) {
    if (e instanceof ApiError && e.status === 409) {
      setError('제안이나 대상 규칙이 다른 곳에서 이미 변경되었습니다. 최신 내용을 확인한 뒤 다시 결정하세요.')
      setEditing(false)
      proposal.reload()
      onDecided()
    } else {
      setError((e as Error).message)
    }
  }

  async function decide(action: 'APPROVE' | 'REJECT') {
    if (!p) return
    const target = `${PROPOSAL_ACTION_LABELS[p.action] ?? p.action} · ${SCOPE_LABELS[p.scope] ?? p.scope} · v${p.version}`
    if (!window.confirm(`"${p.title}" (${target}) 제안을 ${ACTION_LABELS[action]}하시겠습니까?`)) return
    setError('')
    try {
      await api(`/api/admin/memory/proposals/${id}`, { method: 'POST', body: { version: p.version, action } })
      onDecided()
      onClose()
    } catch (e) {
      fail(e)
    }
  }

  async function revise(form: FormData) {
    if (!p) return
    setError('')
    try {
      await api(`/api/admin/memory/proposals/${id}/revision`, {
        method: 'POST',
        body: { version: p.version, draft: readDraft(form) },
      })
      setEditing(false)
      proposal.reload()
      onDecided()
    } catch (e) {
      fail(e)
    }
  }

  const single = p?.outputs.length === 1
  const pending = p?.status === 'PENDING'
  const was = p?.action === 'EDIT' && p.beforeScope ? { scope: p.beforeScope, scopeKey: p.beforeScopeKey } : null
  const scopeChanged = was && p && (was.scope !== p.scope || was.scopeKey !== p.scopeKey)

  return (
    <Dialog title={p?.title ?? '제안 검토'} wide onClose={onClose}>
      {proposal.loading && <p className="note">불러오는 중…</p>}
      {proposal.error && (
        <p className="error" role="alert">
          {proposal.error}
        </p>
      )}
      {p && (
        <>
          <p>
            <span className="badge">{PROPOSAL_ACTION_LABELS[p.action] ?? p.action}</span>{' '}
            <span className="badge">{PROPOSAL_STATUS_LABELS[p.status] ?? p.status}</span> v{p.version}
          </p>
          {p.memoryId && (
            <p className="break">
              대상 규칙: <span className="mono">{p.memoryId}</span>
              {p.sources[0] && ` · 기준 v${p.sources[0].version}`}
            </p>
          )}
          {scopeChanged && was && (
            <p className="break">
              범위 변경: {SCOPE_LABELS[was.scope] ?? was.scope}
              {was.scopeKey && ` · ${scopeKey(was.scope, was.scopeKey)}`} → {SCOPE_LABELS[p.scope] ?? p.scope}
              {p.scopeKey && ` · ${scopeKey(p.scope, p.scopeKey)}`}
            </p>
          )}
          {p.reason && <p className="break">사유: {p.reason}</p>}
          {p.before !== null && (
            <>
              <h3>변경 전</h3>
              <pre className="prompt-body mono">{p.before}</pre>
            </>
          )}
          <h3>{p.before === null ? '제안 내용' : '변경 후'}</h3>
          {p.outputs.length === 0 && <p className="note">내용은 바뀌지 않고 규칙 상태만 바뀝니다.</p>}
          {editing && single ? (
            <form
              onSubmit={(event) => {
                event.preventDefault()
                revise(new FormData(event.currentTarget))
              }}
            >
              <MemoryFields draft={p.outputs[0]} />
              <p className="note">저장하면 버전이 올라가 이전 검토는 무효가 됩니다. 다시 확인한 뒤 승인하세요.</p>
              <div className="actions">
                <button type="button" className="button button-secondary" onClick={() => setEditing(false)}>
                  취소
                </button>
                <button className="button button-primary">수정 저장</button>
              </div>
            </form>
          ) : (
            p.outputs.map((draft, i) => <Output key={i} draft={draft} />)
          )}
          {p.sources.length > 0 && (
            <>
              <h3>입력 메모리</h3>
              <ul>
                {p.sources.map((s) => (
                  <li key={s.memoryId} className="mono break">
                    {s.memoryId} · v{s.version}
                  </li>
                ))}
              </ul>
            </>
          )}
          <h3>근거 경험</h3>
          {p.evidence.length === 0 && <p className="note">연결된 경험이 없습니다.</p>}
          {p.evidence.map((experience) => <ExperienceItem key={experience.id} experience={experience} />)}
          <h3>이력</h3>
          {p.history.length === 0 && <p className="note">이력이 없습니다.</p>}
          <ul>
            {p.history.map((h, i) => (
              <li key={i} className="break">
                {new Date(h.createdAt).toLocaleString('ko-KR')} · v{h.version} · {HISTORY_EVENT_LABELS[h.event] ?? h.event} · {h.actor}
                {h.note && ` · ${h.event === 'APPLIED' ? (ACTION_LABELS[h.note] ?? PROPOSAL_ACTION_LABELS[h.note] ?? h.note) : h.note}`}
              </li>
            ))}
          </ul>
        </>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
        {p && pending && !editing && (
          <>
            {single && (
              <button type="button" className="button button-secondary" onClick={() => setEditing(true)}>
                수정
              </button>
            )}
            <button type="button" className="button button-secondary" onClick={() => decide('REJECT')}>
              거절
            </button>
            <button type="button" className="button button-primary" onClick={() => decide('APPROVE')}>
              승인
            </button>
          </>
        )}
      </div>
    </Dialog>
  )
}
