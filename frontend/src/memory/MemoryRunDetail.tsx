import { useEffect } from 'react'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { formatTime } from '../runs/format.ts'
import { RunBadge } from '../runs/RunBadge.tsx'
import type { MemoryCurationRun } from './types.ts'

const LEARNING_LABELS: Record<string, string> = {
  examined: '분석',
  duplicates: '중복',
  proposed: '제안',
  attached: '기존 제안에 추가',
  findings: '검토 신호',
  suppressed: '억제',
  deferred: '보류',
  failed: '실패',
}
const MAINTENANCE_LABELS: Record<string, string> = { analyzed: '분석', proposed: '제안' }

function Step({
  title,
  status,
  result,
  error,
  labels,
}: {
  title: string
  status: MemoryCurationRun['learningStatus']
  result: Record<string, number> | null
  error: string | null
  labels: Record<string, string>
}) {
  return (
    <div className="run-item">
      <p>
        {title} {status ? <RunBadge status={status} /> : <span className="note">실행 안 함</span>}
      </p>
      {result && (
        <p>
          {Object.entries(result)
            .filter(([key]) => labels[key])
            .map(([key, value]) => `${labels[key]} ${value}`)
            .join(' · ')}
        </p>
      )}
      {error && <p className="error break">{error}</p>}
    </div>
  )
}

export function MemoryRunDetail({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useResource<MemoryCurationRun>(`/api/admin/curation/memory/runs/${id}`)
  const run = detail.data
  useEffect(() => {
    if (run?.status !== 'RUNNING') return
    const timer = setInterval(detail.reload, 3000)
    return () => clearInterval(timer)
  }, [run?.status, detail.reload])
  return (
    <Dialog title="Memory 큐레이션 실행 상세" wide onClose={onClose}>
      {detail.loading && <p>불러오는 중…</p>}
      {detail.error && (
        <p className="error" role="alert">
          {detail.error}
        </p>
      )}
      {run && (
        <>
          <p>
            <RunBadge status={run.status} /> {formatTime(run.startedAt)} · {run.triggerType === 'SCHEDULE' ? '스케줄' : '수동'}
            {run.finishedAt && ` · 종료 ${formatTime(run.finishedAt)}`}
          </p>
          <p>제한 시간 {run.timeoutSeconds}초</p>
          {run.errorMessage && <p className="error break">{run.errorMessage}</p>}
          <Step title="학습" status={run.learningStatus} result={run.learningResult} error={run.learningError} labels={LEARNING_LABELS} />
          <Step title="유지보수" status={run.maintenanceStatus} result={run.maintenanceResult} error={run.maintenanceError} labels={MAINTENANCE_LABELS} />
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
