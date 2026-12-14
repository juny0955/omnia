export type DocumentSummary = {
  id: string
  title: string
  summary: string
  tags: string[]
  version: number
  updatedAt: string
}

export type DocumentDetail = DocumentSummary & {
  body: string
  metadata: Record<string, unknown>
  links: { documentId: string; title: string; relation: string; direction: string }[]
}

export type DocumentChange = {
  operation: string
  processedAt: string
}

export type KnowledgeStats = { documents: number; tags: number; recentlyUpdated: number }

export type Tag = { name: string; documentCount: number }

export const formatDate = (value: string) =>
  new Date(value).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })
