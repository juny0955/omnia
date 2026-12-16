import '../styles/platform.css'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { EnabledField, StatusBadge } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import { MachineAssetsDialog } from '../registry/MachineAssetsDialog.tsx'
import { TokensDialog } from './TokensDialog.tsx'

export type Machine = { id: string; name: string; description: string | null; status: 'ACTIVE' | 'DISABLED' }
type Editing = { type: 'create' } | { type: 'edit' | 'assets' | 'tokens'; machine: Machine }
export function MachinesPage() {
  const machines = useResource<Machine[]>('/api/admin/machines')
  const [editing, setEditing] = useState<Editing | null>(null)
  const close = () => setEditing(null)
  const machine = editing && editing.type !== 'create' ? editing.machine : undefined
  return <div className="platform-page">
    <PageHeader title="Machines"><button className="button button-primary" onClick={() => setEditing({ type: 'create' })}>머신 추가</button></PageHeader>
    {machines.loading && <p className="note">불러오는 중…</p>}
    {machines.error && <p className="error">{machines.error}</p>}
    {machines.data?.length === 0 && <p className="note">등록된 머신이 없습니다.</p>}
    {!!machines.data?.length && <div className="table-wrap"><table><thead><tr><th>이름</th><th>상태</th><th aria-label="작업" /></tr></thead><tbody>
      {machines.data.map(m => <tr key={m.id}><td className="cell-wrap" data-label="이름">{m.name}{m.description && <small>{m.description}</small>}</td><td data-label="상태"><StatusBadge enabled={m.status === 'ACTIVE'} /></td><td className="row-actions"><div className="actions">
        <button className="button button-secondary" onClick={() => setEditing({ type: 'edit', machine: m })}>수정</button>
        <button className="button button-secondary" onClick={() => setEditing({ type: 'assets', machine: m })}>자산 접근</button>
        <button className="button button-secondary" onClick={() => setEditing({ type: 'tokens', machine: m })}>토큰</button>
      </div></td></tr>)}
    </tbody></table></div>}
    {(editing?.type === 'create' || editing?.type === 'edit') && <FormDialog title={machine ? `${machine.name} 수정` : '머신 추가'} submitLabel="저장" onClose={close} onSubmit={async form => {
      await api(machine ? `/api/admin/machines/${machine.id}` : '/api/admin/machines', { method: machine ? 'PUT' : 'POST', body: { name: form.get('name'), description: form.get('description') || null, status: form.has('enabled') ? 'ACTIVE' : 'DISABLED' } }); machines.reload()
    }}>
      <label className="field">이름<input className="input" name="name" required maxLength={100} defaultValue={machine?.name} /></label>
      <label className="field">설명<input className="input" name="description" defaultValue={machine?.description ?? ''} /></label>
      {machine && <EnabledField defaultChecked={machine.status === 'ACTIVE'} />}
    </FormDialog>}
    {editing?.type === 'assets' && <MachineAssetsDialog agent={editing.machine} onClose={close} />}
    {editing?.type === 'tokens' && <TokensDialog agent={editing.machine} onClose={close} />}
  </div>
}
