import type { InputHTMLAttributes } from 'react'

export function TextField({ label, ...input }: InputHTMLAttributes<HTMLInputElement> & { label: string }) {
  return (
    <label className="field">
      {label}
      <input className="input" autoComplete="off" {...input} />
    </label>
  )
}

export function EnabledField({ defaultChecked }: { defaultChecked: boolean }) {
  return (
    <label className="check">
      <input type="checkbox" name="enabled" defaultChecked={defaultChecked} />
      사용
    </label>
  )
}

export function StatusBadge({ enabled }: { enabled: boolean }) {
  return <span className={enabled ? 'badge badge-on' : 'badge'}>{enabled ? '사용' : '중지'}</span>
}
