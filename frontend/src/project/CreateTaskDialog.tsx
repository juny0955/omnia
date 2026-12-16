import { api } from '../api/client.ts'
import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { TASK_PRIORITIES, TASK_PRIORITY_LABELS, type Task } from './types.ts'

type Props = { projectId: string; tasks: Task[]; onSaved: () => void; onClose: () => void }

export function CreateTaskDialog({ projectId, tasks, onSaved, onClose }: Props) {
  return (
    <FormDialog
      title="작업 생성"
      submitLabel="생성"
      onClose={onClose}
      onSubmit={async (form) => {
        await api(`/api/admin/projects/${projectId}/tasks`, {
          method: 'POST',
          body: {
            title: form.get('title'),
            description: form.get('description'),
            priority: form.get('priority'),
            parentId: form.get('parentId') || null,
          },
        })
        onSaved()
      }}
    >
      <TextField label="제목" name="title" required />
      <TextAreaField label="설명" name="description" rows={4} />
      <SelectField label="우선순위" name="priority" defaultValue="MEDIUM">
        {TASK_PRIORITIES.map((priority) => (
          <option key={priority} value={priority}>
            {TASK_PRIORITY_LABELS[priority]}
          </option>
        ))}
      </SelectField>
      <SelectField label="상위 작업" name="parentId" defaultValue="">
        <option value="">없음</option>
        {tasks
          .filter((task) => task.status !== 'CANCELLED')
          .map((task) => (
            <option key={task.id} value={task.id}>
              {task.title}
            </option>
          ))}
      </SelectField>
    </FormDialog>
  )
}
