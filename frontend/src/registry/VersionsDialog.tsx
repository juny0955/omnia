import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { SelectField } from '../components/fields.tsx'
import { Tabs } from '../components/Tabs.tsx'
import { Markdown } from '../components/Markdown.tsx'
import { versionsPath, type Prompt, type PromptVersion } from './types.ts'

export function VersionsDialog({ prompt, onClose }: { prompt: Prompt; onClose: () => void }) {
  const [version, setVersion] = useState(prompt.version)
  const [tab, setTab] = useState<'미리보기' | '원문'>('미리보기')
  const versions = useResource<Omit<PromptVersion, 'body'>[]>(versionsPath(prompt.id))
  const detail = useResource<PromptVersion>(`${versionsPath(prompt.id)}/${version}`)
  const error = versions.error || detail.error

  return (
    <Dialog title={`${prompt.name} 버전`} wide onClose={onClose}>
      {versions.data && (
        <SelectField label="버전" value={version} onChange={(event) => setVersion(Number(event.target.value))}>
          {versions.data.map((item) => (
            <option key={item.version} value={item.version}>
              v{item.version} · {new Date(item.createdAt).toLocaleString('ko-KR')}
            </option>
          ))}
        </SelectField>
      )}
      {(versions.loading || detail.loading) && !error && <p>불러오는 중…</p>}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {detail.data && (
        <>
          <Tabs options={['미리보기', '원문']} value={tab} onChange={setTab} />
          {tab === '원문' ? (
            <pre className="prompt-body mono">{detail.data.body}</pre>
          ) : (
            <Markdown>{detail.data.body}</Markdown>
          )}
        </>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
