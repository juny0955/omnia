import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { OverrideField, type SettingValue } from '../components/OverrideField.tsx'

type NumberField = 'rejectBelow' | 'domainThreshold' | 'projectThreshold' | 'maxConsecutiveFailures' | 'maxChanges'
type TuningSettings = { decisionEnabled: SettingValue<boolean> } & Record<NumberField, SettingValue<number>>

const fields: { name: NumberField; label: string; hint: string; step: number | string }[] = [
  { name: 'rejectBelow', label: '반려 기준', hint: '0 이상 1 미만. 판단 모델을 쓸 때만 적용됩니다.', step: 'any' },
  { name: 'domainThreshold', label: '도메인 임계값', hint: '0~1. 판단 모델을 쓸 때만 적용됩니다.', step: 'any' },
  { name: 'projectThreshold', label: '프로젝트 임계값', hint: '0~1. 판단 모델을 쓸 때만 적용됩니다.', step: 'any' },
  { name: 'maxConsecutiveFailures', label: '연속 실패 한도', hint: '1~100회', step: 1 },
  { name: 'maxChanges', label: '항목당 변경 한도', hint: '1~100회', step: 1 },
]

function TuningForm({ settings, onSaved }: { settings: TuningSettings; onSaved: () => Promise<void> }) {
  const [enabled, setEnabled] = useState(settings.decisionEnabled.value)
  const [values, setValues] = useState(() => Object.fromEntries(fields.map(({ name }) => [name, String(settings[name].value)])) as Record<NumberField, string>)
  const [clear, setClear] = useState<string[]>([])
  const [invalid, setInvalid] = useState<string[]>([])
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)
  const changed = (!clear.includes('decisionEnabled') && enabled !== settings.decisionEnabled.value)
    || fields.some(({ name }) => !clear.includes(name) && values[name] !== String(settings[name].value))
    || clear.length > 0

  function toggleClear(name: string, value: boolean) {
    setClear((previous) => value ? [...previous.filter((item) => item !== name), name] : previous.filter((item) => item !== name))
    setInvalid((previous) => previous.filter((item) => item !== name))
    setSaved(false)
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const invalidFields = fields.filter(({ name }) => !clear.includes(name) && (!values[name].trim() || !Number.isFinite(Number(values[name])))).map(({ name }) => name)
    setInvalid(invalidFields)
    if (invalidFields.length) return
    const body: Record<string, unknown> = {}
    if (!clear.includes('decisionEnabled') && enabled !== settings.decisionEnabled.value) body.decisionEnabled = enabled
    for (const { name } of fields) {
      if (!clear.includes(name) && values[name] !== String(settings[name].value)) body[name] = Number(values[name])
    }
    if (clear.length) body.clear = clear
    if (!Object.keys(body).length) return
    setPending(true)
    setError('')
    setSaved(false)
    try {
      await api('/api/admin/curation/tuning', { method: 'PATCH', body })
      await onSaved()
      setClear([])
      setSaved(true)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }

  return <form className="curation-tuning-form" onSubmit={submit} noValidate>
    <OverrideField label="판단 사용" name="decisionEnabled" type="boolean" hint="켜면 판단 모델로 반려·도메인을 먼저 고르고, 끄면 큐레이터 LLM이 판단합니다." setting={settings.decisionEnabled} value={enabled} onChange={(value) => { setEnabled(Boolean(value)); setSaved(false) }} clear={clear.includes('decisionEnabled')} onClearChange={(value) => toggleClear('decisionEnabled', value)} disabled={pending} />
    {fields.map((field) => <div key={field.name}>
      <OverrideField {...field} type="number" setting={settings[field.name]} value={values[field.name]} onChange={(value) => { setValues((previous) => ({ ...previous, [field.name]: String(value) })); setInvalid((previous) => previous.filter((item) => item !== field.name)); setSaved(false) }} clear={clear.includes(field.name)} onClearChange={(value) => toggleClear(field.name, value)} disabled={pending} />
      {invalid.includes(field.name) && <p className="error" role="alert">값을 입력하거나 설정 재정의 해제를 사용하세요.</p>}
    </div>)}
    {error && <p className="error" role="alert">{error}</p>}
    {saved && <p className="note" role="status">저장했습니다.</p>}
    <div className="actions"><button className="button button-primary" disabled={pending || !changed}>저장</button></div>
  </form>
}

export function Tuning() {
  const resource = useResource<TuningSettings>('/api/admin/curation/tuning')
  const decision = useResource<{ enabled: SettingValue<boolean> }>('/api/admin/settings/decision')
  const [current, setCurrent] = useState<TuningSettings>()
  const data = current ?? resource.data
  return <section className="curation-tuning">
    <h2>판단과 처리 한도</h2>
    <p className="note">변경한 값은 다음 Run부터 적용됩니다.</p>
    {decision.error && <p className="error" role="alert">{decision.error}</p>}
    {decision.data && !decision.data.enabled.value && <p className="note"><Link to="/settings">Settings</Link>에서 판단 모델이 꺼져 있어 큐레이터 LLM이 판단합니다</p>}
    {resource.loading && !data && <p className="note">불러오는 중…</p>}
    {resource.error && !data && <p className="error" role="alert">{resource.error}</p>}
    {data && <TuningForm key={JSON.stringify(data)} settings={data} onSaved={async () => setCurrent(await api<TuningSettings>('/api/admin/curation/tuning'))} />}
  </section>
}
