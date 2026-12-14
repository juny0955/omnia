export type InboxStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'REJECTED' | 'FAILED'

export type InboxSummary = {
  id: string
  title: string | null
  preview: string
  status: InboxStatus
  submittedBy: string
  attemptCount: number
  createdAt: string
  processedAt: string | null
}

export type InboxStats = { pending: number; processing: number; failed: number }

export type InboxHistory = {
  attempt: number
  status: 'COMPLETED' | 'REJECTED' | 'FAILED'
  reason: string | null
  errorMessage: string | null
  startedAt: string
  finishedAt: string
  results: { targetDomain: string; targetType: string; targetId: string; operation: string }[]
}

export type InboxDetail = InboxSummary & {
  content: string
  metadata: Record<string, unknown>
  history: InboxHistory[]
}

export const STATUS_LABELS: Record<InboxStatus, string> = {
  PENDING: '대기',
  PROCESSING: '처리 중',
  COMPLETED: '완료',
  REJECTED: '거절',
  FAILED: '실패',
}

export const formatTime = (value: string) => new Date(value).toLocaleString('ko-KR')

export function formatShortTime(value: string) {
  const date = new Date(value)
  const today = date.toDateString() === new Date().toDateString()
  return date.toLocaleString('ko-KR', {
    ...(!today && { month: 'numeric', day: 'numeric' }),
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}
