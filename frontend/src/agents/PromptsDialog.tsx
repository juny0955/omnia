import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import type { Agent } from './types.ts'

export function PromptsDialog({ agent, onClose }: { agent: Agent; onClose: () => void }) {
  const prompts = useResource<{ id: string; name: string; version: number }[]>(
    `/api/admin/agents/${agent.id}/prompts`,
  )

  return (
    <Dialog title={`${agent.name} 프롬프트`} onClose={onClose}>
      {prompts.loading && <p>불러오는 중…</p>}
      {prompts.error && (
        <p className="error" role="alert">
          {prompts.error}
        </p>
      )}
      {prompts.data?.length === 0 && <p>접근이 허용된 프롬프트가 없습니다. Registry에서 허용할 수 있습니다.</p>}
      {prompts.data?.map((prompt) => (
        <p key={prompt.id} className="mono">
          {prompt.name} v{prompt.version}
        </p>
      ))}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
