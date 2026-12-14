import { TextField } from '../components/fields.tsx'
import { PERMISSIONS, type Agent } from './types.ts'

export function AgentFields({ agent }: { agent?: Agent }) {
  return (
    <>
      <TextField label="이름" name="name" defaultValue={agent?.name} maxLength={100} required />
      <TextField label="설명" name="description" defaultValue={agent?.description ?? ''} />
      <fieldset className="check-list">
        <legend>권한</legend>
        {PERMISSIONS.map((permission) => (
          <label key={permission} className="check">
            <input
              type="checkbox"
              name="permissions"
              value={permission}
              defaultChecked={agent?.permissions.includes(permission)}
            />
            <span className="mono">{permission}</span>
          </label>
        ))}
      </fieldset>
    </>
  )
}
