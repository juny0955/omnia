import { useResource } from '../api/useResource.ts'
import { api } from '../api/client.ts'
import { Dialog } from '../components/Dialog.tsx'
import { EnabledField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { AgentFields } from './AgentFields.tsx'
import type { Agent } from './types.ts'

type Props = { agent: Agent; onSaved: () => void; onClose: () => void }

export function EditAgentDialog({ agent, onSaved, onClose }: Props) {
  const machines = useResource<{ id: string; name: string }[]>('/api/admin/machines')
  if (!machines.data) return <Dialog title={`${agent.name} 수정`} onClose={onClose}><p>{machines.error || '불러오는 중…'}</p></Dialog>
  return (
    <FormDialog
      title={`${agent.name} 수정`}
      submitLabel="저장"
      onClose={onClose}
      onSubmit={async (form) => {
        await api(`/api/admin/agents/${agent.id}`, {
          method: 'PUT',
          body: {
            name: form.get('name'),
            description: form.get('description') || null,
            permissions: form.getAll('permissions'),
            status: form.has('enabled') ? 'ACTIVE' : 'DISABLED',
            machineId: form.get('machineId') || null,
          },
        })
        onSaved()
      }}
    >
      <AgentFields agent={agent} />
      <label className="field">소속 머신
        <select className="input" name="machineId" defaultValue={agent.machineId ?? ''}>
          <option value="">없음</option>
          {machines.data?.map(machine => <option key={machine.id} value={machine.id}>{machine.name}</option>)}
        </select>
      </label>
      {machines.error && <p className="error">{machines.error}</p>}
      <EnabledField defaultChecked={agent.status === 'ACTIVE'} />
    </FormDialog>
  )
}
