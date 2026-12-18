import { useState, type FormEvent } from 'react'
import type { Agent } from '../agents/types.ts'
import { api } from '../api/client.ts'
import '../components/override-field.css'
import type { Setting, Option } from './types.ts'

export function SettingsForm({
  setting,
  options,
  onSaved,
  onSubmitting,
}: {
  setting: Setting
  options: { agents: Agent[]; models: Option[] }
  onSaved: () => void
  onSubmitting: () => void
}) {
  const [agentId, setAgentId] = useState(setting.agentId ?? '')
  const [cron, setCron] = useState(setting.cron ?? '')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setPending(true)
    setError('')
    onSubmitting()
    try {
      const { updatedAt: _updatedAt, ...original } = setting
      await api('/api/admin/curation/settings', {
        method: 'PUT',
        body: {
          ...original,
          enabled: form.has('enabled'),
          agentId: agentId || null,
          llmModelId: form.get('llmModelId') || null,
          cron: String(form.get('cron')).trim() || null,
          zone: form.get('zone'),
          maxItemsPerRun: Number(form.get('maxItemsPerRun')),
          itemTimeoutSeconds: Number(form.get('itemTimeoutSeconds')),
        },
      })
      onSaved()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }
  return (
    <form onSubmit={submit} className="curation-settings">
      <div className="ov-row">
        <span className="ov-label">사용</span>
        <label className="check ov-control">
          <input type="checkbox" name="enabled" defaultChecked={setting.enabled} /> 사용
        </label>
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-agent">실행 주체</label>
        <select className="input ov-control ov-medium" id="curation-agent" name="agentId" value={agentId} onChange={(e) => setAgentId(e.target.value)}>
          <option value="">내장(LLM API 호출)</option>
          {setting.agentId && !options.agents.some((a) => a.id === setting.agentId) && (
            <option value={setting.agentId} disabled>
              선택할 수 없는 에이전트 ({setting.agentId})
            </option>
          )}
          {options.agents.map((a) => (
            <option key={a.id} value={a.id}>
              {a.name}
            </option>
          ))}
        </select>
        {agentId && <p className="note ov-note ov-wide">외부 에이전트 설정은 저장되지만 실행은 아직 지원하지 않아 건너뜁니다.</p>}
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-model">모델</label>
        <select className="input ov-control ov-medium" id="curation-model" name="llmModelId" defaultValue={setting.llmModelId ?? ''}>
          <option value="">선택 안 함</option>
          {setting.llmModelId && !options.models.some((m) => m.id === setting.llmModelId) && (
            <option value={setting.llmModelId}>삭제된 모델 ({setting.llmModelId})</option>
          )}
          {options.models.map((m) => (
            <option key={m.id} value={m.id}>
              {m.label}
            </option>
          ))}
        </select>
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-cron">크론</label>
        <input className="input ov-control ov-medium" id="curation-cron" name="cron" autoComplete="off" value={cron} onChange={(e) => setCron(e.target.value)} placeholder="초 분 시 일 월 요일" />
        <p className="note ov-note ov-wide">Spring 6필드 형식입니다. 비우면 수동으로만 실행합니다.</p>
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-zone">시간대</label>
        <input className="input ov-control ov-medium" id="curation-zone" name="zone" autoComplete="off" defaultValue={setting.zone} required />
        {!setting.cron && cron.trim() && (
          <label className="check ov-control">
            <input type="checkbox" required /> 이 시간대로 스케줄을 실행합니다
          </label>
        )}
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-max">실행당 최대 항목 수</label>
        <input className="input ov-control ov-short" id="curation-max" name="maxItemsPerRun" type="number" min={1} defaultValue={setting.maxItemsPerRun} required />
      </div>
      <div className="ov-row">
        <label className="ov-label" htmlFor="curation-timeout">항목 제한 시간(초)</label>
        <input className="input ov-control ov-short" id="curation-timeout" name="itemTimeoutSeconds" type="number" min={1} defaultValue={setting.itemTimeoutSeconds} required />
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <button className="button button-primary" disabled={pending}>
          저장
        </button>
      </div>
    </form>
  )
}
