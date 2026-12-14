import { KeyRound, Pencil, Plus, Trash2 } from 'lucide-react'
import { useState } from 'react'
import { api } from '../api/client.ts'
import { useResource } from '../api/useResource.ts'
import { ConfirmDialog } from '../components/ConfirmDialog.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import { EnabledField, StatusBadge, TextField } from '../components/fields.tsx'
import type { Model, Provider } from './types.ts'

type Editing =
  | { type: 'provider' | 'apiKey' | 'deleteProvider' | 'addModel' }
  | { type: 'model' | 'deleteModel'; model: Model }

export function ProviderCard({ provider, onChange }: { provider: Provider; onChange: () => void }) {
  const providerPath = `/api/admin/llm/providers/${provider.id}`
  const models = useResource<Model[]>(`${providerPath}/models`)
  const [editing, setEditing] = useState<Editing | null>(null)
  const close = () => setEditing(null)

  return (
    <section className="card" aria-label={provider.name}>
      <header className="card-header">
        <div className="card-title">
          <h2>{provider.name}</h2>
          <StatusBadge enabled={provider.enabled} />
          <p>
            {provider.baseUrl ?? '기본 주소'} · 키 {provider.maskedApiKey}
          </p>
        </div>
        <div className="actions">
          <button type="button" className="button button-secondary" onClick={() => setEditing({ type: 'provider' })}>
            <Pencil size={14} aria-hidden />
            수정
          </button>
          <button type="button" className="button button-secondary" onClick={() => setEditing({ type: 'apiKey' })}>
            <KeyRound size={14} aria-hidden />
            키 교체
          </button>
          <button
            type="button"
            className="icon-button"
            aria-label="프로바이더 삭제"
            onClick={() => setEditing({ type: 'deleteProvider' })}
          >
            <Trash2 size={16} aria-hidden />
          </button>
        </div>
      </header>

      {models.error && <p className="card-note error">{models.error}</p>}
      {models.data?.length === 0 && <p className="card-note">등록된 모델이 없습니다.</p>}
      {!!models.data?.length && (
        <div className="table-scroll">
          <table>
            <thead>
              <tr>
                <th>모델</th>
                <th>상태</th>
                <th aria-label="작업" />
              </tr>
            </thead>
            <tbody>
              {models.data.map((model) => (
                <tr key={model.id}>
                  <td className="mono">{model.modelIdentifier}</td>
                  <td>
                    <StatusBadge enabled={model.enabled} />
                  </td>
                  <td className="row-actions">
                    <button
                      type="button"
                      className="icon-button"
                      aria-label={`${model.modelIdentifier} 수정`}
                      onClick={() => setEditing({ type: 'model', model })}
                    >
                      <Pencil size={16} aria-hidden />
                    </button>
                    <button
                      type="button"
                      className="icon-button"
                      aria-label={`${model.modelIdentifier} 삭제`}
                      onClick={() => setEditing({ type: 'deleteModel', model })}
                    >
                      <Trash2 size={16} aria-hidden />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <footer className="card-footer">
        <button type="button" className="button button-secondary" onClick={() => setEditing({ type: 'addModel' })}>
          <Plus size={14} aria-hidden />
          모델 추가
        </button>
      </footer>

      {editing?.type === 'provider' && (
        <FormDialog
          title="프로바이더 수정"
          submitLabel="저장"
          onClose={close}
          onSubmit={async (form) => {
            await api(providerPath, {
              method: 'PUT',
              body: { name: form.get('name'), baseUrl: form.get('baseUrl'), enabled: form.has('enabled') },
            })
            onChange()
          }}
        >
          <TextField label="이름" name="name" defaultValue={provider.name} maxLength={100} required />
          <TextField
            label="Base URL (비우면 기본 주소)"
            name="baseUrl"
            type="url"
            defaultValue={provider.baseUrl ?? ''}
            maxLength={500}
          />
          <EnabledField defaultChecked={provider.enabled} />
        </FormDialog>
      )}
      {editing?.type === 'apiKey' && (
        <FormDialog
          title="API 키 교체"
          submitLabel="교체"
          onClose={close}
          onSubmit={async (form) => {
            await api(`${providerPath}/api-key`, { method: 'PUT', body: { apiKey: form.get('apiKey') } })
            onChange()
          }}
        >
          <TextField label="새 API 키" name="apiKey" type="password" autoComplete="new-password" required />
        </FormDialog>
      )}
      {editing?.type === 'deleteProvider' && (
        <ConfirmDialog
          title="프로바이더 삭제"
          message={`${provider.name} 프로바이더를 삭제합니다. 모델이 남아 있으면 삭제할 수 없습니다.`}
          confirmLabel="삭제"
          onClose={close}
          onConfirm={async () => {
            await api(providerPath, { method: 'DELETE' })
            onChange()
          }}
        />
      )}
      {editing?.type === 'addModel' && (
        <FormDialog
          title="모델 추가"
          submitLabel="추가"
          onClose={close}
          onSubmit={async (form) => {
            await api(`${providerPath}/models`, {
              method: 'POST',
              body: { modelIdentifier: form.get('modelIdentifier') },
            })
            models.reload()
          }}
        >
          <TextField label="모델 식별자" name="modelIdentifier" maxLength={200} required />
        </FormDialog>
      )}
      {editing?.type === 'model' && (
        <FormDialog
          title="모델 수정"
          submitLabel="저장"
          onClose={close}
          onSubmit={async (form) => {
            await api(`/api/admin/llm/models/${editing.model.id}`, {
              method: 'PUT',
              body: { modelIdentifier: form.get('modelIdentifier'), enabled: form.has('enabled') },
            })
            models.reload()
          }}
        >
          <TextField
            label="모델 식별자"
            name="modelIdentifier"
            defaultValue={editing.model.modelIdentifier}
            maxLength={200}
            required
          />
          <EnabledField defaultChecked={editing.model.enabled} />
        </FormDialog>
      )}
      {editing?.type === 'deleteModel' && (
        <ConfirmDialog
          title="모델 삭제"
          message={`${editing.model.modelIdentifier} 모델을 삭제합니다.`}
          confirmLabel="삭제"
          onClose={close}
          onConfirm={async () => {
            await api(`/api/admin/llm/models/${editing.model.id}`, { method: 'DELETE' })
            models.reload()
          }}
        />
      )}
    </section>
  )
}
