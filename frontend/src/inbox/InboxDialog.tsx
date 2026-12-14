import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { InboxBadge } from './InboxBadge.tsx'
import { formatTime, type InboxDetail } from './types.ts'

export function InboxDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useResource<InboxDetail>(`/api/admin/inbox/${id}`)
  const item = detail.data

  return (
    <Dialog title={item?.title || 'Inbox 상세'} wide onClose={onClose}>
      {detail.loading && <p>불러오는 중…</p>}
      {detail.error && (
        <p className="error" role="alert">
          {detail.error}
        </p>
      )}
      {item && (
        <>
          <p>
            <InboxBadge status={item.status} /> {formatTime(item.createdAt)} · 시도 {item.attemptCount}회
          </p>
          <pre className="prompt-body mono">{item.content}</pre>
          {Object.keys(item.metadata).length > 0 && (
            <pre className="prompt-body mono">{JSON.stringify(item.metadata, null, 2)}</pre>
          )}
          {item.history.length === 0 && <p>처리 이력이 없습니다.</p>}
          {item.history.map((entry) => (
            <div key={entry.attempt} className="run-item">
              <p>
                <InboxBadge status={entry.status} /> {entry.attempt}번째 시도 · {formatTime(entry.finishedAt)}
              </p>
              {entry.reason && <p className="break">{entry.reason}</p>}
              {entry.errorMessage && <p className="error break">{entry.errorMessage}</p>}
              {entry.results.map((result) => (
                <small key={`${result.targetId}-${result.operation}`} className="mono break">
                  {result.operation} {result.targetDomain}/{result.targetType} {result.targetId}
                </small>
              ))}
            </div>
          ))}
        </>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
