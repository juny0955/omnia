import { STATUS_LABELS } from './format.ts'
import type { Run } from './types.ts'

export function RunBadge({ status }: { status: Run['status'] }) {
  const tone = status === 'SUCCEEDED' ? ' badge-on' : status === 'FAILED' || status === 'ABORTED' ? ' badge-fail' : ''
  return <span className={`badge${tone}`}>{STATUS_LABELS[status]}</span>
}
