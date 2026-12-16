import type { Task } from './types.ts'

export function summarize(tasks: Task[]) {
  const count = (status: Task['status']) => tasks.filter((task) => task.status === status).length
  const done = count('DONE')
  const counted = tasks.length - count('CANCELLED')
  return {
    total: tasks.length,
    inProgress: count('IN_PROGRESS'),
    done,
    progress: counted === 0 ? 0 : Math.round((done / counted) * 100),
  }
}
