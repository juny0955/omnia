import { useEffect } from 'react'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { formatTime } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Detail } from './types.ts'

export function RunDetail({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useResource<Detail>(`/api/admin/curation/runs/${id}`)
  useEffect(() => {
    if (detail.data?.run.status !== 'RUNNING') return
    const timer = setInterval(detail.reload, 3000)
    return () => clearInterval(timer)
  }, [detail.data?.run.status, detail.reload])
  const run = detail.data?.run
  return (
    <Dialog title="실행 상세" wide onClose={onClose}>
      {detail.loading && <p>불러오는 중…</p>}
      {detail.error && (
        <p className="error" role="alert">
          {detail.error}
        </p>
      )}
      {run && (
        <>
          <p>
            <RunBadge status={run.status} /> {formatTime(run.startedAt)} {run.model && `· ${run.model}`}
          </p>
          <p>
            토큰 {run.inputTokens.toLocaleString()} / {run.outputTokens.toLocaleString()}
          </p>
          {run.learning && (
            <p>경험 분석 {run.learning.examined}건 · 후보 {run.learning.proposed} · 중복 {run.learning.duplicates} · 기존 후보에 추가 {run.learning.attached} · 검토 신호 {run.learning.findings} · 억제 {run.learning.suppressed} · 보류 {run.learning.deferred}</p>
          )}
          {run.errorMessage && (
            <p className={run.status === 'FAILED' || run.status === 'ABORTED' ? 'error break' : 'note break curation-run-notice'}>
              {run.errorMessage}
            </p>
          )}
          <p>
            지침:{' '}
            {detail.data?.instructions
              .map((i) => `${i.domain} ${i.version === null ? '기본값' : `v${i.version}`}`)
              .join(' · ') || '-'}
          </p>
          {detail.data?.items.length === 0 && <p>처리한 항목이 없습니다.</p>}
          {detail.data?.items.map((item) => (
            <div className="run-item" key={item.id}>
              <p>
                <RunBadge status={item.outcome} /> <span className="mono">Inbox {item.inboxId}</span>
              </p>
              {item.result && <p className="break">{item.result}</p>}
              {item.errorMessage && <p className="error break">{item.errorMessage}</p>}
              <small>
                토큰 {item.inputTokens ?? 0} / {item.outputTokens ?? 0}
              </small>
            </div>
          ))}
        </>
      )}
      <div className="actions">
        <button className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
