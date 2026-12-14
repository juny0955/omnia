export type Run = {
  id: string
  profileId: string | null
  triggerType: 'SCHEDULE' | 'MANUAL'
  status: 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'SKIPPED' | 'ABORTED'
  model: string | null
  promptVersion: number | null
  startedAt: string
  finishedAt: string | null
  errorMessage: string | null
  succeededItems: number
  failedItems: number
  inputTokens: number
  outputTokens: number
}

export type RunItem = {
  id: string
  subjectType: string
  subjectId: string
  outcome: 'SUCCEEDED' | 'FAILED'
  result: string | null
  errorMessage: string | null
  inputTokens: number | null
  outputTokens: number | null
}
