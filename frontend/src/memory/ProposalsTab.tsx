import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { useScopeKey } from './projects.tsx'
import { ProposalDialog } from './ProposalDialog.tsx'
import { PROPOSAL_ACTION_LABELS, SCOPE_LABELS, type Proposal } from './types.ts'

type Props = { selectedId: string | null; onSelect: (id: string | null) => void }

export function ProposalsTab({ selectedId, onSelect }: Props) {
  const scopeKey = useScopeKey()
  const proposals = useResource<Proposal[]>('/api/admin/memory/proposals')

  return (
    <>
      <ListStatus
        loading={proposals.loading}
        error={proposals.error}
        empty={proposals.data?.length === 0}
        emptyText="검토할 제안이 없습니다."
      />
      <ul className="card-list">
        {proposals.data?.map((proposal) => (
          <li key={proposal.id} className="inbox-item dense-row">
            <div className="inbox-row">
              <h3>{proposal.title}</h3>
              <span className="badge">{PROPOSAL_ACTION_LABELS[proposal.action] ?? proposal.action}</span>
            </div>
            <p className="preview">{proposal.reason}</p>
            <div className="inbox-row">
              <p>
                {SCOPE_LABELS[proposal.scope] ?? proposal.scope}
                {proposal.scopeKey && ` · ${scopeKey(proposal.scope, proposal.scopeKey)}`}
              </p>
              <button type="button" className="button button-secondary pill" onClick={() => onSelect(proposal.id)}>
                검토
              </button>
            </div>
          </li>
        ))}
      </ul>
      {selectedId && (
        <ProposalDialog
          id={selectedId}
          onDecided={proposals.reload}
          onClose={() => {
            onSelect(null)
            proposals.reload()
          }}
        />
      )}
    </>
  )
}
