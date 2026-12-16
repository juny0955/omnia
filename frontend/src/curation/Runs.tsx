import { useEffect, useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { Pager } from '../components/Pager.tsx'
import { formatTime, STATUS_LABELS } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Run as RuntimeRun } from '../executions/types.ts'
import './curation.css'

type Run = Pick<RuntimeRun, 'id' | 'status' | 'startedAt' | 'finishedAt' | 'triggerType' | 'succeededItems' | 'failedItems' | 'inputTokens' | 'outputTokens' | 'errorMessage' | 'model'>
type Detail = { run: Run; instructions: { domain: string; version: number | null }[]; items: { id: string; inboxId: string; outcome: 'SUCCEEDED' | 'FAILED'; result: string | null; errorMessage: string | null; inputTokens: number | null; outputTokens: number | null }[] }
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
        try { const detail = await api<Detail>(`/api/admin/curation/runs/${started}`); if (active && detail.run.status !== 'RUNNING') { setStarted(null); reload() } } catch { /* 다음 갱신에서 다시 확인한다. */ }
      }
    }, 3000)
    return () => { active = false; clearInterval(timer) }
  }, [started, running, reload])
  async function runNow() {
    setPending(true); setError('')
    try { const result = await api<{ id: string }>('/api/admin/curation/runs', { method: 'POST' }); setStarted(result.id); setStatus(''); setPage(0); reload() } catch (e) { setError((e as Error).message) } finally { setPending(false) }
  }
  return <>
    <div className="actions"><select className="input" aria-label="상태" value={status} onChange={(e) => { setStatus(e.target.value); setPage(0) }}><option value="">모든 상태</option>{Object.entries(STATUS_LABELS).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select><button className="button button-secondary" onClick={runs.reload}>새로고침</button><button className="button button-primary" disabled={pending} onClick={runNow}>지금 실행</button></div>
    {(error || runs.error) && <p className="error" role="alert">{error || runs.error}</p>}
    {runs.loading && <p className="note">불러오는 중…</p>}
    {runs.data?.length === 0 && <p className="note">실행 이력이 없습니다.</p>}
    {!!runs.data?.length && <div className="table-wrap"><table><thead><tr><th>시작</th><th>상태</th><th>트리거</th><th>성공 / 실패</th><th>토큰 (입력 / 출력)</th><th>사유</th></tr></thead><tbody>{runs.data.map((run) => <tr className="clickable" key={run.id} onClick={() => setSelected(run.id)}><td><button className="link-button">{formatTime(run.startedAt)}</button></td><td><RunBadge status={run.status} /></td><td>{run.triggerType === 'SCHEDULE' ? '스케줄' : '수동'}</td><td>{run.succeededItems} / {run.failedItems}</td><td>{run.inputTokens.toLocaleString()} / {run.outputTokens.toLocaleString()}</td><td><span className="curation-run-reason">{run.errorMessage || '-'}</span></td></tr>)}</tbody></table></div>}
    {runs.data && <Pager page={page} hasNext={runs.data.length === SIZE} onChange={setPage} />}
    {selected && <RunDetail id={selected} onClose={() => setSelected(null)} />}
  </>
}

function RunDetail({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useResource<Detail>(`/api/admin/curation/runs/${id}`)
  useEffect(() => { if (detail.data?.run.status !== 'RUNNING') return; const timer = setInterval(detail.reload, 3000); return () => clearInterval(timer) }, [detail.data?.run.status, detail.reload])
  const run = detail.data?.run
  return <Dialog title="실행 상세" wide onClose={onClose}>
    {detail.loading && <p>불러오는 중…</p>}{detail.error && <p className="error" role="alert">{detail.error}</p>}
    {run && <><p><RunBadge status={run.status} /> {formatTime(run.startedAt)} {run.model && `· ${run.model}`}</p><p>토큰 {run.inputTokens.toLocaleString()} / {run.outputTokens.toLocaleString()}</p>{run.errorMessage && <p className="error break">{run.errorMessage}</p>}
      <p>지침: {detail.data?.instructions.map((i) => `${i.domain} ${i.version === null ? '기본값' : `v${i.version}`}`).join(' · ') || '-'}</p>
      {detail.data?.items.length === 0 && <p>처리한 항목이 없습니다.</p>}{detail.data?.items.map((item) => <div className="run-item" key={item.id}><p><RunBadge status={item.outcome} /> <span className="mono">Inbox {item.inboxId}</span></p>{item.result && <p className="break">{item.result}</p>}{item.errorMessage && <p className="error break">{item.errorMessage}</p>}<small>토큰 {item.inputTokens ?? 0} / {item.outputTokens ?? 0}</small></div>)}
    </>}
    <div className="actions"><button className="button button-secondary" onClick={onClose}>닫기</button></div>
  </Dialog>
}
