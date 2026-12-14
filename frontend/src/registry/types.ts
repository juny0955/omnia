export type Prompt = {
  id: string
  name: string
  description: string | null
  version: number
}

export type PromptAccess = { agentId: string }

export type Agent = { id: string; name: string }
