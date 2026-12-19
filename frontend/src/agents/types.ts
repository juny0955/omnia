export type Agent = {
  id: string
  name: string
  description: string | null
  type: 'INTERNAL' | 'EXTERNAL'
  status: 'ACTIVE' | 'DISABLED'
  machineId: string | null
  permissions: string[]
}

export type IssuedToken = { credentialId: string; token: string; expiresAt: string | null }

export const PERMISSIONS = [
  'ingestion:submit',
  'knowledge:read',
  'curation:process',
  'decision:evaluate',
  'project:read',
  'project:task:write',
  'memory:read',
  'memory:observe',
  'memory:review',
]

export type TokenSummary = {
  credentialId: string
  createdAt: string
  expiresAt: string | null
  revokedAt: string | null
}
