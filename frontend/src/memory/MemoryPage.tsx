import { useState } from 'react'
import { PageHeader } from '../components/PageHeader.tsx'
import { Tabs } from '../components/Tabs.tsx'
import { ExperiencesTab } from './ExperiencesTab.tsx'
import { MemoriesTab } from './MemoriesTab.tsx'

const TABS = ['메모리', '경험'] as const

export function MemoryPage() {
  const [tab, setTab] = useState<(typeof TABS)[number]>('메모리')
  // 탭 전환 시 각 탭이 새로 마운트되어 목록을 다시 읽는다.
  return (
    <div className="panel-page inbox-page">
      <PageHeader title="Memory" />
      <Tabs options={TABS} value={tab} onChange={setTab} />
      {tab === '메모리' && <MemoriesTab />}
      {tab === '경험' && <ExperiencesTab onCreated={() => setTab('메모리')} />}
    </div>
  )
}
