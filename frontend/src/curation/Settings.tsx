import { useEffect, useState } from 'react'
import type { Agent } from '../agents/types.ts'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import type { Model, Provider } from '../models/types.ts'

import type { Setting, Option } from './types.ts'
import { SettingsForm } from './SettingsForm.tsx'
import { Tuning } from './Tuning.tsx'

export function Settings() {
  const setting = useResource<Setting>('/api/admin/curation/settings')
  const [options, setOptions] = useState<{ agents: Agent[]; models: Option[] }>()
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)
  useEffect(() => {
    Promise.all([api<Agent[]>('/api/admin/agents'), api<Provider[]>('/api/admin/llm/providers')])
      .then(async ([agents, providers]) => {
        const models = await Promise.all(
          providers.map(async (p) =>
            (await api<Model[]>(`/api/admin/llm/providers/${p.id}/models`)).map((m) => ({
              id: m.id,
              label: `${p.name} / ${m.modelIdentifier}${p.enabled && m.enabled ? '' : ' (중지)'}`,
            })),
          ),
        )
        setOptions({
          agents: agents.filter(
            (a) =>
              a.type === 'EXTERNAL' && a.status === 'ACTIVE' && a.permissions.includes('curation:process'),
          ),
          models: models.flat(),
        })
      })
      .catch((e: Error) => setError(e.message))
  }, [])
  return (
    <>
      {(error || setting.error) && (
        <p className="error" role="alert">
          {error || setting.error}
        </p>
      )}
      {!error && !setting.error && (!setting.data || !options) && <p className="note">불러오는 중…</p>}
      {saved && (
        <p className="note" role="status">
          저장했습니다.
        </p>
      )}
      {setting.data && options && (
        <SettingsForm
          key={setting.data.updatedAt}
          setting={setting.data}
          options={options}
          onSaved={() => {
            setSaved(true)
            setting.reload()
          }}
          onSubmitting={() => setSaved(false)}
        />
      )}
      <Tuning />
    </>
  )
}
