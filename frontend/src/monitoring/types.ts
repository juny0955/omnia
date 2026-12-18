export type Telemetry = {
  from: string
  to: string
  total: number
  failed: number
  denied: number
  tools: { tool: string; calls: number; failed: number; denied: number; p50Ms: number | null; p95Ms: number | null; avgResponseBytes: number | null }[]
  agents: { agentId: string | null; agentName: string | null; calls: number; failed: number; denied: number }[]
  daily: { date: string; calls: number; failed: number; denied: number }[]
  search: { calls: number; empty: number }
}
