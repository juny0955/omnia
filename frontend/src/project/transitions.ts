import type { TaskStatus } from './types.ts'

export function canMove(from: TaskStatus, to: TaskStatus) {
  if (from === to || from === 'CANCELLED') return false
  return from === 'DONE' ? to === 'TODO' : true
}
