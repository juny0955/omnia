import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { PageHeader } from '../components/PageHeader.tsx'
import { Tabs } from '../components/Tabs.tsx'
import type { Telemetry } from './types.ts'
import './monitoring.css'

const PERIODS = ['24시간', '7일', '30일', '90일'] as const
const DAYS = { '24시간': 1, '7일': 7, '30일': 30, '90일': 90 }
const number = (value: number) => value.toLocaleString('ko-KR')
const rate = (part: number, total: number) => total ? `${(part / total * 100).toFixed(1)}%` : '—'
const measure = (value: number | null, unit: string) => value === null ? '—' : `${number(Math.round(value * 10) / 10)} ${unit}`

function query(period: keyof typeof DAYS) {
  const to = new Date()
  const from = new Date(to.getTime() - DAYS[period] * 24 * 60 * 60 * 1000)
  const params = new URLSearchParams({ from: from.toISOString(), to: to.toISOString(), zone: Intl.DateTimeFormat().resolvedOptions().timeZone })
  return `/api/admin/telemetry/mcp?${params}`
}

export function MonitoringPage() {
  const [period, setPeriod] = useState<(typeof PERIODS)[number]>('7일')
  const [path, setPath] = useState(() => query('7일'))
  const { data, error, loading, reload } = useResource<Telemetry>(path)
  const maxCalls = Math.max(1, ...(data?.daily.map((day) => day.calls) ?? []))

  function changePeriod(next: typeof period) {
    setPeriod(next)
    setPath(query(next))
  }

  return (
    <div className="panel-page monitoring-page">
      <PageHeader title="Monitoring" />
      <p className="note monitoring-notice">사용 통계는 이 서버 안에만 저장되고 외부로 보내지지 않으며 90일간 보관됩니다.</p>
      <Tabs options={PERIODS} value={period} onChange={changePeriod} />
      {loading && <p className="note">사용 통계를 불러오는 중입니다.</p>}
      {error && <div className="monitoring-error"><p className="error" role="alert">{error}</p><button type="button" onClick={reload}>다시 시도</button></div>}
      {data && <>
        <dl className="stats stat-cards monitoring-stats">
          <div><dt>전체 호출</dt><dd>{number(data.total)}</dd></div>
          <div><dt>실패율</dt><dd>{rate(data.failed, data.total)}</dd></div>
          <div><dt>거부 수</dt><dd>{number(data.denied)}</dd></div>
          <div><dt>검색 무결과율</dt><dd>{rate(data.search.empty, data.search.calls)}</dd></div>
        </dl>
        {data.total === 0 ? <p className="monitoring-empty note">선택한 기간에 호출 기록이 없습니다.</p> : <>
          <section className="monitoring-section">
            <header><h2>일별 호출</h2><div className="monitoring-legend"><span className="success">성공</span><span className="failed">실패</span><span className="denied">거부</span></div></header>
            <div className="monitoring-chart" role="img" aria-label="일별 호출 수. 각 막대의 상세 수치는 표시에 마우스를 올리면 확인할 수 있습니다.">
              {data.daily.map((day) => <div className="monitoring-day" key={day.date} title={`${day.date}: 호출 ${number(day.calls)}, 실패 ${number(day.failed)}, 거부 ${number(day.denied)}`}>
                <div className="monitoring-bar-area"><div className="monitoring-bar" style={{ height: `${day.calls / maxCalls * 100}%` }}>
                  <span className="bar-denied" style={{ flexGrow: day.denied }} /><span className="bar-failed" style={{ flexGrow: day.failed }} /><span className="bar-success" style={{ flexGrow: day.calls - day.failed - day.denied }} />
                </div></div><span className="monitoring-date">{day.date.slice(5)}</span>
              </div>)}
            </div>
          </section>
          <section className="monitoring-table"><h2>도구별 호출</h2><div className="table-wrap"><table><thead><tr><th>도구</th><th>호출</th><th>실패</th><th>거부</th><th>p50</th><th>p95</th><th>평균 응답 크기</th></tr></thead><tbody>
            {[...data.tools].sort((a, b) => b.calls - a.calls).map((tool) => <tr key={tool.tool}><td>{tool.tool}</td><td>{number(tool.calls)}</td><td>{number(tool.failed)}</td><td>{number(tool.denied)}</td><td>{measure(tool.p50Ms, 'ms')}</td><td>{measure(tool.p95Ms, 'ms')}</td><td>{measure(tool.avgResponseBytes, 'B')}</td></tr>)}
          </tbody></table>{data.tools.length === 0 && <p className="note monitoring-table-empty">도구별 호출 기록이 없습니다.</p>}</div></section>
          <section className="monitoring-table"><h2>에이전트별 호출</h2><div className="table-wrap"><table><thead><tr><th>에이전트</th><th>호출</th><th>실패</th><th>거부</th></tr></thead><tbody>
            {data.agents.map((agent) => <tr key={agent.agentId ?? 'unknown'}><td>{agent.agentName ?? '삭제된 에이전트'}</td><td>{number(agent.calls)}</td><td>{number(agent.failed)}</td><td>{number(agent.denied)}</td></tr>)}
          </tbody></table>{data.agents.length === 0 && <p className="note monitoring-table-empty">에이전트별 호출 기록이 없습니다.</p>}</div></section>
        </>}
      </>}
    </div>
  )
}
