import { api } from '../api/client.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import type { Model } from './types.ts'

type Props = { model: Model; onDeleted: () => void; onClose: () => void }

export function DeleteModelDialog({ model, onDeleted, onClose }: Props) {
  return (
    <ConfirmDialog
      title="모델 삭제"
      message={`${model.modelIdentifier} 모델을 삭제합니다.`}
      confirmLabel="삭제"
      onClose={onClose}
      onConfirm={async () => {
        await api(`/api/admin/llm/models/${model.id}`, { method: 'DELETE' })
        onDeleted()
      }}
    />
  )
}
