import { useEffect, useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { TextAreaField } from '../components/fields.tsx'

const DOMAINS = ['KNOWLEDGE'] as const
type Instruction = { domain: string; version: number | null; body: string; usesDefault: boolean }

export function Instructions({ onDirty }: { onDirty: (dirty: boolean) => void }) {
  const [domain, setDomain] = useState<(typeof DOMAINS)[number]>(DOMAINS[0])
  const resource = useResource<Instruction>(`/api/admin/curation/instructions/${domain}`)
  return <>
    <p className="note">역할과 출력 형식은 시스템에 고정되어 있으며 여기서는 정리 기준만 수정합니다.</p>
    {DOMAINS.length > 1 && <select className="input" aria-label="도메인" value={domain} onChange={(e) => setDomain(e.target.value as (typeof DOMAINS)[number])}>{DOMAINS.map((d) => <option key={d}>{d}</option>)}</select>}
    <h2>{domain}</h2>
    {resource.loading && <p className="note">불러오는 중…</p>}
    {resource.error && <p className="error" role="alert">{resource.error}</p>}
    {resource.data && <Editor key={domain} initial={resource.data} onDirty={onDirty} />}
  </>
}

function Editor({ initial, onDirty }: { initial: Instruction; onDirty: (dirty: boolean) => void }) {
  const [current, setCurrent] = useState(initial)
  const [body, setBody] = useState(initial.body)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [restore, setRestore] = useState(false)
  const dirty = body !== current.body
  useEffect(() => { onDirty(dirty); return () => onDirty(false) }, [dirty, onDirty])
  useEffect(() => {
    if (!dirty) return
    const before = (e: BeforeUnloadEvent) => { e.preventDefault() }
    const click = (e: MouseEvent) => {
      const link = (e.target as Element).closest('a[href]')
      if (link && !window.confirm('저장하지 않은 수정이 있습니다. 이동하시겠습니까?')) { e.preventDefault(); e.stopPropagation() }
    }
    window.addEventListener('beforeunload', before)
    document.addEventListener('click', click, true)
    return () => { window.removeEventListener('beforeunload', before); document.removeEventListener('click', click, true) }
  }, [dirty])
  function apply(value: Instruction) { setCurrent(value); setBody(value.body) }
  async function save() {
    setPending(true); setError('')
    try { apply(await api<Instruction>(`/api/admin/curation/instructions/${current.domain}`, { method: 'PUT', body: { body } })) } catch (e) { setError((e as Error).message) } finally { setPending(false) }
  }
  return <>
    <p className="note">버전: {current.version ?? '기본값'} · {current.usesDefault ? '기본값 사용 중' : '사용자 지침 사용 중'}</p>
    <TextAreaField label="지침 본문" value={body} onChange={(e) => setBody(e.target.value)} />
    {error && <p className="error" role="alert">{error}</p>}
    <div className="actions"><button className="button button-primary" disabled={!dirty || pending} onClick={save}>저장</button><button className="button button-secondary" onClick={() => setRestore(true)}>기본값으로 복원</button></div>
    {restore && <ConfirmDialog title="기본 지침 복원" message={dirty ? '저장하지 않은 수정이 사라집니다. 기본 지침으로 복원하시겠습니까?' : '기본 지침으로 복원하시겠습니까?'} confirmLabel="복원" onClose={() => setRestore(false)} onConfirm={async () => apply(await api<Instruction>(`/api/admin/curation/instructions/${current.domain}/restore`, { method: 'POST' }))} />}
  </>
}
