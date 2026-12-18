import { useState, type FormEvent } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { OverrideField, SecretOverrideField, type SecretSettingValue, type SettingValue } from '../components/OverrideField.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import './settings.css'

type Decision = {
  enabled: SettingValue<boolean>
  jevApiKey: SecretSettingValue
  jevModel: SettingValue<string>
  jevTimeoutSeconds: SettingValue<number>
  toolCallsPerMinute: SettingValue<number>
}
type Llm = { timeoutSeconds: SettingValue<number>; maxRetries: SettingValue<number> }
type System = { masterKeyConfigured: boolean }
type FieldDefinition = { name: string; label: string; hint: string; type: 'text' | 'number' }

const decisionFields: FieldDefinition[] = [
  { name: 'jevModel', label: 'Jev 모델', hint: '빈 값은 사용할 수 없으며 100자 이하로 입력합니다.', type: 'text' },
  { name: 'jevTimeoutSeconds', label: 'Jev 시간 제한(초)', hint: '1~60초', type: 'number' },
  { name: 'toolCallsPerMinute', label: '판단 도구 분당 호출 한도', hint: '1~600회', type: 'number' },
]
const llmFields: FieldDefinition[] = [
  { name: 'timeoutSeconds', label: '호출 시간 제한(초)', hint: '10~1800초', type: 'number' },
  { name: 'maxRetries', label: '재시도', hint: '0~5회', type: 'number' },
]

type Values = Record<string, SettingValue<string | number>>

function SettingsForm({ path, fields, settings, enabledSetting, secret, masterKeyConfigured, onSaved }: {
  path: string
  fields: FieldDefinition[]
  settings: Values
  enabledSetting?: SettingValue<boolean>
  secret?: SecretSettingValue
  masterKeyConfigured?: boolean
  onSaved: () => Promise<void>
}) {
  const [values, setValues] = useState(() => Object.fromEntries(fields.map(({ name }) => [name, String(settings[name].value)])))
  const [enabled, setEnabled] = useState(enabledSetting?.value ?? false)
  const [key, setKey] = useState('')
  const [clear, setClear] = useState<string[]>([])
  const [error, setError] = useState('')
  const [invalidFields, setInvalidFields] = useState<string[]>([])
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const toggleClear = (name: string, enabled: boolean) => {
    setClear((previous) => enabled ? [...previous.filter((item) => item !== name), name] : previous.filter((item) => item !== name))
    setInvalidFields((previous) => previous.filter((item) => item !== name))
    setSaved(false)
  }
  const changed = (enabledSetting && !clear.includes('enabled') && enabled !== enabledSetting.value) || fields.some(({ name }) => !clear.includes(name) && values[name] !== String(settings[name].value)) || !!key || clear.length > 0

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalid = fields.filter((field) => field.type === 'number' && !clear.includes(field.name) && (!values[field.name].trim() || !Number.isFinite(Number(values[field.name])))).map((field) => field.name)
    setInvalidFields(invalid)
    if (invalid.length) return
    const body: Record<string, unknown> = {}
    if (enabledSetting && !clear.includes('enabled') && enabled !== enabledSetting.value) body.enabled = enabled
    for (const field of fields) {
      if (!clear.includes(field.name) && values[field.name] !== String(settings[field.name].value)) {
        body[field.name] = field.type === 'number' ? Number(values[field.name]) : values[field.name]
      }
    }
    if (key && !clear.includes('jevApiKey')) body.jevApiKey = key
    if (clear.length) body.clear = clear
    if (!Object.keys(body).length) return
    setPending(true)
    setError('')
    setSaved(false)
    try {
      await api(path, { method: 'PATCH', body })
      setKey('')
      await onSaved()
      setClear([])
      setSaved(true)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }

  return (
    <form className="settings-form" onSubmit={submit} noValidate>
      {enabledSetting && <OverrideField label="판단 모델 사용" name="enabled" type="boolean" hint="끄면 MCP 판단 도구가 거부되고 큐레이션은 큐레이터 LLM이 판단합니다." setting={enabledSetting} value={enabled} onChange={(value) => { setEnabled(Boolean(value)); setSaved(false) }} clear={clear.includes('enabled')} onClearChange={(value) => toggleClear('enabled', value)} disabled={pending} />}
      {secret && <SecretOverrideField label="Jev API 키" name="jevApiKey" setting={secret} value={key} onChange={(value) => { setKey(value); setSaved(false) }} clear={clear.includes('jevApiKey')} onClearChange={(value) => { toggleClear('jevApiKey', value); if (value) setKey('') }} disabled={pending} hint={masterKeyConfigured === false ? '마스터 키가 없어 Jev 키를 저장할 수 없습니다.' : undefined} />}
      {fields.map((field) => <div key={field.name}><OverrideField {...field} setting={settings[field.name]} value={values[field.name]} onChange={(value) => { setValues((previous) => ({ ...previous, [field.name]: String(value) })); setInvalidFields((previous) => previous.filter((item) => item !== field.name)); setSaved(false) }} clear={clear.includes(field.name)} onClearChange={(value) => toggleClear(field.name, value)} disabled={pending} />{invalidFields.includes(field.name) && <p className="error" role="alert">값을 입력하거나 설정 재정의 해제를 사용하세요.</p>}</div>)}
      {error && <p className="error" role="alert">{error}</p>}
      {saved && <p className="note" role="status">저장했습니다.</p>}
      <div className="actions"><button className="button button-primary" disabled={pending || !changed}>저장</button></div>
    </form>
  )
}

function DecisionSection({ masterKeyConfigured }: { masterKeyConfigured?: boolean }) {
  const resource = useResource<Decision>('/api/admin/settings/decision')
  const [current, setCurrent] = useState<Decision>()
  const data = current ?? resource.data
  return <section className="card settings-card"><h2>판단 모델</h2>
    {resource.loading && !data && <p className="note">불러오는 중…</p>}
    {resource.error && !data && <p className="error" role="alert">{resource.error}</p>}
    {data && <SettingsForm key={JSON.stringify(data)} path="/api/admin/settings/decision" fields={decisionFields} settings={data as unknown as Values} enabledSetting={data.enabled} secret={data.jevApiKey} masterKeyConfigured={masterKeyConfigured} onSaved={async () => setCurrent(await api<Decision>('/api/admin/settings/decision'))} />}
  </section>
}

function LlmSection() {
  const resource = useResource<Llm>('/api/admin/settings/llm')
  const [current, setCurrent] = useState<Llm>()
  const data = current ?? resource.data
  return <section className="card settings-card"><h2>LLM 호출</h2>
    {resource.loading && !data && <p className="note">불러오는 중…</p>}
    {resource.error && !data && <p className="error" role="alert">{resource.error}</p>}
    {data && <SettingsForm key={JSON.stringify(data)} path="/api/admin/settings/llm" fields={llmFields} settings={data} onSaved={async () => setCurrent(await api<Llm>('/api/admin/settings/llm'))} />}
  </section>
}

export function SettingsPage() {
  const system = useResource<System>('/api/admin/settings/system')
  return <div className="ops-settings"><PageHeader title="Settings" />
    <div className="card-grid">
      <DecisionSection masterKeyConfigured={system.data?.masterKeyConfigured} />
      <LlmSection />
      <section className="card settings-card"><h2>서버 상태</h2>
        {system.loading && <p className="note">불러오는 중…</p>}
        {system.error && <p className="error" role="alert">{system.error}</p>}
        {system.data && <p className="settings-status">마스터 키: {system.data.masterKeyConfigured ? '설정됨' : '설정되지 않음'}{!system.data.masterKeyConfigured && <span className="note">Jev 키를 저장할 수 없습니다.</span>}</p>}
      </section>
    </div>
  </div>
}
