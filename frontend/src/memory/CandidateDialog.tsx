import { api } from '../api/client.ts'
import { FormDialog } from '../components/FormDialog.tsx'
import { MemoryFields, readDraft } from './MemoryFields.tsx'

type Props = { experienceIds: string[]; onCreated: () => void; onClose: () => void }

export function CandidateDialog({ experienceIds, onCreated, onClose }: Props) {
  return (
    <FormDialog
      title="메모리 후보 만들기"
      submitLabel="만들기"
      onClose={onClose}
      onSubmit={async (form) => {
        await api('/api/admin/memory', { method: 'POST', body: { draft: readDraft(form), experienceIds } })
        onCreated()
      }}
    >
      <p className="note">선택한 경험 {experienceIds.length}개를 근거로 후보를 만듭니다.</p>
      <MemoryFields />
    </FormDialog>
  )
}
