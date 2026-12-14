import { STATUS_LABELS } from './format.ts'
import type { Run, RunItem } from './types.ts'

export function RunBadge({ status }: { status: Run['status'] | RunItem['outcome'] }) {
  const tone = status === 'SUCCEEDED' ? ' badge-on' : status === 'FAILED' || status === 'ABORTED' ? ' badge-fail' : ''
  return <span className={`badge${tone}`}>{STATUS_LABELS[status]}</span>
}
