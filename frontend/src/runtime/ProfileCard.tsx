import { Pencil, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { EnabledField, StatusBadge, TextField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { ProfileForm } from './ProfileForm.tsx'
import type { Option, Options, Profile, Schedule } from './types.ts'

type Editing =
  | { type: 'profile' | 'deleteProfile' }
  | { type: 'schedule'; schedule?: Schedule }
  | { type: 'deleteSchedule'; schedule: Schedule }

type Props = { profile: Profile; options: Options; onChange: () => void }

const labelOf = (options: Option[], id: string) => options.find((option) => option.id === id)?.label ?? '삭제됨'

export function ProfileCard({ profile, options, onChange }: Props) {
  const profilePath = `/api/admin/runtime/profiles/${profile.id}`
  const schedules = useResource<Schedule[]>(`${profilePath}/triggers`)
  const [editing, setEditing] = useState<Editing | null>(null)
  const close = () => setEditing(null)

  return (
    <section className="card" aria-label={profile.name}>
      <header className="card-header">
        <div className="card-title">
          <h2>{profile.name}</h2>
          <StatusBadge enabled={profile.enabled} />
          <p>
            에이전트 {labelOf(options.agents, profile.agentId)} · 모델 {labelOf(options.models, profile.llmModelId)} ·
            프롬프트 {labelOf(options.prompts, profile.promptAssetId)}
          </p>
          <p>
            실행당 {profile.maxItemsPerRun}건 · 건당 {profile.itemTimeoutSeconds}초
          </p>
        </div>
        <div className="actions">
          <button type="button" className="button button-secondary" onClick={() => setEditing({ type: 'profile' })}>
            <Pencil size={14} aria-hidden />
            수정
          </button>
          <button
            type="button"
            className="icon-button"
            aria-label="프로필 삭제"
            onClick={() => setEditing({ type: 'deleteProfile' })}
          >
            <Trash2 size={16} aria-hidden />
          </button>
        </div>
      </header>

      {schedules.error && <p className="card-note error">{schedules.error}</p>}
      {schedules.data?.length === 0 && <p className="card-note">등록된 스케줄이 없습니다.</p>}
      {!!schedules.data?.length && (
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>스케줄 (cron)</th>
                <th>시간대</th>
                <th>상태</th>
                <th aria-label="작업" />
              </tr>
            </thead>
            <tbody>
              {schedules.data.map((schedule) => (
                <tr key={schedule.id}>
                  <td className="mono">{schedule.cron}</td>
                  <td>{schedule.zone}</td>
                  <td>
                    <StatusBadge enabled={schedule.enabled} />
                  </td>
                  <td className="row-actions">
                    <div className="actions">
                      <button
                        type="button"
                        className="icon-button"
                        aria-label={`${schedule.cron} 수정`}
                        onClick={() => setEditing({ type: 'schedule', schedule })}
                      >
                        <Pencil size={16} aria-hidden />
                      </button>
                      <button
                        type="button"
                        className="icon-button"
                        aria-label={`${schedule.cron} 삭제`}
                        onClick={() => setEditing({ type: 'deleteSchedule', schedule })}
                      >
                        <Trash2 size={16} aria-hidden />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <footer className="card-footer">
        <button type="button" className="button button-secondary" onClick={() => setEditing({ type: 'schedule' })}>
          <Plus size={14} aria-hidden />
          스케줄 추가
        </button>
      </footer>

      {editing?.type === 'profile' && (
        <ProfileForm profile={profile} options={options} onSaved={onChange} onClose={close} />
      )}
      {editing?.type === 'deleteProfile' && (
        <ConfirmDialog
          title="프로필 삭제"
          message={`${profile.name} 프로필과 스케줄을 삭제합니다.`}
          confirmLabel="삭제"
          onClose={close}
          onConfirm={async () => {
            await api(profilePath, { method: 'DELETE' })
            onChange()
          }}
        />
      )}
      {editing?.type === 'schedule' && (
        <FormDialog
          title={editing.schedule ? '스케줄 수정' : '스케줄 추가'}
          submitLabel={editing.schedule ? '저장' : '추가'}
          onClose={close}
          onSubmit={async (form) => {
            const id = editing.schedule?.id
            await api(id ? `/api/admin/runtime/triggers/${id}` : `${profilePath}/triggers`, {
              method: id ? 'PUT' : 'POST',
              body: { cron: form.get('cron'), zone: form.get('zone'), enabled: form.has('enabled') },
            })
            schedules.reload()
          }}
        >
          <TextField
            label="cron (초 분 시 일 월 요일)"
            name="cron"
            placeholder="0 */10 * * * *"
            defaultValue={editing.schedule?.cron}
            maxLength={100}
            required
          />
          <TextField
            label="시간대"
            name="zone"
            defaultValue={editing.schedule?.zone ?? 'Asia/Seoul'}
            maxLength={50}
            required
          />
          <EnabledField defaultChecked={editing.schedule?.enabled ?? true} />
        </FormDialog>
      )}
      {editing?.type === 'deleteSchedule' && (
        <ConfirmDialog
          title="스케줄 삭제"
          message={`${editing.schedule.cron} 스케줄을 삭제합니다.`}
          confirmLabel="삭제"
          onClose={close}
          onConfirm={async () => {
            await api(`/api/admin/runtime/triggers/${editing.schedule.id}`, { method: 'DELETE' })
            schedules.reload()
          }}
        />
      )}
    </section>
  )
}
