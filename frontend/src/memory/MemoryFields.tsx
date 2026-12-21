import { useState } from 'react'
import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { useMachines, useProjects } from './projects.tsx'
import { SCOPE_LABELS, type MemoryDraft } from './types.ts'

export function MemoryFields({ draft }: { draft?: MemoryDraft }) {
  const projects = useProjects()
  const machines = useMachines()
  const [scope, setScope] = useState(draft?.scope ?? 'GLOBAL')
  // 목록이 늦게 와도 선택값이 유지되도록 제어 컴포넌트로 둔다.
  const [key, setKey] = useState(draft?.scopeKey ?? '')
  const options = scope === 'PROJECT' ? projects : machines
  return (
    <>
      <TextField label="제목" name="title" defaultValue={draft?.title} maxLength={200} required />
      <TextAreaField label="내용" name="content" rows={6} defaultValue={draft?.content} required />
      <SelectField label="범위" name="scope" value={scope} onChange={(event) => {
          setScope(event.target.value)
          setKey(event.target.value === draft?.scope ? (draft.scopeKey ?? '') : '')
        }}>
        {Object.entries(SCOPE_LABELS).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      {(scope === 'PROJECT' || scope === 'MACHINE') && (
        <SelectField label={SCOPE_LABELS[scope]} name="scopeKey" value={key} onChange={(event) => setKey(event.target.value)} required>
          <option value="" disabled>
            선택
          </option>
          {key && !options.some((item) => item.id === key) && <option value={key}>{key}</option>}
          {options.map((item) => (
            <option key={item.id} value={item.id}>
              {item.name}
            </option>
          ))}
        </SelectField>
      )}
    </>
  )
}

export function readDraft(form: FormData): MemoryDraft {
  const scope = String(form.get('scope'))
  return {
    title: String(form.get('title')),
    content: String(form.get('content')),
    scope,
    scopeKey: scope === 'GLOBAL' ? null : String(form.get('scopeKey')).trim(),
  }
}
