import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { PROJECT_STATUSES, PROJECT_STATUS_LABELS, type Project } from './types.ts'

export function ProjectFields({ project }: { project?: Project }) {
  return (
    <>
      <TextField label="이름" name="name" defaultValue={project?.name} maxLength={100} required />
      <TextAreaField label="설명" name="description" rows={3} defaultValue={project?.description} />
      <TextAreaField label="목표" name="goal" rows={3} defaultValue={project?.goal} />
      <TextField
        label="저장소 주소"
        name="repositoryUrl"
        type="url"
        placeholder="https://github.com/…"
        defaultValue={project?.repositoryUrl ?? ''}
      />
      {project && (
        <SelectField label="상태" name="status" defaultValue={project.status}>
          {PROJECT_STATUSES.map((status) => (
            <option key={status} value={status}>
              {PROJECT_STATUS_LABELS[status]}
            </option>
          ))}
        </SelectField>
      )}
    </>
  )
}
