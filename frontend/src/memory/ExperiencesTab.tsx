import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import { CandidateDialog } from './CandidateDialog.tsx'
import { ExperienceItem } from './ExperienceItem.tsx'
import type { Experience } from './types.ts'

export function ExperiencesTab({ onCreated }: { onCreated: () => void }) {
  const experiences = useResource<Experience[]>('/api/admin/memory/experiences')
  const [checked, setChecked] = useState<string[]>([])
  const [creating, setCreating] = useState(false)

  return (
    <>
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
        empty={experiences.data?.length === 0}
        emptyText="경험이 없습니다."
      />
      <ul className="card-list">
        {experiences.data?.map((experience) => (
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
