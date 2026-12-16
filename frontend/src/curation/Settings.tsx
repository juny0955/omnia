import { useEffect, useState, type FormEvent } from 'react'
import type { Agent } from '../agents/types.ts'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { EnabledField, SelectField, TextField } from '../components/fields.tsx'
import type { Model, Provider } from '../models/types.ts'

type Setting = { enabled: boolean; llmModelId: string | null; agentId: string | null; cron: string | null; zone: string; maxItemsPerRun: number; itemTimeoutSeconds: number; updatedAt: string }
type Option = { id: string; label: string }

export function Settings() {
  const setting = useResource<Setting>('/api/admin/curation/settings')
  const [options, setOptions] = useState<{ agents: Agent[]; models: Option[] }>()
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  useEffect(() => {
    Promise.all([api<Agent[]>('/api/admin/agents'), api<Provider[]>('/api/admin/llm/providers')]).then(async ([agents, providers]) => {
      const models = await Promise.all(providers.map(async (p) => (await api<Model[]>(`/api/admin/llm/providers/${p.id}/models`)).map((m) => ({ id: m.id, label: `${p.name} / ${m.modelIdentifier}${p.enabled && m.enabled ? '' : ' (중지)'}` }))))
      setOptions({ agents: agents.filter((a) => a.type === 'EXTERNAL' && a.status === 'ACTIVE' && a.permissions.includes('curation:process')), models: models.flat() })
    }).catch((e: Error) => setError(e.message))
  }, [])
  return <>
    {(error || setting.error) && <p className="error" role="alert">{error || setting.error}</p>}
    {!error && !setting.error && (!setting.data || !options) && <p className="note">불러오는 중…</p>}
    {saved && <p className="note" role="status">저장했습니다.</p>}
    {setting.data && options && <SettingsForm key={setting.data.updatedAt} setting={setting.data} options={options} onSaved={() => { setSaved(true); setting.reload() }} onSubmitting={() => setSaved(false)} />}
  </>
}

function SettingsForm({ setting, options, onSaved, onSubmitting }: { setting: Setting; options: { agents: Agent[]; models: Option[] }; onSaved: () => void; onSubmitting: () => void }) {
  const [agentId, setAgentId] = useState(setting.agentId ?? '')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setPending(true); setError(''); onSubmitting()
    try {
      const { updatedAt: _updatedAt, ...original } = setting
      await api('/api/admin/curation/settings', { method: 'PUT', body: { ...original, enabled: form.has('enabled'), agentId: agentId || null, llmModelId: form.get('llmModelId') || null, cron: String(form.get('cron')).trim() || null, zone: form.get('zone'), maxItemsPerRun: Number(form.get('maxItemsPerRun')), itemTimeoutSeconds: Number(form.get('itemTimeoutSeconds')) } })
      onSaved()
    } catch (e) { setError((e as Error).message) } finally { setPending(false) }
  }
  return <form onSubmit={submit} className="form">
    <EnabledField defaultChecked={setting.enabled} />
    <SelectField label="실행 주체" name="agentId" value={agentId} onChange={(e) => setAgentId(e.target.value)}>
      <option value="">내장(LLM API 호출)</option>
      {setting.agentId && !options.agents.some((a) => a.id === setting.agentId) && <option value={setting.agentId} disabled>선택할 수 없는 에이전트 ({setting.agentId})</option>}
      {options.agents.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}
    </SelectField>
    {agentId && <p className="note">외부 에이전트 설정은 저장되지만 실행은 아직 지원하지 않아 건너뜁니다.</p>}
    <SelectField label="모델" name="llmModelId" defaultValue={setting.llmModelId ?? ''}>
      <option value="">선택 안 함</option>
      {setting.llmModelId && !options.models.some((m) => m.id === setting.llmModelId) && <option value={setting.llmModelId}>삭제된 모델 ({setting.llmModelId})</option>}
      {options.models.map((m) => <option key={m.id} value={m.id}>{m.label}</option>)}
    </SelectField>
    <TextField label="크론" name="cron" defaultValue={setting.cron ?? ''} placeholder="초 분 시 일 월 요일" />
    <p className="note">Spring 6필드 형식입니다. 비우면 수동으로만 실행합니다.</p>
    <TextField label="시간대" name="zone" defaultValue={setting.zone} required />
    <TextField label="실행당 최대 항목 수" name="maxItemsPerRun" type="number" min={1} defaultValue={setting.maxItemsPerRun} required />
    <TextField label="항목 제한 시간(초)" name="itemTimeoutSeconds" type="number" min={1} defaultValue={setting.itemTimeoutSeconds} required />
    {error && <p className="error" role="alert">{error}</p>}
    <div className="actions"><button className="button button-primary" disabled={pending}>저장</button></div>
  </form>
}
