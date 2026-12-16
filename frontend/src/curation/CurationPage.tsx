import { useState } from 'react'
import { PageHeader } from '../components/PageHeader.tsx'
import { Tabs } from '../components/Tabs.tsx'
import { Instructions } from './Instructions.tsx'
import { Runs } from './Runs.tsx'
import { Settings } from './Settings.tsx'
import './curation.css'

const TABS = ['설정', '지침', '실행 이력'] as const
export function CurationPage() {
  const [tab, setTab] = useState<(typeof TABS)[number]>('설정')
  const [dirty, setDirty] = useState(false)
  const confirmLeave = () => !dirty || window.confirm('저장하지 않은 수정이 있습니다. 이동하시겠습니까?')
  return (
    <div className="ops-curation">
      <PageHeader title="Curation" />
      <Tabs
        options={TABS}
        value={tab}
        onChange={(next) => {
          if (confirmLeave()) {
            setDirty(false)
            setTab(next)
          }
        }}
      />
      {tab === '설정' && <Settings />}
      {tab === '지침' && <Instructions confirmLeave={confirmLeave} onDirty={setDirty} />}
      {tab === '실행 이력' && <Runs />}
    </div>
  )
}
