import { useEffect, useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import type { Machine } from '../machines/MachinesPage.tsx'
import { targetLabels, typeLabels, type Asset } from './RegistryPage.tsx'

export function MachineAssetsDialog({ agent, onClose }: { agent: Machine; onClose: () => void }) {
  const assets = useResource<Asset[]>('/api/admin/assets')
  const [granted, setGranted] = useState<Set<string>>(new Set())
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [pending, setPending] = useState<string | null>(null)
  useEffect(() => {
    if (!assets.data) return
    let active = true
    Promise.all(assets.data.map(async asset => ({ id: asset.id, grants: await api<{ machineId: string }[]>(`/api/admin/assets/${asset.id}/access`) }))).then(results => {
      if (active) { setGranted(new Set(results.filter(r => r.grants.some(g => g.machineId === agent.id)).map(r => r.id))); setLoading(false) }
    }).catch((e: Error) => { if (active) { setError(e.message); setLoading(false) } })
    return () => { active = false }
  }, [assets.data, agent.id])
  async function toggle(asset: Asset) {
    setPending(asset.id); setError('')
    try { const has = granted.has(asset.id); await api(`/api/admin/assets/${asset.id}/access/${agent.id}`, { method: has ? 'DELETE' : 'PUT' }); setGranted(current => { const next = new Set(current); if (has) next.delete(asset.id); else next.add(asset.id); return next }) } catch (e) { setError((e as Error).message) } finally { setPending(null) }
  }
  return <Dialog title={`${agent.name} · 접근 허용 자산`} wide onClose={onClose}>
    {(loading && !assets.error) && <p className="note">불러오는 중…</p>}{(error || assets.error) && <p className="error" role="alert">{error || assets.error}</p>}
    {!loading && assets.data?.length === 0 && <p className="note">등록된 자산이 없습니다.</p>}
    {!loading && assets.data?.map(asset => <label className="field" key={asset.id}><span><input type="checkbox" checked={granted.has(asset.id)} disabled={pending !== null} onChange={() => toggle(asset)} /> {asset.name} · {typeLabels[asset.type] ?? asset.type} · {targetLabels[asset.target] ?? asset.target}</span></label>)}
    <div className="actions"><button className="button button-secondary" onClick={onClose}>닫기</button></div>
  </Dialog>
}
