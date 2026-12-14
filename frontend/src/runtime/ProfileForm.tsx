import { api } from '../api/client.ts'
import { EnabledField, SelectField, TextField } from '../components/fields.tsx'
import { FormDialog } from '../components/FormDialog.tsx'
import type { Option, Options, Profile } from './types.ts'

const PATH = '/api/admin/runtime/profiles'

type Props = { profile?: Profile; options: Options; onSaved: () => void; onClose: () => void }

export function ProfileForm({ profile, options, onSaved, onClose }: Props) {
  return (
    <FormDialog
      title={profile ? '프로필 수정' : '프로필 추가'}
      submitLabel={profile ? '저장' : '추가'}
      onClose={onClose}
      onSubmit={async (form) => {
        const body = {
          agentId: profile ? undefined : form.get('agentId'),
          name: form.get('name'),
          kind: profile?.kind ?? 'CURATOR',
          llmModelId: form.get('llmModelId'),
          promptAssetId: form.get('promptAssetId'),
          maxItemsPerRun: Number(form.get('maxItemsPerRun')),
          itemTimeoutSeconds: Number(form.get('itemTimeoutSeconds')),
          enabled: form.has('enabled'),
        }
        await api(profile ? `${PATH}/${profile.id}` : PATH, { method: profile ? 'PUT' : 'POST', body })
        onSaved()
      }}
    >
      <TextField label="이름" name="name" defaultValue={profile?.name} maxLength={100} required />
      {!profile && <Select label="에이전트 (내부)" name="agentId" options={options.agents} />}
      <Select label="모델" name="llmModelId" options={options.models} value={profile?.llmModelId} />
      <Select label="프롬프트" name="promptAssetId" options={options.prompts} value={profile?.promptAssetId} />
      <TextField
        label="실행당 최대 처리 건수"
        name="maxItemsPerRun"
        type="number"
        min={1}
        defaultValue={profile?.maxItemsPerRun ?? 10}
        required
      />
      <TextField
        label="건당 제한 시간(초)"
        name="itemTimeoutSeconds"
        type="number"
        min={1}
        defaultValue={profile?.itemTimeoutSeconds ?? 60}
        required
      />
      <EnabledField defaultChecked={profile?.enabled ?? true} />
    </FormDialog>
  )
}

function Select({ label, name, options, value }: { label: string; name: string; options: Option[]; value?: string }) {
  // 연결된 대상이 삭제됐으면 다른 항목이 몰래 선택되지 않도록 비워 둔다.
  const selected = options.some((option) => option.id === value) ? value : ''

  return (
    <SelectField label={label} name={name} defaultValue={selected} required>
      <option value="" disabled>
        선택하세요
      </option>
      {options.map((option) => (
        <option key={option.id} value={option.id}>
          {option.label}
        </option>
      ))}
    </SelectField>
  )
}
