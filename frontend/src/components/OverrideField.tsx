import './override-field.css'

export type SettingSource = 'DATABASE' | 'CONFIGURATION' | 'DEFAULT'

export type SettingValue<T> = {
  value: T
  source: SettingSource
  fallbackValue: T
  fallbackSource: SettingSource
}

export type SecretSettingValue = {
  configured: boolean
  source: SettingSource
  fallbackConfigured: boolean
  fallbackSource: SettingSource
}

const sourceLabels: Record<SettingSource, string> = {
  DATABASE: '대시보드 설정',
  CONFIGURATION: '서버 설정',
  DEFAULT: '기본값',
}

export function SettingSourceBadge({ source }: { source: SettingSource }) {
  return <span className="badge">{sourceLabels[source]}</span>
}

type CommonProps = {
  label: string
  name: string
  hint?: string
  clear: boolean
  onClearChange: (clear: boolean) => void
  disabled?: boolean
}

type OverrideFieldProps = CommonProps & {
  setting: SettingValue<string | number | boolean>
  value: string | number | boolean
  onChange: (value: string | boolean) => void
  type?: 'text' | 'number' | 'boolean'
  step?: number | string
}

function ClearControl({ setting, fallback, clear, onClearChange, disabled }: {
  setting: { source: SettingSource; fallbackSource: SettingSource }
  fallback: string
  clear: boolean
  onClearChange: (clear: boolean) => void
  disabled?: boolean
}) {
  if (setting.source !== 'DATABASE') return null
  return (
    <button className="button button-secondary ov-clear" type="button" disabled={disabled} title={`해제하면 ${fallback}(${sourceLabels[setting.fallbackSource]})가 적용됩니다.`} onClick={() => onClearChange(!clear)}>{clear ? '해제 취소' : '재정의 해제'}</button>
  )
}

function Notes({ hint, clear, database }: { hint?: string; clear: boolean; database: boolean }) {
  return (
    <>
      {hint && <p className="note ov-note">{hint}</p>}
      {database && clear && <p className="note ov-note">저장하면 재정의가 해제됩니다.</p>}
    </>
  )
}

export function OverrideField({ label, name, hint, setting, value, onChange, type = 'text', step, clear, onClearChange, disabled }: OverrideFieldProps) {
  const fallback = typeof setting.fallbackValue === 'boolean' ? (setting.fallbackValue ? '사용' : '사용 안 함') : String(setting.fallbackValue)
  return (
    <div className="ov-row">
      <label className="ov-label" htmlFor={name}>{label} <SettingSourceBadge source={setting.source} /></label>
      {type === 'boolean' ? (
        <label className="check ov-control"><input id={name} name={name} type="checkbox" checked={Boolean(value)} disabled={disabled || clear} onChange={(event) => onChange(event.target.checked)} /> 사용</label>
      ) : (
        <input className={`input ov-control ${type === 'number' ? 'ov-short' : 'ov-medium'}`} id={name} name={name} type={type} step={step} value={String(value)} disabled={disabled || clear} onChange={(event) => onChange(event.target.value)} />
      )}
      <ClearControl setting={setting} fallback={fallback} clear={clear} onClearChange={onClearChange} disabled={disabled} />
      <Notes hint={hint} clear={clear} database={setting.source === 'DATABASE'} />
    </div>
  )
}

export function SecretOverrideField({ label, name, hint, setting, value, onChange, clear, onClearChange, disabled }: CommonProps & {
  setting: SecretSettingValue
  value: string
  onChange: (value: string) => void
}) {
  return (
    <div className="ov-row">
      <label className="ov-label" htmlFor={name}>{label} <SettingSourceBadge source={setting.source} /></label>
      <input className="input ov-control ov-medium" id={name} name={name} type="password" autoComplete="new-password" value={value} disabled={disabled || clear} placeholder={setting.configured ? '설정됨 · 새 키로 교체' : '키 입력'} onChange={(event) => onChange(event.target.value)} />
      <ClearControl setting={setting} fallback={setting.fallbackConfigured ? '설정됨' : '설정되지 않음'} clear={clear} onClearChange={onClearChange} disabled={disabled} />
      <Notes hint={hint} clear={clear} database={setting.source === 'DATABASE'} />
    </div>
  )
}
