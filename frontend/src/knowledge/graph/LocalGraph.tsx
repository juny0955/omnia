import './graph.css'
import { useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { useResource } from '../../api/useResource.ts'
import type { KnowledgeGraph } from '../types.ts'
import GraphCanvas from './GraphCanvas.tsx'
import { webglAvailable } from './graphStyle.ts'

export default function LocalGraph({ documentId }: { documentId: string }) {
  const graph = useResource<KnowledgeGraph>('/api/admin/knowledge/graph')
  const [depth, setDepth] = useState(1)
  const navigate = useNavigate()
  const [webgl] = useState(webglAvailable)

  const local = useMemo(() => {
    if (!graph.data) return undefined
    const reached = new Set([documentId])
    for (let step = 0; step < depth; step++) {
      const frontier = new Set(reached)
      for (const link of graph.data.links) {
        if (frontier.has(link.source)) reached.add(link.target)
        if (frontier.has(link.target)) reached.add(link.source)
      }
    }
    return {
      nodes: graph.data.nodes.filter((node) => reached.has(node.id)),
      links: graph.data.links.filter((link) => reached.has(link.source) && reached.has(link.target)),
    }
  }, [graph.data, documentId, depth])

  if (!webgl) return <p className="note">WebGL을 사용할 수 없어 그래프를 표시하지 않습니다.</p>
  if (graph.error) return <p className="error" role="alert">{graph.error}</p>
  if (!local) return <p className="note">그래프를 불러오는 중…</p>
  if (local.nodes.length <= 1) return null

  return (
    <div className="graph-local">
      <div className="graph-local-controls">
        {[1, 2].map((value) => (
          <button key={value} type="button" className="button button-secondary" aria-pressed={depth === value} onClick={() => setDepth(value)}>
            {value}단계
          </button>
        ))}
        <Link className="button button-secondary link-plain" to="/knowledge/graph">전체 그래프</Link>
      </div>
      <GraphCanvas
        nodes={local.nodes}
        links={local.links}
        focusId={documentId}
        height={360}
        autoRotate
        onNodeClick={(node) => node.id !== documentId && navigate(`/knowledge/${node.id}`)}
      />
    </div>
  )
}
