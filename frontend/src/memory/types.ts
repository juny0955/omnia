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

// processed는 경험 목록 API에만 있다.
export type ListedExperience = Experience & { processed: boolean }

export type MemoryDraft = { title: string; content: string; scope: string; scopeKey: string | null }

export const SCOPE_LABELS: Record<string, string> = {
  GLOBAL: '전역',
  PROJECT: '프로젝트',
  MACHINE: '머신',
  TOOL: '도구',
}

export const STATUS_LABELS: Record<string, string> = {
  CANDIDATE: '후보',
  ACTIVE: '활성',
  REJECTED: '거절',
  SUSPENDED: '중지',
  ARCHIVED: '보관',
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
  CANDIDATE: ['APPROVE', 'REJECT'],
  ACTIVE: ['SUSPEND', 'ARCHIVE'],
  SUSPENDED: ['RESUME', 'ARCHIVE'],
  REJECTED: ['ARCHIVE'],
  ARCHIVED: [],
}

export const CONFIRM_ACTIONS = ['REJECT', 'ARCHIVE']

export type Proposal = Memory & {
  reason: string
  before: string | null
  action: string
}

export type ProposalDetail = Proposal & {
  evidence: Experience[]
  outputs: MemoryDraft[]
  sources: { memoryId: string; version: number }[]
  history: { version: number; event: string; actor: string; note: string | null; createdAt: string }[]
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
export const isUuid = (value: string) => UUID.test(value)

export const PROPOSAL_ACTION_LABELS: Record<string, string> = {
  CREATE: '새 메모리',
  EDIT: '수정',
  SCOPE: '범위 변경',
  MERGE: '병합',
  SPLIT: '분할',
  SUSPEND: '중지',
  ARCHIVE: '보관',
}
