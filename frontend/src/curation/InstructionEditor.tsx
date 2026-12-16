import { useEffect, useState } from 'react'
import { api } from '../api/client.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { TextAreaField } from '../components/fields.tsx'
import type { Instruction } from './types.ts'

export function InstructionEditor({
  initial,
  onDirty,
}: {
  initial: Instruction
  onDirty: (dirty: boolean) => void
}) {
  const [current, setCurrent] = useState(initial)
  const [body, setBody] = useState(initial.body)
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)
  const [restore, setRestore] = useState(false)
  const [saved, setSaved] = useState(false)
  const dirty = body !== current.body
  useEffect(() => {
    onDirty(dirty)
    return () => onDirty(false)
  }, [dirty, onDirty])
  useEffect(() => {
    if (!dirty) return
    const before = (e: BeforeUnloadEvent) => {
      e.preventDefault()
    }
    const click = (e: MouseEvent) => {
      const link = (e.target as Element).closest('a[href]')
      if (link && !window.confirm('저장하지 않은 수정이 있습니다. 이동하시겠습니까?')) {
        e.preventDefault()
        e.stopPropagation()
      }
    }
    window.addEventListener('beforeunload', before)
    document.addEventListener('click', click, true)
    return () => {
      window.removeEventListener('beforeunload', before)
      document.removeEventListener('click', click, true)
    }
  }, [dirty])
  function apply(value: Instruction) {
    setCurrent(value)
    setBody(value.body)
  }
  async function save() {
    setPending(true)
    setError('')
    setSaved(false)
    try {
      apply(
        await api<Instruction>(`/api/admin/curation/instructions/${current.domain}`, {
          method: 'PUT',
          body: { body },
        }),
      )
      setSaved(true)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setPending(false)
    }
  }
  return (
    <>
      <p className="note">
        버전: {current.version ?? '기본값'} · {current.usesDefault ? '기본값 사용 중' : '사용자 지침 사용 중'}
      </p>
      <TextAreaField
        label="지침 본문"
        value={body}
        onChange={(e) => {
          setBody(e.target.value)
          setSaved(false)
        }}
      />
      {saved && <p className="note" role="status">저장했습니다.</p>}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions curation-instruction-actions">
        <button className="button button-primary" disabled={!dirty || pending} onClick={save}>
          저장
        </button>
        <button className="button button-secondary" onClick={() => setRestore(true)}>
          기본값으로 복원
        </button>
      </div>
      {restore && (
        <ConfirmDialog
          title="기본 지침 복원"
          message={
            dirty
              ? '저장하지 않은 수정이 사라집니다. 기본 지침으로 복원하시겠습니까?'
              : '기본 지침으로 복원하시겠습니까?'
          }
          confirmLabel="복원"
          onClose={() => setRestore(false)}
          onConfirm={async () => {
            setSaved(false)
            apply(
              await api<Instruction>(`/api/admin/curation/instructions/${current.domain}/restore`, {
                method: 'POST',
              }),
            )
          }}
        />
      )}
    </>
  )
}
