import '../styles/platform.css'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { EnabledField, StatusBadge } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import { MachineAssetsDialog } from '../registry/MachineAssetsDialog.tsx'
import { AgentFields } from '../agents/AgentFields.tsx'
import { EditAgentDialog } from '../agents/EditAgentDialog.tsx'
import { PERMISSIONS, type Agent } from '../agents/types.ts'
import { TokensDialog } from './TokensDialog.tsx'

export type Machine = { id: string; name: string; description: string | null; status: 'ACTIVE' | 'DISABLED' }
const permissionNames: Record<string, string> = {
  'ingestion:submit': 'Inbox 제출 및 상태 조회',
  'knowledge:read': '지식 조회',
  'curation:process': '큐레이션 처리',
  'decision:evaluate': '판단 도구 사용',
  'project:read': '프로젝트 조회',
  'project:task:write': '프로젝트 작업 변경',
  'memory:read': '메모리 조회',
  'memory:observe': '경험 기록',
  'memory:review': '메모리 제안 검토',
}

type Editing =
  | { type: 'create-machine' }
  | { type: 'edit-machine' | 'assets' | 'machine-tokens'; machine: Machine }
  | { type: 'create-agent'; machineId?: string; defaultType?: 'INTERNAL' | 'EXTERNAL' }
  | { type: 'edit-agent' | 'agent-tokens'; agent: Agent }

export function MachinesPage() {
  const machines = useResource<Machine[]>('/api/admin/machines')
  const agents = useResource<Agent[]>('/api/admin/agents')
  const [editing, setEditing] = useState<Editing | null>(null)
  const [notice, setNotice] = useState('')
  const [expandedAgents, setExpandedAgents] = useState<Set<string>>(() => new Set())
  const close = () => setEditing(null)
  const machine = editing && 'machine' in editing ? editing.machine : undefined
  const agentRows = (list: Agent[]) => list.map(agent => (
    <div key={agent.id} className="machine-agent">
      <div className="machine-details">
        <strong className="mono">{agent.name}</strong> <StatusBadge enabled={agent.status === 'ACTIVE'} />
        {agent.description && <p>{agent.description}</p>}
        {agent.permissions.length ? (
          <>
            <button
              type="button"
              className="permission-toggle"
              aria-expanded={expandedAgents.has(agent.id)}
              aria-controls={`agent-permissions-${agent.id}`}
              aria-label={`${agent.name} ${expandedAgents.has(agent.id) ? '권한 숨기기' : `권한 ${agent.permissions.length}개 보기`}`}
              onClick={() => setExpandedAgents(previous => {
                const next = new Set(previous)
                if (next.has(agent.id)) next.delete(agent.id)
                else next.add(agent.id)
                return next
              })}
            >
              {expandedAgents.has(agent.id) ? '권한 숨기기' : `권한 ${agent.permissions.length}개 보기`}
            </button>
            <ul id={`agent-permissions-${agent.id}`} className="permission-list" hidden={!expandedAgents.has(agent.id)}>
              {[
                ...PERMISSIONS.filter(permission => agent.permissions.includes(permission)),
                ...agent.permissions.filter(permission => !PERMISSIONS.includes(permission)),
              ].map(permission => (
                <li key={permission}>
                  {Object.hasOwn(permissionNames, permission) ? <><span>{permissionNames[permission]}</span><small className="mono">{permission}</small></> : <span className="mono">{permission}</span>}
                </li>
              ))}
            </ul>
          </>
        ) : <p className="permission-empty">권한 없음</p>}
      </div>
      <div className="actions">
        {agent.type === 'EXTERNAL' && (
          <button className="button button-secondary" aria-label={`${agent.name} 토큰`} onClick={() => setEditing({ type: 'agent-tokens', agent })}>
            토큰
          </button>
        )}
        <button className="button button-secondary" aria-label={`${agent.name} 수정`} onClick={() => setEditing({ type: 'edit-agent', agent })}>
          수정
        </button>
      </div>
    </div>
  ))
  const external = agents.data?.filter(a => a.type === 'EXTERNAL') ?? []
  const unassigned = external.filter(a => !machines.data?.some(m => m.id === a.machineId))
  const internal = agents.data?.filter(a => a.type === 'INTERNAL') ?? []

  return (
    <div className="platform-page">
      <PageHeader title="Machines">
        <button className="button button-primary" onClick={() => setEditing({ type: 'create-machine' })}>머신 추가</button>
      </PageHeader>
      {notice && <p className="error" role="alert">{notice}</p>}
      {(machines.loading || agents.loading) && <p className="note">불러오는 중…</p>}
      {machines.error && <p className="error" role="alert">머신을 불러오지 못했습니다: {machines.error}</p>}
      {agents.error && <p className="error" role="alert">에이전트를 불러오지 못했습니다: {agents.error}</p>}
      {machines.data?.length === 0 && <p className="note">등록된 머신이 없습니다.</p>}
      {machines.data?.map(m => (
        <section className="machine-group" key={m.id}>
          <div className="machine-heading">
            <div className="machine-details">
              <div className="machine-title"><h2>{m.name}</h2><StatusBadge enabled={m.status === 'ACTIVE'} /></div>
              {m.description && <p>{m.description}</p>}
            </div>
            <div className="actions">
              <button className="button button-secondary" aria-label={`${m.name} 자산 접근`} onClick={() => setEditing({ type: 'assets', machine: m })}>자산 접근</button>
              <button className="button button-secondary" aria-label={`${m.name} 토큰`} onClick={() => setEditing({ type: 'machine-tokens', machine: m })}>토큰</button>
              <button className="button button-secondary" aria-label={`${m.name} 수정`} onClick={() => setEditing({ type: 'edit-machine', machine: m })}>수정</button>
            </div>
          </div>
          <div className="machine-members">
            {agents.data && agentRows(external.filter(a => a.machineId === m.id))}
            {agents.error && <p className="error">소속 에이전트를 불러오지 못했습니다.</p>}
            <button className="button button-secondary" aria-label={`${m.name} 에이전트 추가`} onClick={() => setEditing({ type: 'create-agent', machineId: m.id })}>
              + 에이전트 추가
            </button>
          </div>
        </section>
      ))}
      {agents.data && !machines.loading && (
        <section className="machine-group">
          <h2>{machines.error ? '외부 에이전트 (머신 확인 불가)' : '소속 없음'}</h2>
          {unassigned.length ? agentRows(unassigned) : <p className="note">에이전트가 없습니다.</p>}
          <button className="button button-secondary" onClick={() => setEditing({ type: 'create-agent' })}>에이전트 추가</button>
        </section>
      )}
      {agents.data && (
        <section className="machine-group">
          <h2>내부 에이전트</h2>
          {internal.length ? agentRows(internal) : <p className="note">에이전트가 없습니다.</p>}
          <button className="button button-secondary" onClick={() => setEditing({ type: 'create-agent', defaultType: 'INTERNAL' })}>에이전트 추가</button>
        </section>
      )}
      {(editing?.type === 'create-machine' || editing?.type === 'edit-machine') && (
        <FormDialog title={machine ? `${machine.name} 수정` : '머신 추가'} submitLabel="저장" onClose={close} onSubmit={async form => {
          await api(machine ? `/api/admin/machines/${machine.id}` : '/api/admin/machines', {
            method: machine ? 'PUT' : 'POST',
            body: { name: form.get('name'), description: form.get('description') || null, status: form.has('enabled') ? 'ACTIVE' : 'DISABLED' },
          })
          machines.reload()
        }}>
          <label className="field">이름<input className="input" name="name" required maxLength={100} defaultValue={machine?.name} /></label>
          <label className="field">설명<input className="input" name="description" defaultValue={machine?.description ?? ''} /></label>
          {machine && <EnabledField defaultChecked={machine.status === 'ACTIVE'} />}
        </FormDialog>
      )}
      {editing?.type === 'create-agent' && (
        <FormDialog title="에이전트 추가" submitLabel="추가" onClose={close} onSubmit={async form => {
          const body = { name: form.get('name'), description: form.get('description') || null, permissions: form.getAll('permissions') }
          const created = await api<{ id: string }>('/api/admin/agents', {
            method: 'POST',
            body: { ...body, type: editing.machineId ? 'EXTERNAL' : form.get('type') },
          })
          setNotice('')
          if (editing.machineId) {
            try {
              await api(`/api/admin/agents/${created.id}`, { method: 'PUT', body: { ...body, status: 'ACTIVE', machineId: editing.machineId } })
            } catch (e) {
              setNotice(`에이전트는 생성되었지만 소속 지정에 실패했습니다: ${(e as Error).message}. 수정 창에서 소속을 지정하세요.`)
            }
          }
          agents.reload()
        }}>
          <AgentFields />
          {!editing.machineId && (
            <label className="field">
              유형
              <select className="input" name="type" defaultValue={editing.defaultType ?? 'EXTERNAL'}>
                <option value="EXTERNAL">외부 (토큰으로 접속)</option>
                <option value="INTERNAL">내부 (Omnia 안에서 실행)</option>
              </select>
            </label>
          )}
        </FormDialog>
      )}
      {editing?.type === 'edit-agent' && <EditAgentDialog agent={editing.agent} onSaved={() => { setNotice(''); agents.reload() }} onClose={close} />}
      {editing?.type === 'assets' && <MachineAssetsDialog agent={editing.machine} onClose={close} />}
      {editing?.type === 'machine-tokens' && <TokensDialog agent={editing.machine} kind="machines" onClose={close} />}
      {editing?.type === 'agent-tokens' && <TokensDialog agent={editing.agent} kind="agents" onClose={close} />}
    </div>
  )
}
