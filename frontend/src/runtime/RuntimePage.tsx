import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { PageHeader } from '../components/PageHeader.tsx'
import { ProfileCard } from './ProfileCard.tsx'
import { ProfileForm } from './ProfileForm.tsx'
import type { Profile } from './types.ts'
import { useOptions } from './useOptions.ts'

export function RuntimePage() {
  const profiles = useResource<Profile[]>('/api/admin/runtime/profiles')
  const { options, error: optionsError } = useOptions()
  const [adding, setAdding] = useState(false)
  const error = profiles.error || optionsError

  return (
    <>
      <PageHeader title="Runtime">
        <button type="button" className="button button-primary" disabled={!options} onClick={() => setAdding(true)}>
          <Plus size={14} aria-hidden />
          프로필 추가
        </button>
      </PageHeader>

      {!error && (!profiles.data || !options) && <p className="note">불러오는 중…</p>}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {profiles.data?.length === 0 && <p className="note">등록된 프로필이 없습니다.</p>}
      <div className="card-grid">
        {options &&
          profiles.data?.map((profile) => (
            <ProfileCard key={profile.id} profile={profile} options={options} onChange={profiles.reload} />
          ))}
      </div>

      {adding && options && (
        <ProfileForm options={options} onSaved={profiles.reload} onClose={() => setAdding(false)} />
      )}
    </>
  )
}
