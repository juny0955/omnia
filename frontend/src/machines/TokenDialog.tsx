import { Copy } from 'lucide-react'
import { useRef, useState } from 'react'
import { api } from '../api/client.ts'
import { Dialog } from '../components/Dialog.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import type { IssuedToken } from '../agents/types.ts'

export function TokenDialog({ agent, kind, onClose }: { agent: { id: string; name: string }; kind: 'machines' | 'agents'; onClose: () => void }) {
  const [issued, setIssued] = useState<IssuedToken | null>(null)

  if (issued) return <IssuedDialog issued={issued} kind={kind} onClose={onClose} />

  return (
    <FormDialog
      title={`${agent.name} 토큰 발급`}
      submitLabel="발급"
      onClose={onClose}
      closeOnSubmit={false}
      onSubmit={async (form) => {
        const days = Number(form.get('days'))
        setIssued(
          await api<IssuedToken>(`/api/admin/${kind}/${agent.id}/tokens`, {
            method: 'POST',
            body: { expiresInSeconds: days ? days * 86_400 : null },
          }),
        )
      }}
    >
      <label className="field">
        만료
        <select className="input" name="days" defaultValue="90">
          <option value="30">30일</option>
          <option value="90">90일</option>
          <option value="365">1년</option>
          <option value="0">만료 없음</option>
        </select>
      </label>
    </FormDialog>
  )
}

function IssuedDialog({ issued, kind, onClose }: { issued: IssuedToken; kind: 'machines' | 'agents'; onClose: () => void }) {
  const input = useRef<HTMLInputElement>(null)
  const [copied, setCopied] = useState(false)
  const [revoked, setRevoked] = useState(false)
  const [error, setError] = useState('')

  async function copy() {
    input.current?.select()
    // HTTP로 접속하면 navigator.clipboard가 없다.
    const ok = navigator.clipboard
      ? await navigator.clipboard.writeText(issued.token).then(() => true, () => false)
      : document.execCommand('copy')
    setCopied(ok)
    if (!ok) setError('복사하지 못했습니다. 직접 선택해 복사하세요.')
  }

  async function revoke() {
    setError('')
    try {
      await api(`/api/admin/${kind === 'machines' ? 'machines/tokens' : 'tokens'}/${issued.credentialId}`, { method: 'DELETE' })
      setRevoked(true)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    // Esc로 닫으면 토큰을 다시 볼 수 없어 닫기 버튼만 받는다.
    <Dialog title="발급된 토큰" onClose={() => {}}>
      <p>{revoked ? '폐기한 토큰입니다.' : '이 토큰은 지금만 볼 수 있습니다.'}</p>
      <input
        ref={input}
        className="input mono"
        aria-label="토큰"
        readOnly
        value={issued.token}
        onFocus={(event) => event.target.select()}
      />
      <p>{issued.expiresAt ? `만료: ${new Date(issued.expiresAt).toLocaleString('ko-KR')}` : '만료 없음'}</p>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button button-danger" disabled={revoked} onClick={revoke}>
          {revoked ? '폐기됨' : '폐기'}
        </button>
        <button type="button" className="button button-secondary" disabled={revoked} onClick={copy}>
          <Copy size={14} aria-hidden />
          {copied ? '복사됨' : '복사'}
        </button>
        <button type="button" className="button button-primary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
