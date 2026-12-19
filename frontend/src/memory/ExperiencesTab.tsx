import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { CandidateDialog } from './CandidateDialog.tsx'
import { ExperienceItem } from './ExperienceItem.tsx'
import type { ListedExperience } from './types.ts'

export function ExperiencesTab({ onCreated }: { onCreated: () => void }) {
  const experiences = useResource<ListedExperience[]>('/api/admin/memory/experiences')
  const [filter, setFilter] = useState('UNPROCESSED')
  const [checked, setChecked] = useState<string[]>([])
  const [creating, setCreating] = useState(false)
  const visible = experiences.data?.filter(
    (experience) => filter === 'ALL' || experience.processed === (filter === 'PROCESSED'),
  )

  return (
    <>
      <div className="inbox-toolbar filter-toolbar">
        <select
          className="input pill"
          aria-label="처리 상태"
          value={filter}
          onChange={(event) => {
            setFilter(event.target.value)
            setChecked([])
          }}
        >
          <option value="UNPROCESSED">미처리</option>
          <option value="PROCESSED">처리됨</option>
          <option value="ALL">전체</option>
        </select>
      </div>
      <div className="actions">
        <button
          type="button"
          className="button button-primary"
          disabled={checked.length === 0}
          onClick={() => setCreating(true)}
        >
          후보 만들기 ({checked.length})
        </button>
      </div>
      <ListStatus
        loading={experiences.loading}
        error={experiences.error}
        empty={visible?.length === 0}
        emptyText="경험이 없습니다."
      />
      <ul className="card-list">
        {visible?.map((experience) => (
          <li key={experience.id}>
            <label className="check">
              <input
                type="checkbox"
                checked={checked.includes(experience.id)}
                onChange={(event) =>
                  setChecked(
                    event.target.checked ? [...checked, experience.id] : checked.filter((id) => id !== experience.id),
                  )
                }
              />
              <ExperienceItem experience={experience} />
            </label>
          </li>
        ))}
      </ul>
      {creating && (
        <CandidateDialog
          experienceIds={checked}
          onCreated={() => {
            setChecked([])
            onCreated()
          }}
          onClose={() => setCreating(false)}
        />
      )}
    </>
  )
}
