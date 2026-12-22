import { api } from '../api/client.ts'
import { FormDialog } from '../components/FormDialog.tsx'
import { MemoryFields, readDraft } from './MemoryFields.tsx'

type Props = { experienceIds: string[]; onCreated: (approved: boolean) => void; onClose: () => void }

export function CandidateDialog({ experienceIds, onCreated, onClose }: Props) {
  return (
    <FormDialog
      title="메모리 제안 만들기"
      submitLabel="만들기"
      onClose={onClose}
      onSubmit={async (form) => {
        const approve = form.has('approve')
        await api('/api/admin/memory', { method: 'POST', body: { draft: readDraft(form), experienceIds, approve } })
        onCreated(approve)
      }}
    >
      <p className="note">선택한 경험 {experienceIds.length}개를 근거로 제안을 만듭니다.</p>
      <MemoryFields />
      <label className="check">
        <input type="checkbox" name="approve" />
        즉시 승인 (끄면 제안 탭에서 검토)
      </label>
    </FormDialog>
  )
}
