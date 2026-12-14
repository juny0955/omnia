import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { BodyEditor } from './BodyEditor.tsx'
import { formBody, versionsPath, type Prompt, type PromptVersion } from './types.ts'

type Props = { prompt: Prompt; onPublished: () => void; onClose: () => void }

export function PublishDialog({ prompt, onPublished, onClose }: Props) {
  const latest = useResource<PromptVersion>(`${versionsPath(prompt.id)}/${prompt.version}`)
  const title = `${prompt.name} 새 버전`

  if (latest.loading) {
    return (
      <Dialog title={title} wide onClose={onClose}>
        <p>이전 본문을 불러오는 중…</p>
      </Dialog>
    )
  }

  return (
    <FormDialog
      title={title}
      submitLabel="발행"
      wide
      onClose={onClose}
      onSubmit={async (form) => {
        const result = await api<{ version: number; created: boolean }>(versionsPath(prompt.id), {
          method: 'POST',
          body: { body: formBody(form) },
        })
        if (!result.created) throw new Error(`최신 버전(v${result.version})과 본문이 같아 발행하지 않았습니다.`)
        onPublished()
      }}
    >
      {latest.error && <p>이전 본문을 불러오지 못했습니다. 전체 본문을 입력하세요.</p>}
      <BodyEditor defaultValue={latest.data?.body} />
    </FormDialog>
  )
}
