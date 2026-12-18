import {
  DndContext,
  DragOverlay,
  KeyboardSensor,
  PointerSensor,
  useDraggable,
  useDroppable,
  useSensor,
  useSensors,
  type DragEndEvent,
  type KeyboardCoordinateGetter,
} from '@dnd-kit/core'
import { useState } from 'react'
import { TaskCard } from './TaskCard.tsx'
import { canMove } from './transitions.ts'
import { TASK_STATUS_LABELS, type Task, type TaskStatus } from './types.ts'

const DONE_LIMIT = 10

type Props = {
  columns: TaskStatus[]
  tasks: Task[]
  allTasks: Task[]
  onMove: (task: Task, to: TaskStatus) => void
  onOpen: (task: Task) => void
  onCancel: (task: Task) => void
}

// 키보드로는 좌우 방향키로 이동 가능한 다음 열의 위치로 건너뛴다.
const nextColumn: KeyboardCoordinateGetter = (event, { context: { active, collisionRect, droppableRects, droppableContainers } }) => {
  const direction = event.code === 'ArrowRight' ? 1 : event.code === 'ArrowLeft' ? -1 : 0
  if (!direction || !active || !collisionRect) return
  event.preventDefault()
  const candidates = droppableContainers
    .getEnabled()
    .map((container) => droppableRects.get(container.id))
    .filter((rect) => rect !== undefined)
    .filter((rect) => (direction > 0 ? rect.left > collisionRect.left + 1 : rect.left < collisionRect.left - 1))
    .sort((a, b) => direction * (a.left - b.left))
  const target = candidates[0]
  return target && { x: target.left, y: Math.max(collisionRect.top, target.top) }
}

export function TaskBoard({ columns, tasks, allTasks, onMove, onOpen, onCancel }: Props) {
  const [activeId, setActiveId] = useState<string | null>(null)
  const sensors = useSensors(
    useSensor(PointerSensor, { activationConstraint: { distance: 5 } }),
    useSensor(KeyboardSensor, { coordinateGetter: nextColumn }),
  )
  const active = tasks.find((task) => task.id === activeId)
  const titleOf = (id: unknown) => allTasks.find((task) => task.id === id)?.title ?? ''
  const columnOf = (id: unknown) => TASK_STATUS_LABELS[id as TaskStatus]

  function end({ active: dragged, over }: DragEndEvent) {
    setActiveId(null)
    const task = tasks.find((item) => item.id === dragged.id)
    if (task && over && canMove(task.status, over.id as TaskStatus)) onMove(task, over.id as TaskStatus)
  }

  function cardProps(task: Task) {
    const children = allTasks.filter((item) => item.parentId === task.id)
    return {
      task,
      parentTitle: task.parentId ? titleOf(task.parentId) : undefined,
      children: { done: children.filter((item) => item.status === 'DONE').length, total: children.length },
      onOpen: () => onOpen(task),
      onCancel: ['TODO', 'IN_PROGRESS', 'BLOCKED'].includes(task.status) ? () => onCancel(task) : undefined,
    }
  }

  return (
    <DndContext
      sensors={sensors}
      onDragStart={({ active: dragged }) => setActiveId(String(dragged.id))}
      onDragEnd={end}
      onDragCancel={() => setActiveId(null)}
      accessibility={{
        screenReaderInstructions: {
          draggable: '스페이스를 눌러 카드를 잡고, 좌우 방향키로 열을 고른 뒤 스페이스로 놓습니다. Esc는 취소입니다.',
        },
        announcements: {
          onDragStart: ({ active: a }) => `${titleOf(a.id)} 카드를 잡았습니다.`,
          onDragOver: ({ over }) => (over ? `${columnOf(over.id)} 열 위에 있습니다.` : undefined),
          onDragEnd: ({ active: a, over }) =>
            over ? `${titleOf(a.id)} 카드를 ${columnOf(over.id)} 열에 놓았습니다.` : '이동하지 않았습니다.',
          onDragCancel: () => '이동을 취소했습니다.',
        },
      }}
    >
      <div className="board">
        {columns.map((status) => (
          <Column key={status} status={status} activeStatus={active?.status} count={tasks.filter((t) => t.status === status).length}>
            {tasks
              .filter((task) => task.status === status)
              .sort((a, b) => (status === 'DONE' ? b.updatedAt.localeCompare(a.updatedAt) : 0))
              .map((task) => (
                <DraggableCard key={task.id} dragging={task.id === activeId} {...cardProps(task)} />
              ))}
          </Column>
        ))}
      </div>
      <DragOverlay>{active && <TaskCard {...cardProps(active)} onCancel={undefined} />}</DragOverlay>
    </DndContext>
  )
}

function Column({
  status,
  activeStatus,
  count,
  children,
}: {
  status: TaskStatus
  activeStatus?: TaskStatus
  count: number
  children: React.ReactNode[]
}) {
  const [expanded, setExpanded] = useState(false)
  const limited = status === 'DONE' && !expanded && children.length > DONE_LIMIT
  const blocked = activeStatus !== undefined && (status === 'CANCELLED' || !canMove(activeStatus, status))
  const { setNodeRef, isOver } = useDroppable({ id: status, disabled: status === 'CANCELLED' || blocked })

  return (
    <section ref={setNodeRef} className="column" data-over={isOver} data-blocked={blocked} aria-label={TASK_STATUS_LABELS[status]}>
      <h3>
        {TASK_STATUS_LABELS[status]} <span className="note">{count}</span>
      </h3>
      <div className="column-body">
        {limited ? children.slice(0, DONE_LIMIT) : children}
        {status === 'DONE' && children.length > DONE_LIMIT && (
          <button type="button" className="button" onClick={() => setExpanded(!expanded)}>
            {expanded ? '접기' : `더 보기 (${children.length - DONE_LIMIT})`}
          </button>
        )}
      </div>
    </section>
  )
}

function DraggableCard({ dragging, ...props }: { dragging: boolean } & React.ComponentProps<typeof TaskCard>) {
  const movable = props.task.status !== 'CANCELLED'
  const { setNodeRef, setActivatorNodeRef, attributes, listeners } = useDraggable({
    id: props.task.id,
    disabled: !movable,
  })

  return (
    <div ref={setNodeRef} className="draggable" data-dragging={dragging}>
      <TaskCard
        {...props}
        handle={movable ? { ref: setActivatorNodeRef, ...attributes, ...listeners } : undefined}
      />
    </div>
  )
}
