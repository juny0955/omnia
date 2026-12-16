import { useState } from 'react'
import { useResource } from '../api/useResource.ts'

const DOMAINS = ['KNOWLEDGE'] as const
import type { Instruction } from './types.ts'
import { InstructionEditor } from './InstructionEditor.tsx'

export function Instructions({ onDirty }: { onDirty: (dirty: boolean) => void }) {
  const [domain, setDomain] = useState<(typeof DOMAINS)[number]>(DOMAINS[0])
  const resource = useResource<Instruction>(`/api/admin/curation/instructions/${domain}`)
  return (
    <>
      <p className="note">역할과 출력 형식은 시스템에 고정되어 있으며 여기서는 정리 기준만 수정합니다.</p>
      {DOMAINS.length > 1 && (
        <select
          className="input"
          aria-label="도메인"
          value={domain}
          onChange={(e) => setDomain(e.target.value as (typeof DOMAINS)[number])}
        >
          {DOMAINS.map((d) => (
            <option key={d}>{d}</option>
          ))}
        </select>
      )}
      <h2>{domain}</h2>
      {resource.loading && <p className="note">불러오는 중…</p>}
      {resource.error && (
        <p className="error" role="alert">
          {resource.error}
        </p>
      )}
      {resource.data && <InstructionEditor key={domain} initial={resource.data} onDirty={onDirty} />}
    </>
  )
}
