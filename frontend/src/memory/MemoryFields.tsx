import { useState } from 'react'
import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { SCOPE_LABELS, type MemoryDraft } from './types.ts'

export function MemoryFields({ draft }: { draft?: MemoryDraft }) {
  const [scope, setScope] = useState(draft?.scope ?? 'GLOBAL')
  return (
    <>
      <TextField label="제목" name="title" defaultValue={draft?.title} maxLength={200} required />
      <TextAreaField label="내용" name="content" rows={6} defaultValue={draft?.content} required />
      <SelectField label="범위" name="scope" value={scope} onChange={(event) => setScope(event.target.value)}>
        {Object.entries(SCOPE_LABELS).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      {scope !== 'GLOBAL' && (
        <TextField
          label={scope === 'TOOL' ? '도구 이름' : `${SCOPE_LABELS[scope]} ID`}
          name="scopeKey"
          defaultValue={draft?.scopeKey ?? ''}
          required
        />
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
