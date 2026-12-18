import { Plus } from 'lucide-react'
import { useState } from 'react'
import { ApiError, api } from '../api/client.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { CreateTaskDialog } from './CreateTaskDialog.tsx'
import { TaskBoard } from './TaskBoard.tsx'
import { TaskDialog } from './TaskDialog.tsx'
import { TASK_PRIORITY_LABELS, type Task, type TaskPriority, type TaskStatus } from './types.ts'

const COLUMNS: TaskStatus[] = ['TODO', 'IN_PROGRESS', 'BLOCKED', 'DONE']
const CONFLICT = '다른 곳에서 먼저 변경되어 목록을 다시 불러왔습니다.'

type Props = { projectId: string; tasks: Task[]; reload: () => void }
export type TaskPatch = Partial<Pick<Task, 'title' | 'description' | 'status' | 'priority'>>

export function TasksTab({ projectId, tasks, reload }: Props) {
  const [items, setItems] = useState(tasks)
  const [source, setSource] = useState(tasks)
  const [showCancelled, setShowCancelled] = useState(false)
  const [query, setQuery] = useState('')
  const [priority, setPriority] = useState<TaskPriority | ''>('')
  const [notice, setNotice] = useState('')
  const [creating, setCreating] = useState(false)
  const [openId, setOpenId] = useState<string | null>(null)
  const [cancelling, setCancelling] = useState<Task | null>(null)

  if (source !== tasks) {
    setSource(tasks)
    setItems(tasks)
  }

  const open = items.find((task) => task.id === openId)
  const visible = items.filter(
    (task) =>
      (showCancelled || task.status !== 'CANCELLED') &&
      (!priority || task.priority === priority) &&
      task.title.toLowerCase().includes(query.trim().toLowerCase()),
  )

  async function save(task: Task, patch: TaskPatch) {
    try {
      const result = await api<{ version: number }>(`/api/admin/tasks/${task.id}`, {
        method: 'PUT',
        body: { expectedVersion: task.version, ...patch },
      })
      setItems((current) => current.map((t) => (t.id === task.id ? { ...t, ...patch, version: result.version } : t)))
      reload()
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        reload()
        throw new Error(CONFLICT)
      }
      throw e
    }
  }

  async function move(task: Task, status: TaskStatus) {
    setNotice('')
    setItems((current) => current.map((t) => (t.id === task.id ? { ...t, status } : t)))
    try {
      await save(task, { status })
    } catch (e) {
      setItems((current) => current.map((t) => (t.id === task.id && t.status === status ? { ...t, status: task.status } : t)))
      setNotice((e as Error).message)
    }
  }

  return (
    <>
      <div className="inbox-toolbar filter-toolbar project-tab-toolbar">
        <input
          type="search"
          className="input pill"
          aria-label="작업 검색"
          placeholder="제목 검색"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
        />
        <select
          className="input pill"
          aria-label="우선순위"
          value={priority}
          onChange={(event) => setPriority(event.target.value as TaskPriority | '')}
        >
          <option value="">모든 우선순위</option>
          {(Object.keys(TASK_PRIORITY_LABELS) as TaskPriority[]).map((key) => (
            <option key={key} value={key}>
              {TASK_PRIORITY_LABELS[key]}
            </option>
          ))}
        </select>
        <label className="check">
          <input type="checkbox" checked={showCancelled} onChange={(event) => setShowCancelled(event.target.checked)} />
          취소된 작업 보기
        </label>
        <button type="button" className="button button-primary" onClick={() => setCreating(true)}>
          <Plus size={16} aria-hidden />
          작업 생성
        </button>
      </div>

      {notice && (
        <p className="error" role="alert">
          {notice}
        </p>
      )}
      {items.length === 0 && <p className="note">작업이 없습니다.</p>}

      <TaskBoard
        columns={showCancelled ? [...COLUMNS, 'CANCELLED'] : COLUMNS}
        tasks={visible}
        allTasks={items}
        onMove={move}
        onOpen={(task) => setOpenId(task.id)}
        onCancel={setCancelling}
      />

      {creating && <CreateTaskDialog projectId={projectId} tasks={items} onSaved={reload} onClose={() => setCreating(false)} />}
      {open && <TaskDialog task={open} tasks={items} onSave={save} onOpen={setOpenId} onClose={() => setOpenId(null)} />}
      {cancelling && (
        <ConfirmDialog
          title="작업 취소"
          message={`'${cancelling.title}' 작업을 취소할까요? 취소한 작업은 다시 되돌릴 수 없습니다.`}
          confirmLabel="작업 취소"
          onConfirm={() => save(cancelling, { status: 'CANCELLED' })}
          onClose={() => setCancelling(null)}
        />
      )}
    </>
  )
}
