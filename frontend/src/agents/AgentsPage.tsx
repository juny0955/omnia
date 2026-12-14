import { FileText, KeyRound, Pencil, Plus } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { StatusBadge } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import { AgentFields } from './AgentFields.tsx'
import { EditAgentDialog } from './EditAgentDialog.tsx'
import { PromptsDialog } from './PromptsDialog.tsx'
import { TokensDialog } from './TokensDialog.tsx'
import type { Agent } from './types.ts'

const PATH = '/api/admin/agents'

type Editing = { type: 'create' } | { type: 'edit' | 'tokens' | 'prompts'; agent: Agent }

export function AgentsPage() {
  const agents = useResource<Agent[]>(PATH)
  const [editing, setEditing] = useState<Editing | null>(null)
  const close = () => setEditing(null)

  return (
    <>
      <PageHeader title="Agents">
        <button type="button" className="button button-primary" onClick={() => setEditing({ type: 'create' })}>
          <Plus size={14} aria-hidden />
          에이전트 추가
        </button>
      </PageHeader>

      {agents.loading && <p className="note">불러오는 중…</p>}
      {agents.error && (
        <p className="error" role="alert">
          {agents.error}
        </p>
      )}
      {agents.data?.length === 0 && <p className="note">등록된 에이전트가 없습니다.</p>}
      {!!agents.data?.length && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>이름</th>
                <th>유형</th>
                <th>상태</th>
                <th>권한</th>
                <th aria-label="작업" />
              </tr>
            </thead>
            <tbody>
              {agents.data.map((agent) => (
                <tr key={agent.id}>
                  <td className="cell-wrap">
                    <span className="mono">{agent.name}</span>
                    {agent.description && <small>{agent.description}</small>}
                  </td>
                  <td>{agent.type === 'INTERNAL' ? '내부' : '외부'}</td>
                  <td>
                    <StatusBadge enabled={agent.status === 'ACTIVE'} />
                  </td>
                  <td className="mono">{agent.permissions.join(', ') || '없음'}</td>
                  <td className="row-actions">
                    <div className="actions">
                      <button
                        type="button"
                        className="button button-secondary"
                        onClick={() => setEditing({ type: 'edit', agent })}
                      >
                        <Pencil size={14} aria-hidden />
                        수정
                      </button>
                      {agent.type === 'EXTERNAL' && (
                        <button
                          type="button"
                          className="button button-secondary"
                          onClick={() => setEditing({ type: 'tokens', agent })}
                        >
                          <KeyRound size={14} aria-hidden />
                          토큰
                        </button>
                      )}
                      <button
                        type="button"
                        className="button button-secondary"
                        onClick={() => setEditing({ type: 'prompts', agent })}
                      >
                        <FileText size={14} aria-hidden />
                        프롬프트
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {editing?.type === 'create' && (
        <FormDialog
          title="에이전트 추가"
          submitLabel="추가"
          onClose={close}
          onSubmit={async (form) => {
            await api(PATH, {
              method: 'POST',
              body: {
                name: form.get('name'),
                description: form.get('description') || null,
                type: form.get('type'),
                permissions: form.getAll('permissions'),
              },
            })
            agents.reload()
          }}
        >
          <AgentFields />
          <label className="field">
            유형
            <select className="input" name="type">
              <option value="EXTERNAL">외부 (토큰으로 접속)</option>
              <option value="INTERNAL">내부 (Omnia 안에서 실행)</option>
            </select>
          </label>
        </FormDialog>
      )}
      {editing?.type === 'edit' && <EditAgentDialog agent={editing.agent} onSaved={agents.reload} onClose={close} />}
      {editing?.type === 'tokens' && <TokensDialog agent={editing.agent} onClose={close} />}
      {editing?.type === 'prompts' && <PromptsDialog agent={editing.agent} onClose={close} />}
    </>
  )
}
