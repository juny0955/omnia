import { Plus, Upload, Users } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { TextAreaField, TextField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import { AccessDialog } from './AccessDialog.tsx'
import type { Prompt } from './types.ts'

const PATH = '/api/admin/prompts'
const BODY_MAX = 50_000

type Editing = { type: 'register' } | { type: 'publish' | 'access'; prompt: Prompt }

export function RegistryPage() {
  const prompts = useResource<Prompt[]>(PATH)
  const [editing, setEditing] = useState<Editing | null>(null)
  const close = () => setEditing(null)

  return (
    <>
      <PageHeader title="Registry">
        <button type="button" className="button button-primary" onClick={() => setEditing({ type: 'register' })}>
          <Plus size={14} aria-hidden />
          프롬프트 추가
        </button>
      </PageHeader>

      {prompts.loading && <p className="note">불러오는 중…</p>}
      {prompts.error && (
        <p className="error" role="alert">
          {prompts.error}
        </p>
      )}
      {prompts.data?.length === 0 && <p className="note">등록된 프롬프트가 없습니다.</p>}
      {!!prompts.data?.length && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>이름</th>
                <th>설명</th>
                <th>버전</th>
                <th aria-label="작업" />
              </tr>
            </thead>
            <tbody>
              {prompts.data.map((prompt) => (
                <tr key={prompt.id}>
                  <td className="mono">{prompt.name}</td>
                  <td className="cell-wrap">{prompt.description}</td>
                  <td>v{prompt.version}</td>
                  <td className="row-actions">
                    <div className="actions">
                      <button
                        type="button"
                        className="button button-secondary"
                        onClick={() => setEditing({ type: 'publish', prompt })}
                      >
                        <Upload size={14} aria-hidden />새 버전
                      </button>
                      <button
                        type="button"
                        className="button button-secondary"
                        onClick={() => setEditing({ type: 'access', prompt })}
                      >
                        <Users size={14} aria-hidden />
                        접근
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {editing?.type === 'register' && (
        <FormDialog
          title="프롬프트 추가"
          submitLabel="추가"
          wide
          onClose={close}
          onSubmit={async (form) => {
            await api(PATH, {
              method: 'POST',
              body: { name: form.get('name'), description: form.get('description'), body: form.get('body') },
            })
            prompts.reload()
          }}
        >
          <TextField
            label="이름 (소문자·숫자·하이픈)"
            name="name"
            pattern="[a-z0-9]+(\-[a-z0-9]+)*"
            maxLength={100}
            required
          />
          <TextField label="설명" name="description" maxLength={500} />
          <TextAreaField label="본문" name="body" maxLength={BODY_MAX} required />
        </FormDialog>
      )}
      {editing?.type === 'publish' && (
        <FormDialog
          title={`${editing.prompt.name} 새 버전`}
          submitLabel="발행"
          wide
          onClose={close}
          onSubmit={async (form) => {
            const result = await api<{ version: number; created: boolean }>(`${PATH}/${editing.prompt.id}/versions`, {
              method: 'POST',
              body: { body: form.get('body') },
            })
            if (!result.created) throw new Error(`최신 버전(v${result.version})과 본문이 같아 발행하지 않았습니다.`)
            prompts.reload()
          }}
        >
          <p>이전 본문은 불러올 수 없습니다. 전체 본문을 입력하세요.</p>
          <TextAreaField label="본문" name="body" maxLength={BODY_MAX} required />
        </FormDialog>
      )}
      {editing?.type === 'access' && <AccessDialog prompt={editing.prompt} onClose={close} />}
    </>
  )
}
