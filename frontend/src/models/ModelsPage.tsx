import { Plus } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { FormDialog } from '../components/FormDialog.tsx'
import { PageHeader } from '../components/PageHeader.tsx'
import { TextField } from '../components/fields.tsx'
import { ProviderCard } from './ProviderCard.tsx'
import type { Provider } from './types.ts'

const PATH = '/api/admin/llm/providers'

export function ModelsPage() {
  const providers = useResource<Provider[]>(PATH)
  const [adding, setAdding] = useState(false)

  return (
    <>
      <PageHeader title="Models">
        <button type="button" className="button button-primary" onClick={() => setAdding(true)}>
          <Plus size={14} aria-hidden />
          프로바이더 추가
        </button>
      </PageHeader>

      {providers.loading && <p className="note">불러오는 중…</p>}
      {providers.error && (
        <p className="error" role="alert">
          {providers.error}
        </p>
      )}
      {providers.data?.length === 0 && <p className="note">등록된 프로바이더가 없습니다.</p>}
      <div className="card-grid">
        {providers.data?.map((provider) => (
          <ProviderCard key={provider.id} provider={provider} onChange={providers.reload} />
        ))}
      </div>

      {adding && (
        <FormDialog
          title="프로바이더 추가"
          submitLabel="추가"
          onClose={() => setAdding(false)}
          onSubmit={async (form) => {
            await api(PATH, {
              method: 'POST',
              body: {
                name: form.get('name'),
                apiType: 'OPENAI_COMPATIBLE',
                baseUrl: form.get('baseUrl'),
                apiKey: form.get('apiKey'),
              },
            })
            providers.reload()
          }}
        >
          <TextField label="이름" name="name" maxLength={100} required />
          <TextField label="Base URL (OpenAI 호환, 비우면 기본 주소)" name="baseUrl" type="url" maxLength={500} />
          <TextField label="API 키 (선택)" name="apiKey" type="password" autoComplete="new-password" />
          <p className="note">로컬 LLM처럼 키가 필요 없으면 비워 둡니다</p>
        </FormDialog>
      )}
    </>
  )
}
