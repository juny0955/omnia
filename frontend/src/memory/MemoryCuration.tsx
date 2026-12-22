import { RefreshCw } from 'lucide-react'
import { useEffect, useState, type SubmitEvent } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import '../components/override-field.css'
import { Pager } from '../components/Pager.tsx'
import '../curation/curation.css'
import type { Option } from '../curation/types.ts'
import { formatTime, STATUS_LABELS } from '../executions/format.ts'
import { RunBadge } from '../executions/RunBadge.tsx'
import type { Model, Provider } from '../models/types.ts'
import { MemoryRunDetail } from './MemoryRunDetail.tsx'
import type { MemoryCurationRun, MemoryCurationSetting } from './types.ts'

const SIZE = 50
const BASE = '/api/admin/curation/memory'
const STATUSES = ['RUNNING', 'SUCCEEDED', 'FAILED'] as const

export function MemoryCuration() {
  return (
    <div className="ops-curation">
      <SettingsSection />
      <RunsSection />
    </div>
  )
}

function SettingsSection() {
  const setting = useResource<MemoryCurationSetting>(`${BASE}/settings`)
  const [models, setModels] = useState<Option[]>()
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  const [pending, setPending] = useState(false)
  useEffect(() => {
    api<Provider[]>('/api/admin/llm/providers')
      .then(async (providers) => {
        const lists = await Promise.all(
          providers.map(async (p) =>
            (await api<Model[]>(`/api/admin/llm/providers/${p.id}/models`)).map((m) => ({
              id: m.id,
              label: `${p.name} / ${m.modelIdentifier}${p.enabled && m.enabled ? '' : ' (중지)'}`,
            })),
          ),
        )
        setModels(lists.flat())
      })
      .catch((e: Error) => setError(e.message))
  }, [])

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setPending(true)
    setError('')
    setSaved(false)
    try {
      await api(`${BASE}/settings`, {
        method: 'PUT',
        body: {
          enabled: form.has('enabled'),
          llmModelId: form.get('llmModelId') || null,
          cron: String(form.get('cron')).trim() || null,
          zone: String(form.get('zone')).trim(),
          timeoutSeconds: Number(form.get('timeoutSeconds')),
        },
      })
      setSaved(true)
      setting.reload()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }

  const s = setting.data
  return (
    <>
      {(error || setting.error) && (
        <p className="error" role="alert">
          {error || setting.error}
        </p>
      )}
      {!error && !setting.error && (!s || !models) && <p className="note">불러오는 중…</p>}
      {saved && (
        <p className="note" role="status">
          저장했습니다.
        </p>
      )}
      {s && models && (
        <form key={s.updatedAt} onSubmit={submit} className="curation-settings">
          <div className="ov-row">
            <span className="ov-label">사용</span>
            <label className="check ov-control">
              <input type="checkbox" name="enabled" defaultChecked={s.enabled} /> 사용
            </label>
          </div>
          <div className="ov-row">
            <label className="ov-label" htmlFor="mc-model">모델</label>
            <select className="input ov-control ov-medium" id="mc-model" name="llmModelId" defaultValue={s.llmModelId ?? ''}>
              <option value="">선택 안 함</option>
              {s.llmModelId && !models.some((m) => m.id === s.llmModelId) && (
                <option value={s.llmModelId}>삭제된 모델 ({s.llmModelId})</option>
              )}
              {models.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.label}
                </option>
              ))}
            </select>
            <p className="note ov-note ov-wide">사용하려면 모델을 선택해야 합니다.</p>
          </div>
          <div className="ov-row">
            <label className="ov-label" htmlFor="mc-cron">크론</label>
            <input className="input ov-control ov-medium" id="mc-cron" name="cron" autoComplete="off" defaultValue={s.cron ?? ''} placeholder="초 분 시 일 월 요일" />
            <p className="note ov-note ov-wide">Spring 6필드 형식입니다. 비우면 수동으로만 실행합니다.</p>
          </div>
          <div className="ov-row">
            <label className="ov-label" htmlFor="mc-zone">시간대</label>
            <input className="input ov-control ov-medium" id="mc-zone" name="zone" autoComplete="off" defaultValue={s.zone} required />
          </div>
          <div className="ov-row">
            <label className="ov-label" htmlFor="mc-timeout">실행 제한 시간(초)</label>
            <input className="input ov-control ov-short" id="mc-timeout" name="timeoutSeconds" type="number" min={1} defaultValue={s.timeoutSeconds} required />
          </div>
          <div className="actions">
            <button className="button button-primary" disabled={pending}>
              저장
            </button>
          </div>
        </form>
      )}
    </>
  )
}

function RunsSection() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')
  const query = new URLSearchParams({ limit: String(SIZE), offset: String(page * SIZE) })
  if (status) query.set('status', status)
  const runs = useResource<MemoryCurationRun[]>(`${BASE}/runs?${query}`)
  const reload = runs.reload
  const running = runs.data?.some((r) => r.status === 'RUNNING') ?? false
  useEffect(() => {
    if (!running) return
    const timer = window.setInterval(reload, 3000)
    return () => clearInterval(timer)
  }, [running, reload])

  async function runNow() {
    setPending(true)
    setError('')
    try {
      await api(`${BASE}/runs`, { method: 'POST' })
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
      <h2>실행 이력</h2>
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
          {STATUSES.map((key) => (
            <option key={key} value={key}>
              {STATUS_LABELS[key]}
            </option>
          ))}
        </select>
        <button className="button button-secondary" onClick={reload}>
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
                <th>학습</th>
                <th>유지보수</th>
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
                  <td>{run.learningStatus ? STATUS_LABELS[run.learningStatus] : '-'}</td>
                  <td>{run.maintenanceStatus ? STATUS_LABELS[run.maintenanceStatus] : '-'}</td>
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
      {selected && <MemoryRunDetail id={selected} onClose={() => setSelected(null)} />}
    </>
  )
}
