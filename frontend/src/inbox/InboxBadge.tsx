import type { InboxStatus } from './types.ts'

export function InboxBadge({ status }: { status: InboxStatus }) {
  return <span className={`badge status status-${status.toLowerCase()}`}>{status}</span>
}
