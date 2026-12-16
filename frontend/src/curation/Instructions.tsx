import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { InstructionEditor } from './InstructionEditor.tsx'
import type { Instruction } from './types.ts'

const DOMAINS = ['KNOWLEDGE', 'PROJECT'] as const

type Props = { confirmLeave: () => boolean; onDirty: (dirty: boolean) => void }

export function Instructions({ confirmLeave, onDirty }: Props) {
  const [domain, setDomain] = useState<(typeof DOMAINS)[number]>(DOMAINS[0])
  const resource = useResource<Instruction>(`/api/admin/curation/instructions/${domain}`)
  return (
    <>
      <p className="note">역할과 출력 형식은 시스템에 고정되어 있으며 여기서는 정리 기준만 수정합니다.</p>
      <select
        className="input curation-domain"
        aria-label="도메인"
        value={domain}
        onChange={(e) => {
          if (confirmLeave()) setDomain(e.target.value as (typeof DOMAINS)[number])
        }}
      >
        {DOMAINS.map((d) => (
          <option key={d}>{d}</option>
        ))}
      </select>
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
