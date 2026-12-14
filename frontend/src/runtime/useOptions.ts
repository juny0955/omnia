import { useEffect, useState } from 'react'
import type { Agent } from '../agents/types.ts'
import { api } from '../api/client.ts'
import type { Model, Provider } from '../models/types.ts'
import type { Prompt } from '../registry/types.ts'
import type { Options } from './types.ts'

async function loadOptions(): Promise<Options> {
  const [agents, providers, prompts] = await Promise.all([
    api<Agent[]>('/api/admin/agents'),
    api<Provider[]>('/api/admin/llm/providers'),
    api<Prompt[]>('/api/admin/prompts'),
  ])
  const models = await Promise.all(
    providers.map(async (provider) =>
      (await api<Model[]>(`/api/admin/llm/providers/${provider.id}/models`)).map((model) => ({
        id: model.id,
        label: `${provider.name} / ${model.modelIdentifier}${provider.enabled && model.enabled ? '' : ' (중지)'}`,
      })),
    ),
  )
  return {
    agents: agents.filter((a) => a.type === 'INTERNAL').map((a) => ({ id: a.id, label: a.name })),
    models: models.flat(),
    prompts: prompts.map((p) => ({ id: p.id, label: p.name })),
  }
}

export function useOptions() {
  const [options, setOptions] = useState<Options>()
  const [error, setError] = useState('')

  useEffect(() => {
    loadOptions().then(setOptions, (e: Error) => setError(e.message))
  }, [])

  return { options, error }
}
