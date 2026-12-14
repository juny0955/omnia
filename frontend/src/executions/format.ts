import type { Run } from './types.ts'

export const STATUS_LABELS: Record<Run['status'], string> = {
  RUNNING: '실행 중',
  SUCCEEDED: '성공',
  FAILED: '실패',
  SKIPPED: '건너뜀',
  ABORTED: '중단',
}

export const formatTime = (value: string) => new Date(value).toLocaleString('ko-KR')

export function formatDuration(run: Run) {
  if (!run.finishedAt) return '-'
  return `${((Date.parse(run.finishedAt) - Date.parse(run.startedAt)) / 1000).toFixed(1)}초`
}
