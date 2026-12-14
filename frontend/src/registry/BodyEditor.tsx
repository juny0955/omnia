import { useState } from 'react'
import { TextAreaField } from '../components/fields.tsx'
import { Tabs } from '../components/Tabs.tsx'
import { Markdown } from '../components/Markdown.tsx'
import { BODY_MAX } from './types.ts'

export function BodyEditor({ defaultValue = '' }: { defaultValue?: string }) {
  const [body, setBody] = useState(defaultValue)
  const [tab, setTab] = useState<'편집' | '미리보기'>('편집')

  return (
    <>
      <Tabs options={['편집', '미리보기']} value={tab} onChange={setTab} />
      {/* 미리보기 중에도 폼이 본문을 보내야 해서 숨기기만 한다. */}
      <div hidden={tab !== '편집'}>
        <TextAreaField
          label="본문"
          name="body"
          value={body}
          onChange={(event) => setBody(event.target.value)}
          onInvalid={() => setTab('편집')}
          maxLength={BODY_MAX}
          required
        />
      </div>
      {tab === '미리보기' && <Markdown>{body}</Markdown>}
    </>
  )
}
