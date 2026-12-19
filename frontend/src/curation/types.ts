import type { Run as RuntimeRun } from '../executions/types.ts'

export type Setting = {
  enabled: boolean
  llmModelId: string | null
  agentId: string | null
  cron: string | null
  zone: string
  maxItemsPerRun: number
  itemTimeoutSeconds: number
  updatedAt: string
}
export type Option = { id: string; label: string }

export type Instruction = { domain: string; version: number | null; body: string; usesDefault: boolean }

export type Run = Pick<
  RuntimeRun,
  | 'id'
  | 'status'
  | 'startedAt'
  | 'finishedAt'
  | 'triggerType'
  | 'succeededItems'
  | 'failedItems'
  | 'inputTokens'
  | 'outputTokens'
  | 'errorMessage'
  | 'model'
> & {
  learning: { examined: number; duplicates: number; proposed: number; attached: number; findings: number; suppressed: number; deferred: number } | null
}
export type Detail = {
  run: Run
  instructions: { domain: string; version: number | null }[]
  items: {
    id: string
    inboxId: string
    outcome: 'SUCCEEDED' | 'FAILED'
    result: string | null
    errorMessage: string | null
    inputTokens: number | null
    outputTokens: number | null
  }[]
}
