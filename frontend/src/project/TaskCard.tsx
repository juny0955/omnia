import { Bot, GripVertical, MoreHorizontal } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { TASK_PRIORITY_LABELS, type Task } from './types.ts'

type Props = {
  task: Task
  parentTitle?: string
  children: { done: number; total: number }
  onOpen: () => void
  onCancel?: () => void
  handle?: React.ComponentPropsWithoutRef<'button'> & { ref?: React.Ref<HTMLButtonElement> }
}

export function TaskCard({ task, parentTitle, children, onOpen, onCancel, handle }: Props) {
  return (
    <div className="task-card" data-status={task.status}>
      <div className="task-card-top">
        {handle && (
          <button type="button" className="icon-button task-handle" aria-label={`${task.title} 이동`} {...handle}>
            <GripVertical size={16} aria-hidden />
          </button>
        )}
        <button type="button" className="link-button task-title" onClick={onOpen}>
          {task.title}
        </button>
        {onCancel && <CardMenu title={task.title} onCancel={onCancel} />}
      </div>
      {parentTitle && <p className="task-parent">상위: {parentTitle}</p>}
      <div className="task-meta">
        <span className={`badge priority priority-${task.priority.toLowerCase()}`}>
          {TASK_PRIORITY_LABELS[task.priority]}
        </span>
        {children.total > 0 && (
          <span className="task-count" title="완료 / 전체 하위 작업">
            하위 {children.done}/{children.total}
          </span>
        )}
        {task.createdByAgentId && (
          <span className="task-agent" title="에이전트가 만든 작업">
            <Bot size={14} aria-hidden />
            <span className="sr-only">에이전트가 만든 작업</span>
          </span>
        )}
      </div>
    </div>
  )
}

function CardMenu({ title, onCancel }: { title: string; onCancel: () => void }) {
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!open) return
    const close = (event: Event) => {
      if (event instanceof KeyboardEvent ? event.key === 'Escape' : !ref.current?.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    document.addEventListener('pointerdown', close)
    document.addEventListener('keydown', close)
    return () => {
      document.removeEventListener('pointerdown', close)
      document.removeEventListener('keydown', close)
    }
  }, [open])

  return (
    <div className="card-menu" ref={ref}>
      <button
        type="button"
        className="icon-button"
        aria-label={`${title} 메뉴`}
        aria-expanded={open}
        onClick={() => setOpen(!open)}
      >
        <MoreHorizontal size={16} aria-hidden />
      </button>
      {open && (
        <button
          type="button"
          className="account-item card-menu-item"
          onClick={() => {
            setOpen(false)
            onCancel()
          }}
        >
          작업 취소
        </button>
      )}
    </div>
  )
}
