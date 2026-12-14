import { RefreshCw } from 'lucide-react'
import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { PageHeader } from '../components/PageHeader.tsx'
import type { Profile } from '../runtime/types.ts'
import { formatDuration, formatTime, STATUS_LABELS } from './format.ts'
import { RunBadge } from './RunBadge.tsx'
import { RunDialog } from './RunDialog.tsx'
import type { Run } from './types.ts'

const PAGE_SIZE = 50

export function ExecutionsPage() {
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [selected, setSelected] = useState<string | null>(null)
  const query = new URLSearchParams({ limit: String(PAGE_SIZE), offset: String(page * PAGE_SIZE) })
  if (status) query.set('status', status)
  const runs = useResource<Run[]>(`/api/admin/runtime/runs?${query}`)
  const profiles = useResource<Profile[]>('/api/admin/runtime/profiles')
  const profileName = (id: string | null) => profiles.data?.find((p) => p.id === id)?.name ?? '-'

  return (
    <>
      <PageHeader title="Executions">
        <div className="actions">
          <select
            className="input"
            aria-label="상태"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value)
              setPage(0)
            }}
          >
            <option value="">모든 상태</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
          <button type="button" className="button button-secondary" onClick={runs.reload}>
            <RefreshCw size={14} aria-hidden />
            새로고침
          </button>
        </div>
      </PageHeader>

      {runs.loading && <p className="note">불러오는 중…</p>}
      {runs.error && (
        <p className="error" role="alert">
          {runs.error}
        </p>
      )}
      {runs.data?.length === 0 && <p className="note">실행 이력이 없습니다.</p>}
      {!!runs.data?.length && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>시작</th>
                <th>프로필</th>
                <th>상태</th>
                <th>트리거</th>
                <th>성공 / 실패</th>
                <th>토큰 (입력 / 출력)</th>
                <th>소요</th>
              </tr>
            </thead>
            <tbody>
              {runs.data.map((run) => (
                <tr key={run.id} className="clickable" onClick={() => setSelected(run.id)}>
                  <td>
                    <button type="button" className="link-button">
                      {formatTime(run.startedAt)}
                    </button>
                  </td>
                  <td>{profileName(run.profileId)}</td>
                  <td>
                    <RunBadge status={run.status} />
                  </td>
                  <td>{run.triggerType === 'SCHEDULE' ? '스케줄' : '수동'}</td>
                  <td>
                    {run.succeededItems} / {run.failedItems}
                  </td>
                  <td>
                    {run.inputTokens.toLocaleString()} / {run.outputTokens.toLocaleString()}
                  </td>
                  <td>{formatDuration(run)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {runs.data && (page > 0 || runs.data.length === PAGE_SIZE) && (
        <div className="actions pager">
          <button type="button" className="button button-secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>
            이전
          </button>
          <span>{page + 1}쪽</span>
          <button
            type="button"
            className="button button-secondary"
            disabled={runs.data.length < PAGE_SIZE}
            onClick={() => setPage(page + 1)}
          >
            다음
          </button>
        </div>
      )}

      {selected && <RunDialog runId={selected} onClose={() => setSelected(null)} />}
    </>
  )
}
