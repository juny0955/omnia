import { api } from '../api/client.ts'
import { FormDialog } from '../components/FormDialog.tsx'
import { ProjectFields } from './ProjectFields.tsx'
import type { Project } from './types.ts'

type Props = { onSaved: () => void; onClose: () => void }

export function CreateProjectDialog({ onSaved, onClose }: Props) {
  return (
    <FormDialog
      title="프로젝트 생성"
      submitLabel="생성"
      onClose={onClose}
      onSubmit={async (form) => {
        await api('/api/admin/projects', {
          method: 'POST',
          body: {
            name: form.get('name'),
            description: form.get('description'),
            goal: form.get('goal'),
            repositoryUrl: form.get('repositoryUrl') || null,
          },
        })
        onSaved()
      }}
    >
      <ProjectFields />
    </FormDialog>
  )
}

export function EditProjectDialog({ project, onSaved, onClose }: Props & { project: Project }) {
  return (
    <FormDialog
      title={`${project.name} 수정`}
      submitLabel="저장"
      onClose={onClose}
      onSubmit={async (form) => {
        const repositoryUrl = String(form.get('repositoryUrl')).trim()
        await api(`/api/admin/projects/${project.id}`, {
          method: 'PUT',
          body: {
            name: form.get('name'),
            description: form.get('description'),
            goal: form.get('goal'),
            status: form.get('status'),
            ...(repositoryUrl ? { repositoryUrl } : { clearRepositoryUrl: true }),
          },
        })
        onSaved()
      }}
    >
      <ProjectFields project={project} />
    </FormDialog>
  )
}
