import { Plus } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { Dialog } from '../components/Dialog.tsx'
import { TokenDialog } from './TokenDialog.tsx'
import type { TokenSummary } from '../agents/types.ts'

const formatTime = (value: string) => new Date(value).toLocaleString('ko-KR')

function statusOf(token: TokenSummary) {
  if (token.revokedAt) return '폐기됨'
  if (token.expiresAt && Date.parse(token.expiresAt) <= Date.now()) return '만료'
  return '사용 중'
}

export function TokensDialog({ agent, kind, onClose }: { agent: { id: string; name: string }; kind: 'machines' | 'agents'; onClose: () => void }) {
  const tokens = useResource<TokenSummary[]>(`/api/admin/${kind}/${agent.id}/tokens`)
  const [issuing, setIssuing] = useState(false)
  const [revoking, setRevoking] = useState<TokenSummary | null>(null)

  if (issuing) {
    return (
      <TokenDialog
        agent={agent}
        kind={kind}
        onClose={() => {
          setIssuing(false)
          tokens.reload()
        }}
      />
    )
  }

  if (revoking) {
    return (
      <ConfirmDialog
        title="토큰 폐기"
        message={`${formatTime(revoking.createdAt)}에 발급한 토큰을 폐기합니다. 이 토큰을 쓰는 연결은 더 이상 인증되지 않습니다.`}
        confirmLabel="폐기"
        onClose={() => setRevoking(null)}
        onConfirm={async () => {
          await api(`/api/admin/${kind === 'machines' ? 'machines/tokens' : 'tokens'}/${revoking.credentialId}`, { method: 'DELETE' })
          tokens.reload()
        }}
      />
    )
  }

  return (
    <Dialog title={`${agent.name} 토큰`} wide onClose={onClose}>
      <p>{kind === 'machines' ? 'CLI 동기화용 토큰입니다.' : 'MCP 접속용 토큰입니다.'}</p>
      {tokens.loading && <p>불러오는 중…</p>}
      {tokens.error && (
        <p className="error" role="alert">
          {tokens.error}
        </p>
      )}
      {tokens.data?.length === 0 && <p>발급한 토큰이 없습니다.</p>}
      {!!tokens.data?.length && (
        <div className="table-wrap dialog-table">
          <table>
            <thead>
              <tr>
                <th>발급</th>
                <th>만료</th>
                <th>상태</th>
                <th aria-label="작업" />
              </tr>
            </thead>
            <tbody>
              {tokens.data.map((token) => {
                const status = statusOf(token)
                return (
                  <tr key={token.credentialId}>
                    <td>{formatTime(token.createdAt)}</td>
                    <td>{token.expiresAt ? formatTime(token.expiresAt) : '없음'}</td>
                    <td>
                      <span className={status === '사용 중' ? 'badge badge-on' : 'badge'}>{status}</span>
                    </td>
                    <td className="row-actions">
                      {status === '사용 중' && (
                        <button type="button" className="button button-danger" onClick={() => setRevoking(token)}>
                          폐기
                        </button>
                      )}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
        <button type="button" className="button button-primary" onClick={() => setIssuing(true)}>
          <Plus size={14} aria-hidden />새 토큰 발급
        </button>
      </div>
    </Dialog>
  )
}
