import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { formatDuration, formatTime } from '../runs/format.ts'
import { RunBadge } from '../runs/RunBadge.tsx'
import type { Run, RunItem } from '../runs/types.ts'

export function RunDialog({ runId, onClose }: { runId: string; onClose: () => void }) {
  const detail = useResource<{ run: Run; items: RunItem[] }>(`/api/admin/runtime/runs/${runId}`)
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
            <RunBadge status={run.status} /> {formatTime(run.startedAt)} · {formatDuration(run)}
            {run.model && ` · ${run.model}`}
            {run.promptVersion && ` · 프롬프트 v${run.promptVersion}`}
          </p>
          {run.errorMessage && <p className="error break">{run.errorMessage}</p>}
          {detail.data?.items.length === 0 && <p>처리한 항목이 없습니다.</p>}
          {detail.data?.items.map((item) => (
            <div key={item.id} className="run-item">
              <p>
                <RunBadge status={item.outcome} />{' '}
                <span className="mono">
                  {item.subjectType} {item.subjectId}
                </span>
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
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
