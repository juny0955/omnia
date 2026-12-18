export const PROJECT_STATUSES = ['ACTIVE', 'COMPLETED', 'ARCHIVED'] as const
export type ProjectStatus = (typeof PROJECT_STATUSES)[number]

export const PROJECT_STATUS_LABELS: Record<ProjectStatus, string> = {
  ACTIVE: '진행 중',
  COMPLETED: '완료',
  ARCHIVED: '보관',
}

export type Project = {
  id: string
  name: string
  description: string
  goal: string
  repositoryUrl: string | null
  status: ProjectStatus
  taskCounts: TaskCounts
  createdAt: string
  updatedAt: string
}

export type TaskCounts = { todo: number; inProgress: number; blocked: number; done: number; cancelled: number }

export const TASK_STATUSES = ['TODO', 'IN_PROGRESS', 'BLOCKED', 'DONE', 'CANCELLED'] as const
export type TaskStatus = (typeof TASK_STATUSES)[number]

export const TASK_STATUS_LABELS: Record<TaskStatus, string> = {
  TODO: '할 일',
  IN_PROGRESS: '진행 중',
  BLOCKED: '막힘',
  DONE: '완료',
  CANCELLED: '취소',
}

export const TASK_PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'] as const
export type TaskPriority = (typeof TASK_PRIORITIES)[number]

export const TASK_PRIORITY_LABELS: Record<TaskPriority, string> = {
  LOW: '낮음',
  MEDIUM: '보통',
  HIGH: '높음',
  URGENT: '긴급',
}

export type Task = {
  id: string
  projectId: string
  parentId: string | null
  title: string
  description: string
  status: TaskStatus
  priority: TaskPriority
  createdByAgentId: string | null
  version: number
  createdAt: string
  updatedAt: string
}

export const NOTE_TYPES = ['COMMENT', 'PROGRESS', 'BLOCKER', 'HANDOFF', 'RESULT'] as const
export type NoteType = (typeof NOTE_TYPES)[number]

export const NOTE_TYPE_LABELS: Record<NoteType, string> = {
  COMMENT: '코멘트',
  PROGRESS: '진행',
  BLOCKER: '블로커',
  HANDOFF: '인계',
  RESULT: '결과',
}

export type TaskNote = {
  id: string
  taskId: string
  agentId: string | null
  type: NoteType
  body: string
  createdAt: string
}

export const DOCUMENT_TYPES = ['CONTEXT', 'DESIGN', 'DECISION', 'NOTE'] as const
export type DocumentType = (typeof DOCUMENT_TYPES)[number]

export const DOCUMENT_TYPE_LABELS: Record<DocumentType, string> = {
  CONTEXT: '컨텍스트',
  DESIGN: '설계',
  DECISION: '결정',
  NOTE: '노트',
}

export type ProjectDocument = {
  id: string
  projectId: string
  title: string
  type: DocumentType
  version: number
  updatedAt: string
}

export type ProjectDocumentDetail = ProjectDocument & { body: string; createdAt: string }

export { formatDate } from '../knowledge/types.ts'
