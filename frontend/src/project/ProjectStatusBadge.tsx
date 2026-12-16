import { PROJECT_STATUS_LABELS, type ProjectStatus } from './types.ts'

const CLASSES: Record<ProjectStatus, string> = {
  ACTIVE: 'badge status status-processing',
  COMPLETED: 'badge status status-completed',
  ARCHIVED: 'badge status',
}

export function ProjectStatusBadge({ status }: { status: ProjectStatus }) {
  return <span className={CLASSES[status]}>{PROJECT_STATUS_LABELS[status]}</span>
}
