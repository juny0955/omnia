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

export function OverrideField({ label, name, hint, setting, value, onChange, type = 'text', step, clear, onClearChange, disabled }: OverrideFieldProps) {
  return (
    <div className="field">
      <label htmlFor={name}>{label} <SettingSourceBadge source={setting.source} /></label>
      {type === 'boolean' ? (
        <label className="check"><input id={name} name={name} type="checkbox" checked={Boolean(value)} disabled={disabled || clear} onChange={(event) => onChange(event.target.checked)} /> 사용</label>
      ) : (
        <input className="input" id={name} name={name} type={type} step={step} value={String(value)} disabled={disabled || clear} onChange={(event) => onChange(event.target.value)} />
      )}
      {hint && <p className="note">{hint}</p>}
      {setting.source === 'DATABASE' && (
        <>
          <p className="note">해제하면 {typeof setting.fallbackValue === 'boolean' ? (setting.fallbackValue ? '사용' : '사용 안 함') : String(setting.fallbackValue)}({sourceLabels[setting.fallbackSource]})가 적용됩니다.</p>
          <div><button className="button button-secondary" type="button" disabled={disabled} onClick={() => onClearChange(!clear)}>{clear ? '재정의 해제 취소' : '설정 재정의 해제'}</button></div>
          {clear && <p className="note">저장하면 재정의가 해제됩니다.</p>}
        </>
      )}
    </div>
  )
}

export function SecretOverrideField({ label, name, hint, setting, value, onChange, clear, onClearChange, disabled }: CommonProps & {
  setting: SecretSettingValue
  value: string
  onChange: (value: string) => void
}) {
  return (
    <div className="field">
      <label htmlFor={name}>{label} <SettingSourceBadge source={setting.source} /></label>
      <p className="note">{setting.configured ? '설정됨' : '설정되지 않음'}</p>
      <input className="input" id={name} name={name} type="password" autoComplete="new-password" value={value} disabled={disabled || clear} placeholder={setting.configured ? '새 키로 교체' : '키 입력'} onChange={(event) => onChange(event.target.value)} />
      {hint && <p className="note">{hint}</p>}
      {setting.source === 'DATABASE' && (
        <>
          <p className="note">해제하면 {setting.fallbackConfigured ? '설정됨' : '설정되지 않음'}({sourceLabels[setting.fallbackSource]})이 적용됩니다.</p>
          <div><button className="button button-secondary" type="button" disabled={disabled} onClick={() => onClearChange(!clear)}>{clear ? '재정의 해제 취소' : '설정 재정의 해제'}</button></div>
          {clear && <p className="note">저장하면 재정의가 해제됩니다.</p>}
        </>
      )}
    </div>
  )
}
