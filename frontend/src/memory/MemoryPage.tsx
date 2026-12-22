import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { PageHeader } from '../components/PageHeader.tsx'
import { Tabs } from '../components/Tabs.tsx'
import { ExperiencesTab } from './ExperiencesTab.tsx'
import { MemoriesTab } from './MemoriesTab.tsx'
import { ProposalsTab } from './ProposalsTab.tsx'
import { MemoryCuration } from './MemoryCuration.tsx'
import { ProjectsProvider } from './projects.tsx'
import { isUuid } from './types.ts'

const TABS = ['메모리', '경험', '제안', '큐레이션'] as const

export function MemoryPage() {
  const [params, setParams] = useSearchParams()
  const rawProposal = params.get('proposal')
  // 형식이 틀린 링크는 요청을 보내지 않고 막는다.
  const proposalId = rawProposal && isUuid(rawProposal) ? rawProposal : null
  const [selectedTab, setTab] = useState<(typeof TABS)[number]>('메모리')
  const tab = rawProposal ? '제안' : selectedTab
  // 탭 전환 시 각 탭이 새로 마운트되어 목록을 다시 읽는다.
  return (
    <ProjectsProvider>
    <div className="panel-page inbox-page">
      <PageHeader title="Memory" />
      <Tabs
        options={TABS}
        value={tab}
        onChange={(next) => {
          setTab(next)
          if (rawProposal) setParams({}, { replace: true })
        }}
      />
      {tab === '메모리' && <MemoriesTab />}
      {tab === '경험' && <ExperiencesTab onCreated={(approved) => setTab(approved ? '메모리' : '제안')} />}
      {tab === '큐레이션' && <MemoryCuration />}
      {rawProposal && !proposalId && (
        <p className="error" role="alert">
          올바르지 않은 제안 링크입니다.
        </p>
      )}
      {tab === '제안' && (
        <ProposalsTab
          selectedId={proposalId}
          onSelect={(id) => setParams(id ? { proposal: id } : {}, { replace: true })}
        />
      )}
    </div>
    </ProjectsProvider>
  )
}
