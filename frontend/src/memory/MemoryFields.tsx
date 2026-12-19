import { useState } from 'react'
import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { useProjects } from './projects.tsx'
import { SCOPE_LABELS, type MemoryDraft } from './types.ts'

export function MemoryFields({ draft }: { draft?: MemoryDraft }) {
  const projects = useProjects()
  const current = draft?.scope === 'PROJECT' ? draft.scopeKey : null
  const [scope, setScope] = useState(draft?.scope ?? 'GLOBAL')
  // 목록이 늦게 와도 선택값이 유지되도록 제어 컴포넌트로 둔다.
  const [projectId, setProjectId] = useState(current ?? '')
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
      {scope === 'PROJECT' && (
        <SelectField label="프로젝트" name="scopeKey" value={projectId} onChange={(event) => setProjectId(event.target.value)} required>
          <option value="" disabled>
            선택
          </option>
          {projectId && !projects.some((project) => project.id === projectId) && <option value={projectId}>{projectId}</option>}
          {projects.map((project) => (
            <option key={project.id} value={project.id}>
              {project.name}
            </option>
          ))}
        </SelectField>
      )}
      {scope !== 'GLOBAL' && scope !== 'PROJECT' && (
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
