export type Run = {
  id: string
  triggerType: 'SCHEDULE' | 'MANUAL'
  status: 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'SKIPPED' | 'ABORTED'
  model: string | null
  startedAt: string
  finishedAt: string | null
  errorMessage: string | null
  succeededItems: number
  failedItems: number
  inputTokens: number
  outputTokens: number
}
