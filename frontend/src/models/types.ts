export type Provider = {
  id: string
  name: string
  apiType: 'OPENAI_COMPATIBLE'
  baseUrl: string | null
  maskedApiKey: string
  enabled: boolean
}

export type Model = {
  id: string
  providerId: string
  modelIdentifier: string
  enabled: boolean
}
