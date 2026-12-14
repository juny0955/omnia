import { useResource } from '../api/useResource.ts'
import { api } from '../api/client.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { Dialog } from '../components/Dialog.tsx'
import type { Profile } from '../runtime/types.ts'
import type { Model } from './types.ts'

type Props = { model: Model; onDeleted: () => void; onClose: () => void }

export function DeleteModelDialog({ model, onDeleted, onClose }: Props) {
  const profiles = useResource<Profile[]>('/api/admin/runtime/profiles')
  const title = '모델 삭제'

  if (profiles.loading) {
    return (
      <Dialog title={title} onClose={onClose}>
        <p>사용 중인 프로필을 확인하는 중…</p>
      </Dialog>
    )
  }

  const users = profiles.data?.filter((profile) => profile.llmModelId === model.id).map((profile) => profile.name)
  const warning = !users
    ? ' 이 모델을 쓰는 프로필이 있는지 확인하지 못했습니다.'
    : users.length
      ? ` 이 모델을 쓰는 프로필이 있습니다: ${users.join(', ')}. 삭제하면 해당 프로필은 실행할 수 없습니다.`
      : ''

  return (
    <ConfirmDialog
      title={title}
      message={`${model.modelIdentifier} 모델을 삭제합니다.${warning}`}
      confirmLabel="삭제"
      onClose={onClose}
      onConfirm={async () => {
        await api(`/api/admin/llm/models/${model.id}`, { method: 'DELETE' })
        onDeleted()
      }}
    />
  )
}
