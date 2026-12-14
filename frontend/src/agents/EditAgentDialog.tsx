import { api } from '../api/client.ts'
import { EnabledField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { AgentFields } from './AgentFields.tsx'
import type { Agent } from './types.ts'

type Props = { agent: Agent; onSaved: () => void; onClose: () => void }

export function EditAgentDialog({ agent, onSaved, onClose }: Props) {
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
          },
        })
        onSaved()
      }}
    >
      <AgentFields agent={agent} />
      <EnabledField defaultChecked={agent.status === 'ACTIVE'} />
    </FormDialog>
  )
}
