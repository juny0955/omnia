export type Memory = {
  id: string
  title: string
  content: string
  scope: string
  scopeKey: string | null
  status: string
  version: number
}

export type Experience = {
  id: string
  type: string
  context: string
  observation: string
  feedback: string
  projectId: string | null
  taskId: string | null
  agentId: string | null
}

// status·reason은 경험 목록 API에만 있다.
export type ListedExperience = Experience & { status: string; reason: string | null }

export const EXPERIENCE_STATUS_LABELS: Record<string, string> = {
  PENDING: '대기',
  DEFERRED: '보류',
  FAILED: '실패',
  EXCLUDED: '제외',
  DONE: '완료',
}

export type MemoryDraft = { title: string; content: string; scope: string; scopeKey: string | null }

export const SCOPE_LABELS: Record<string, string> = {
  GLOBAL: '전역',
  PROJECT: '프로젝트',
  MACHINE: '머신',
}

export const STATUS_LABELS: Record<string, string> = {
  ACTIVE: '활성',
  SUSPENDED: '중지',
  ARCHIVED: '보관',
}

export const PROPOSAL_STATUS_LABELS: Record<string, string> = {
  PENDING: '검토 대기',
  APPROVED: '승인',
  REJECTED: '거절',
}

export const TYPE_LABELS: Record<string, string> = {
  PREFERENCE: '선호',
  CORRECTION: '정정',
  SUCCESS: '성공',
  FAILURE: '실패',
  EXCEPTION: '예외',
  FEEDBACK: '피드백',
}

export const ACTION_LABELS: Record<string, string> = {
  APPROVE: '승인',
  REJECT: '거절',
  SUSPEND: '중지',
  RESUME: '재개',
  ARCHIVE: '보관',
}

// 상태별로 보여줄 관리 동작. 실제 허용 여부는 서버가 검증한다.
export const STATUS_ACTIONS: Record<string, string[]> = {
  ACTIVE: ['SUSPEND', 'ARCHIVE'],
  SUSPENDED: ['RESUME', 'ARCHIVE'],
  ARCHIVED: [],
}

export const CONFIRM_ACTIONS = ['REJECT', 'ARCHIVE']

// memoryId는 CREATE가 승인되기 전에는 null이다.
export type Proposal = Omit<Memory, 'status'> & {
  memoryId: string | null
  status: string
  reason: string
  before: string | null
  action: string
}

export type ProposalDetail = Proposal & {
  evidence: Experience[]
  outputs: MemoryDraft[]
  sources: { memoryId: string; version: number }[]
  history: { version: number; event: string; actor: string; note: string | null; createdAt: string }[]
  beforeScope: string | null
  beforeScopeKey: string | null
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const isUuid = (value: string) => UUID.test(value)

export const PROPOSAL_ACTION_LABELS: Record<string, string> = {
  CREATE: '새 메모리',
  EDIT: '수정',
  SUSPEND: '중지',
  RESUME: '재개',
  ARCHIVE: '보관',
}

export const HISTORY_EVENT_LABELS: Record<string, string> = {
  PROPOSED: '제안',
  APPROVED: '승인',
  REJECTED: '거절',
  APPLIED: '규칙에 적용',
}

export type MemoryCurationSetting = {
  enabled: boolean
  llmModelId: string | null
  cron: string | null
  zone: string
  timeoutSeconds: number
  updatedAt: string
}

type StepStatus = 'SUCCEEDED' | 'FAILED' | 'SKIPPED' | null
export type MemoryCurationRun = {
  id: string
  triggerType: 'SCHEDULE' | 'MANUAL'
  llmModelId: string | null
  timeoutSeconds: number
  status: 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'SKIPPED'
  learningStatus: StepStatus
  learningResult: Record<string, number> | null
  learningError: string | null
  maintenanceStatus: StepStatus
  maintenanceResult: Record<string, number> | null
  maintenanceError: string | null
  errorMessage: string | null
  startedAt: string
  finishedAt: string | null
}
