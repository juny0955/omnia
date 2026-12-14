export type Profile = {
  id: string
  agentId: string
  name: string
  kind: string
  llmModelId: string
  promptAssetId: string
  maxItemsPerRun: number
  itemTimeoutSeconds: number
  enabled: boolean
}

export type Schedule = {
  id: string
  cron: string
  zone: string
  enabled: boolean
}

export type Option = { id: string; label: string }

export type Options = { agents: Option[]; models: Option[]; prompts: Option[] }
