import { useState, type SubmitEvent } from 'react'
import type { Agent } from '../agents/types.ts'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { SelectField, TextAreaField, TextField } from '../components/fields.tsx'
import { Dialog } from '../components/Dialog.tsx'
import { formatShortTime } from '../inbox/types.ts'
import type { TaskPatch } from './TasksTab.tsx'
import {
  NOTE_TYPES,
  NOTE_TYPE_LABELS,
  TASK_PRIORITIES,
  TASK_PRIORITY_LABELS,
  TASK_STATUS_LABELS,
  type Task,
  type TaskNote,
} from './types.ts'

type Props = {
  task: Task
  tasks: Task[]
  onSave: (task: Task, patch: TaskPatch) => Promise<void>
  onOpen: (id: string) => void
  onClose: () => void
}

export function TaskDialog({ task, tasks, onSave, onOpen, onClose }: Props) {
  const children = tasks.filter((item) => item.parentId === task.id)

  return (
    <Dialog title={task.title} wide onClose={onClose}>
      <p>
        {TASK_STATUS_LABELS[task.status]} · {formatShortTime(task.updatedAt)} 수정
      </p>
      <EditForm key={task.id} task={task} onSave={onSave} />

      <section className="task-section">
        <h2>하위 작업</h2>
        {children.length === 0 && <p className="note">하위 작업이 없습니다.</p>}
        <ul className="card-list">
          {children.map((child) => (
            <li key={child.id} className="overview-row">
              <button type="button" className="link-button" onClick={() => onOpen(child.id)}>
                {child.title}
              </button>
              <small>{TASK_STATUS_LABELS[child.status]}</small>
            </li>
          ))}
        </ul>
      </section>

      <Notes taskId={task.id} />

      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}

function EditForm({ task, onSave }: Pick<Props, 'task' | 'onSave'>) {
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [saved, setSaved] = useState(false)

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setPending(true)
    setSaved(false)
    setError('')
    try {
      await onSave(task, {
        title: String(form.get('title')),
        description: String(form.get('description')),
        priority: form.get('priority') as Task['priority'],
      })
      setSaved(true)
    } catch (e) {
      setError((e as Error).message)
    }
    setPending(false)
  }

  return (
    <form onSubmit={submit} onChange={() => setSaved(false)}>
      <TextField label="제목" name="title" defaultValue={task.title} required />
      <TextAreaField label="설명" name="description" rows={4} defaultValue={task.description} />
      <SelectField label="우선순위" name="priority" defaultValue={task.priority}>
        {TASK_PRIORITIES.map((priority) => (
          <option key={priority} value={priority}>
            {TASK_PRIORITY_LABELS[priority]}
          </option>
        ))}
      </SelectField>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        {saved && <span className="note">저장했습니다.</span>}
        <button className="button button-primary" disabled={pending}>
          저장
        </button>
      </div>
    </form>
  )
}

function Notes({ taskId }: { taskId: string }) {
  const notes = useResource<TaskNote[]>(`/api/admin/tasks/${taskId}/notes`)
  const agents = useResource<Agent[]>('/api/admin/agents')
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const author = (note: TaskNote) =>
    note.agentId ? (agents.data?.find((agent) => agent.id === note.agentId)?.name ?? '에이전트') : '관리자'
  const sorted = notes.data && [...notes.data].sort((a, b) => b.createdAt.localeCompare(a.createdAt))

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    const formElement = event.currentTarget
    const form = new FormData(formElement)
    setPending(true)
    setError('')
    try {
      await api(`/api/admin/tasks/${taskId}/notes`, {
        method: 'POST',
        body: { type: form.get('type'), body: form.get('body') },
      })
      formElement.reset()
      notes.reload()
    } catch (e) {
      setError((e as Error).message)
    }
    setPending(false)
  }

  return (
    <section className="task-section">
      <h2>작업 기록</h2>
      <form onSubmit={submit}>
        <SelectField label="유형" name="type" defaultValue="COMMENT">
          {NOTE_TYPES.map((type) => (
            <option key={type} value={type}>
              {NOTE_TYPE_LABELS[type]}
            </option>
          ))}
        </SelectField>
        <TextAreaField label="내용" name="body" rows={3} required />
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <div className="actions">
          <button className="button button-primary" disabled={pending}>
            기록 추가
          </button>
        </div>
      </form>

      {notes.loading && <p className="note">불러오는 중…</p>}
      {notes.error && (
        <p className="error" role="alert">
          {notes.error}
        </p>
      )}
      {sorted?.length === 0 && <p className="note">기록이 없습니다.</p>}
      <ul className="card-list">
        {sorted?.map((note) => (
          <li key={note.id} className={`task-note task-note-${note.type.toLowerCase()}`}>
            <div className="inbox-row">
              <span className={`badge note-type note-type-${note.type.toLowerCase()}`}>{NOTE_TYPE_LABELS[note.type]}</span>
              <small>
                {author(note)} · {formatShortTime(note.createdAt)}
              </small>
            </div>
            <p className="break">{note.body}</p>
          </li>
        ))}
      </ul>
    </section>
  )
}
