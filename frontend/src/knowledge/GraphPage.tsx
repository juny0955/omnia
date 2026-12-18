import './graph/graph.css'
import { Orbit } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { ListStatus } from '../components/ListStatus.tsx'
import GraphCanvas from './graph/GraphCanvas.tsx'
import { RELATION_STYLE, tagColor, UNTAGGED_COLOR, webglAvailable } from './graph/graphStyle.ts'
import { formatDate, type KnowledgeGraph } from './types.ts'

export function GraphPage() {
  const graph = useResource<KnowledgeGraph>('/api/admin/knowledge/graph')
  const [tags, setTags] = useState<string[]>([])
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [autoRotate, setAutoRotate] = useState(true)
  const [webgl] = useState(webglAvailable)

  const legend = useMemo(() => {
    const names = new Set<string>()
    graph.data?.nodes.forEach((node) => names.add(node.tags[0] ?? ''))
    return [...names].sort((a, b) => (a || '\uffff').localeCompare(b || '\uffff'))
  }, [graph.data])

  const shown = useMemo(() => {
    if (!graph.data) return undefined
    const nodes = tags.length ? graph.data.nodes.filter((node) => tags.includes(node.tags[0] ?? '')) : graph.data.nodes
    const ids = new Set(nodes.map((node) => node.id))
    return { nodes, links: graph.data.links.filter((link) => ids.has(link.source) && ids.has(link.target)) }
  }, [graph.data, tags])

  const selected = shown?.nodes.find((node) => node.id === selectedId)

  return (
    <div className="graph-page">
      <p className="crumbs">
        <Link to="/knowledge">Knowledge</Link> / Graph
      </p>

      {!webgl ? (
        <p className="graph-unsupported">
          이 브라우저에서는 WebGL을 사용할 수 없어 그래프를 표시할 수 없습니다. <Link to="/knowledge">문서 목록으로 돌아가기</Link>
        </p>
      ) : (
        <>
          <div className="graph-toolbar">
            <div className="graph-legend" role="group" aria-label="태그 필터">
              {legend.map((name) => (
                <button
                  key={name}
                  type="button"
                  aria-pressed={tags.includes(name)}
                  onClick={() => setTags((prev) => (prev.includes(name) ? prev.filter((t) => t !== name) : [...prev, name]))}
                >
                  <i style={{ background: name ? tagColor(name) : UNTAGGED_COLOR }} />
                  {name || '태그 없음'}
                </button>
              ))}
            </div>
            <div className="graph-relations">
              {Object.values(RELATION_STYLE).map((relation) => (
                <span key={relation.label}>
                  <i style={{ background: relation.color }} />
                  {relation.label}
                  {relation.directed && ' →'}
                </span>
              ))}
            </div>
            <button type="button" className="button button-secondary" aria-pressed={autoRotate} onClick={() => setAutoRotate((v) => !v)}>
              <Orbit size={16} aria-hidden /> 자동 회전 {autoRotate ? '끄기' : '켜기'}
            </button>
          </div>

          <ListStatus loading={graph.loading} error={graph.error} empty={graph.data?.nodes.length === 0} emptyText="연결된 문서가 없습니다." />
          <div className="graph-stage">
            {shown && (
              <GraphCanvas
                nodes={shown.nodes}
                links={shown.links}
                selectedId={selected?.id}
                autoRotate={autoRotate}
                onNodeClick={(node) => setSelectedId(node.id)}
              />
            )}
            {selected && (
              <aside className="graph-panel">
                <h2>{selected.title}</h2>
                <span className="chips">
                  {selected.tags.map((name) => (
                    <span key={name} className="chip">
                      {name}
                    </span>
                  ))}
                </span>
                <small>수정일 {formatDate(selected.updatedAt)} · 연결 {selected.linkCount}</small>
                <Link className="button button-primary link-plain" to={`/knowledge/${selected.id}`}>
                  문서 열기
                </Link>
              </aside>
            )}
          </div>
        </>
      )}
    </div>
  )
}
