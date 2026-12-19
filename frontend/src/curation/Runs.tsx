import { RefreshCw } from 'lucide-react'
import { useEffect, useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Pager } from '../components/Pager.tsx'
import { formatTime, STATUS_LABELS } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Run, Detail } from './types.ts'
import { RunDetail } from './RunDetail.tsx'

const SIZE = 50

export function Runs() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<string | null>(null)
  const [started, setStarted] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const query = new URLSearchParams({ limit: String(SIZE), offset: String(page * SIZE) })
  if (status) query.set('status', status)
  const runs = useResource<Run[]>(`/api/admin/curation/runs?${query}`)
  const reload = runs.reload
  const running = runs.data?.some((r) => r.status === 'RUNNING') ?? false
  useEffect(() => {
    if (!started && !running) return
    let active = true
    const timer = window.setInterval(async () => {
      reload()
      if (started) {
        try {
          const detail = await api<Detail>(`/api/admin/curation/runs/${started}`)
          if (active && detail.run.status !== 'RUNNING') {
            setStarted(null)
            reload()
          }
        } catch {
          /* 다음 갱신에서 다시 확인한다. */
        }
      }
    }, 3000)
    return () => {
      active = false
      clearInterval(timer)
    }
  }, [started, running, reload])
  async function runNow() {
    setPending(true)
    setError('')
    try {
      const result = await api<{ id: string }>('/api/admin/curation/runs', { method: 'POST' })
      setStarted(result.id)
      setStatus('')
      setPage(0)
      reload()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }
  return (
    <>
      <div className="actions curation-runs-toolbar">
        <select
          className="input"
          aria-label="상태"
          value={status}
          onChange={(e) => {
            setStatus(e.target.value)
            setPage(0)
          }}
        >
          <option value="">모든 상태</option>
          {Object.entries(STATUS_LABELS).map(([key, label]) => (
            <option key={key} value={key}>
              {label}
            </option>
          ))}
        </select>
        <button className="button button-secondary" onClick={runs.reload}>
          <RefreshCw size={14} aria-hidden />
          새로고침
        </button>
        <button className="button button-primary" disabled={pending} onClick={runNow}>
          지금 실행
        </button>
      </div>
      {(error || runs.error) && (
        <p className="error" role="alert">
          {error || runs.error}
        </p>
      )}
      {runs.loading && <p className="note">불러오는 중…</p>}
      {runs.data?.length === 0 && <p className="note">실행 이력이 없습니다.</p>}
      {!!runs.data?.length && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>시작</th>
                <th>상태</th>
                <th>트리거</th>
                <th>성공 / 실패</th>
                <th>경험 분석</th>
                <th>토큰 (입력 / 출력)</th>
                <th>사유</th>
              </tr>
            </thead>
            <tbody>
              {runs.data.map((run) => (
                <tr className="clickable" key={run.id} onClick={() => setSelected(run.id)}>
                  <td>
                    <button className="link-button">{formatTime(run.startedAt)}</button>
                  </td>
                  <td>
                    <RunBadge status={run.status} />
                  </td>
                  <td>{run.triggerType === 'SCHEDULE' ? '스케줄' : '수동'}</td>
                  <td>
                    {run.succeededItems} / {run.failedItems}
                  </td>
                  <td>{run.learning ? `${run.learning.examined}건 · 후보 ${run.learning.proposed}` : '-'}</td>
                  <td>
                    {run.inputTokens.toLocaleString()} / {run.outputTokens.toLocaleString()}
                  </td>
                  <td>
                    <span className="curation-run-reason">{run.errorMessage || '-'}</span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {runs.data && <Pager page={page} hasNext={runs.data.length === SIZE} onChange={setPage} />}
      {selected && <RunDetail id={selected} onClose={() => setSelected(null)} />}
    </>
  )
}
