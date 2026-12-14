import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import type { Agent, Prompt, PromptAccess } from './types.ts'

export function AccessDialog({ prompt, onClose }: { prompt: Prompt; onClose: () => void }) {
  const accessPath = `/api/admin/prompts/${prompt.id}/access`
  const agents = useResource<Agent[]>('/api/admin/agents')
  const access = useResource<PromptAccess[]>(accessPath)
  const [pending, setPending] = useState('')
  const [error, setError] = useState('')
  const granted = new Set(access.data?.map((grant) => grant.agentId))

  async function toggle(agentId: string, allow: boolean) {
    setPending(agentId)
    setError('')
    try {
      await api(`${accessPath}/${agentId}`, { method: allow ? 'PUT' : 'DELETE' })
      access.reload()
    } catch (e) {
      setError((e as Error).message)
    }
    setPending('')
  }

  const message = error || agents.error || access.error

  return (
    <Dialog title={`${prompt.name} 접근 관리`} onClose={onClose}>
      {(agents.loading || access.loading) && <p>불러오는 중…</p>}
      {agents.data?.length === 0 && <p>등록된 에이전트가 없습니다.</p>}
      {agents.data && access.data && (
        <div className="check-list">
          {agents.data.map((agent) => (
            <label key={agent.id} className="check">
              <input
                type="checkbox"
                checked={granted.has(agent.id)}
                disabled={pending === agent.id}
                onChange={(event) => toggle(agent.id, event.target.checked)}
              />
              {agent.name}
            </label>
          ))}
        </div>
      )}
      {message && (
        <p className="error" role="alert">
          {message}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
