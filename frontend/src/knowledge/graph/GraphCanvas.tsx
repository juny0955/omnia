import './graph.css'
import ForceGraph3D, { type ForceGraph3DInstance, type LinkObject, type NodeObject } from '3d-force-graph'
import { useEffect, useRef } from 'react'
import {
  Color,
  Group,
  Mesh,
  MeshBasicMaterial,
  SphereGeometry,
  Vector2,
  type Object3D,
  type PerspectiveCamera,
} from 'three'
import { UnrealBloomPass } from 'three/examples/jsm/postprocessing/UnrealBloomPass.js'
import SpriteText from 'three-spritetext'
import type { GraphLink, GraphNode } from '../types.ts'
import { isRecent, nodeColor, RELATION_STYLE } from './graphStyle.ts'

type N = NodeObject & GraphNode & { view?: NodeView }
type L = LinkObject<N> & Pick<GraphLink, 'relation'>
type NodeView = { dim: number; group: Group; body: MeshBasicMaterial; halo?: Mesh; label: SpriteText; born: number; pulse: boolean }

type Props = {
  nodes: GraphNode[]
  links: GraphLink[]
  height?: number | string
  selectedId?: string | null
  focusId?: string
  autoRotate: boolean
  onNodeClick?: (node: GraphNode) => void
}

// 후처리 버퍼는 색을 한 번 더 sRGB로 변환하므로 배경을 검정으로 두어야 뿌옇게 뜨지 않는다.
const BACKGROUND = '#000000'
const LABEL_DISTANCE = 330
const RESUME_MS = 4000
const sphere = new SphereGeometry(1, 20, 20)
const idOf = (end: unknown) => (typeof end === 'object' ? (end as N).id : end) as string

export default function GraphCanvas({ nodes, links, height = '100%', selectedId, focusId, autoRotate, onNodeClick }: Props) {
  const host = useRef<HTMLDivElement>(null)
  const graph = useRef<ForceGraph3DInstance<N, L>>(null)
  const cache = useRef(new Map<string, N>())
  const neighbors = useRef(new Map<string, Set<string>>())
  const hovered = useRef<string | null>(null)
  const rotate = useRef(autoRotate)
  const latest = useRef({ selectedId, focusId, onNodeClick })
  const refresh = useRef(() => {})
  useEffect(() => {
    latest.current = { selectedId, focusId, onNodeClick }
  })

  useEffect(() => {
    const el = host.current!
    const g = new ForceGraph3D(el, { controlType: 'orbit', rendererConfig: { alpha: false, antialias: true } }) as unknown as ForceGraph3DInstance<N, L>
    const active = () => hovered.current ?? latest.current.selectedId ?? null
    const lit = (id: string) => {
      const a = active()
      return !a || a === id || !!neighbors.current.get(a)?.has(id)
    }
    const litLink = (l: L) => {
      const a = active()
      return !a || idOf(l.source) === a || idOf(l.target) === a
    }

    const bloom = new UnrealBloomPass(new Vector2(el.clientWidth, el.clientHeight), 0.22, 0.15, 0.6)
    // zoomToFit이 라벨·화살표까지 경계로 잡아 너무 멀리 물러나서, 노드 위치만으로 직접 맞춘다.
    const fit = () => {
      const list = [...cache.current.values()]
      if (!list.length) return
      const mid = { x: 0, y: 0, z: 0 }
      for (const n of list) {
        mid.x += (n.x ?? 0) / list.length
        mid.y += (n.y ?? 0) / list.length
        mid.z += (n.z ?? 0) / list.length
      }
      const reach = Math.max(...list.map((n) => Math.hypot((n.x ?? 0) - mid.x, (n.y ?? 0) - mid.y, (n.z ?? 0) - mid.z))) + 25
      const cam = g.camera().position
      const dir = Math.hypot(cam.x - mid.x, cam.y - mid.y, cam.z - mid.z) || 1
      const dist = (reach / Math.tan((g.camera() as PerspectiveCamera).fov * Math.PI / 360)) * 1.2
      g.cameraPosition({ x: mid.x + ((cam.x - mid.x) / dir) * dist, y: mid.y + ((cam.y - mid.y) / dir) * dist, z: mid.z + ((cam.z - mid.z) / dir) * dist }, mid, 900)
    }
    g.backgroundColor(BACKGROUND)
      .showNavInfo(false)
      .width(el.clientWidth)
      .height(el.clientHeight)
      .nodeLabel('')
      .nodeThreeObject((node) => {
        const color = new Color(nodeColor(node))
        const focus = node.id === latest.current.focusId
        const local = !!latest.current.focusId
        const radius = ((focus ? 5 : 3) + Math.sqrt(node.linkCount) * 2.2) * (local ? 1.4 : 1)
        const group = new Group()
        const body = new MeshBasicMaterial({ color, transparent: true })
        const mesh = new Mesh(sphere, body)
        mesh.scale.setScalar(radius)
        group.add(mesh)
        const pulse = focus || isRecent(node.updatedAt)
        let halo: Mesh | undefined
        if (pulse) {
          halo = new Mesh(sphere, new MeshBasicMaterial({ color: focus ? '#ffffff' : color, transparent: true, opacity: 0.1, depthWrite: false }))
          halo.scale.setScalar(radius * 1.5)
          group.add(halo)
        }
        const label = new SpriteText(node.title, local ? 10 : 5, '#e6e8ec')
        label.fontFace = 'Pretendard Variable, Pretendard, sans-serif'
        label.material.depthWrite = false
        label.position.y = radius + 7
        group.add(label)
        const view: NodeView = { dim: 1, group, body, halo, label, born: performance.now(), pulse }
        node.view = view
        return group
      })
      .nodeThreeObjectExtend(false)
      .linkColor((l) => {
        const c = new Color(RELATION_STYLE[l.relation].color)
        return `rgba(${Math.round(c.r * 255)},${Math.round(c.g * 255)},${Math.round(c.b * 255)},${litLink(l) ? 0.85 : 0.07})`
      })
      .linkOpacity(1)
      .linkWidth((l) => (active() && litLink(l) ? 1.6 : 0.5))
      .linkDirectionalArrowLength((l) => (RELATION_STYLE[l.relation].directed ? 4 : 0))
      .linkDirectionalArrowRelPos(1)
      .linkDirectionalParticles((l) => (RELATION_STYLE[l.relation].directed ? 1 : 0))
      .linkDirectionalParticleWidth(1)
      .linkDirectionalParticleSpeed(0.004)
      .d3VelocityDecay(0.22)
      .cooldownTime(15000)
      .onEngineStop(() => {
        if (latest.current.focusId) fit()
      })
      .onNodeHover((node) => {
        hovered.current = node ? node.id : null
        el.style.cursor = node ? 'pointer' : ''
        refresh.current()
      })
      .onNodeClick((node) => {
        const dist = 110
        const ratio = 1 + dist / (Math.hypot(node.x ?? 0, node.y ?? 0, node.z ?? 0) || 1)
        g.cameraPosition({ x: (node.x ?? 0) * ratio, y: (node.y ?? 0) * ratio, z: (node.z ?? 0) * ratio }, { x: node.x ?? 0, y: node.y ?? 0, z: node.z ?? 0 }, 1200)
        latest.current.onNodeClick?.(node)
      })
      .onNodeDragEnd((node) => {
        // 놓은 자리에 고정하지 않고 스프링처럼 출렁이며 제자리를 찾게 한다.
        if (node.id !== latest.current.focusId) node.fx = node.fy = node.fz = undefined
        g.d3ReheatSimulation()
      })
    g.d3Force('charge')?.strength(-70)
    g.postProcessingComposer().addPass(bloom)

    const controls = g.controls() as { autoRotate: boolean; autoRotateSpeed: number; addEventListener: (t: string, f: () => void) => void; removeEventListener: (t: string, f: () => void) => void }
    controls.autoRotateSpeed = 0.9
    let resume: ReturnType<typeof setTimeout>
    const stop = () => {
      clearTimeout(resume)
      controls.autoRotate = false
    }
    const start = () => {
      clearTimeout(resume)
      resume = setTimeout(() => (controls.autoRotate = rotate.current), RESUME_MS)
    }
    controls.addEventListener('start', stop)
    controls.addEventListener('end', start)
    controls.autoRotate = rotate.current

    refresh.current = () => {
      g.linkColor(g.linkColor()).linkWidth(g.linkWidth())
      const small = cache.current.size > 30
      const cam = g.camera().position
      for (const node of cache.current.values()) {
        if (!node.view) continue
        const on = lit(node.id)
        const near = !small || Math.hypot((node.x ?? 0) - cam.x, (node.y ?? 0) - cam.y, (node.z ?? 0) - cam.z) < LABEL_DISTANCE
        const show = on && (near || node.id === active() || node.id === latest.current.focusId)
        node.view.dim = on ? 1 : 0.1
        node.view.body.opacity = node.view.dim
        node.view.body.depthWrite = on
        node.view.label.material.opacity = show ? 1 : 0
      }
    }

    // 등장 스케일, 최근 수정 노드의 맥박, 가까운 라벨만 표시하는 갱신은 한 루프에서 처리한다.
    let frame = 0
    let tick = 0
    const loop = (now: number) => {
      frame = requestAnimationFrame(loop)
      for (const node of cache.current.values()) {
        const view = node.view
        if (!view) continue
        const t = Math.min(1, (now - view.born) / 1200)
        view.group.scale.setScalar(1 - Math.pow(1 - t, 3))
        if (view.halo) {
          const s = 1.3 + 0.08 * Math.sin(now / 600 + node.index!)
          view.halo.scale.setScalar(s * (view.group.children[0].scale.x))
          ;(view.halo.material as MeshBasicMaterial).opacity = view.dim * 0.1
        }
      }
      if (++tick % 12 === 0) refresh.current()
    }
    frame = requestAnimationFrame(loop)

    g.cameraPosition({ x: 0, y: 0, z: 900 })
    const intro = setTimeout(() => !latest.current.focusId && g.cameraPosition({ x: 0, y: 40, z: 360 }, { x: 0, y: 0, z: 0 }, 3000), 200)

    const observer = new ResizeObserver(() => {
      const w = el.clientWidth
      const h = el.clientHeight
      if (!w || !h) return
      g.width(w).height(h)
      bloom.setSize(w, h)
    })
    observer.observe(el)
    graph.current = g

    return () => {
      cancelAnimationFrame(frame)
      clearTimeout(intro)
      clearTimeout(resume)
      observer.disconnect()
      controls.removeEventListener('start', stop)
      controls.removeEventListener('end', start)
      g.pauseAnimation()
      for (const node of cache.current.values()) disposeNode(node.view?.group)
      cache.current.clear()
      bloom.dispose()
      g.postProcessingComposer().dispose()
      g.renderer().forceContextLoss()
      g._destructor()
      graph.current = null
    }
  }, [])

  useEffect(() => {
    const g = graph.current
    if (!g) return
    const next = new Map<string, N>()
    for (const node of nodes) {
      const node3d = cache.current.get(node.id) ?? ({ ...node } as N)
      node3d.linkCount = node.linkCount
      if (node.id === focusId) node3d.fx = node3d.fy = node3d.fz = 0
      next.set(node.id, node3d)
    }
    for (const [id, node] of cache.current) if (!next.has(id)) disposeNode(node.view?.group)
    cache.current = next
    const adjacency = new Map<string, Set<string>>()
    const linked = (a: string, b: string) => (adjacency.get(a) ?? adjacency.set(a, new Set()).get(a)!).add(b)
    neighbors.current = adjacency
    for (const l of links) {
      linked(l.source, l.target)
      linked(l.target, l.source)
    }
    g.graphData({ nodes: [...next.values()], links: links.map((l) => ({ ...l })) })
    // 로컬 그래프는 라벨이 겹치지 않게 간격을 넓히고, 빨리 멈춰 zoomToFit이 일찍 동작하게 한다.
    const spread = focusId ? undefined : spreadFor(next.size)
    g.d3Force('charge')?.strength(spread?.strength ?? -450).distanceMax(spread?.reach ?? Infinity)
    g.d3Force('center-pull', spread ? pullToCenter(spread.pull) : null)
    g.d3Force('link')?.distance(focusId ? 120 : 30)
    g.cooldownTime(focusId ? 2500 : 15000)
    g.d3ReheatSimulation()
  }, [nodes, links, focusId])

  useEffect(() => {
    rotate.current = autoRotate
    const controls = graph.current?.controls() as { autoRotate: boolean } | undefined
    if (controls) controls.autoRotate = autoRotate
  }, [autoRotate])

  useEffect(() => refresh.current(), [selectedId, nodes, links])

  return <div ref={host} className="graph-canvas" style={{ height }} />
}

// 노드가 많을수록 반발을 약하고 짧게 해, 링크 없는 노드가 멀리 흩어지지 않고 한 덩어리로 모이게 한다.
function spreadFor(count: number) {
  const scale = Math.sqrt(20 / Math.max(count, 20))
  return { strength: -70 * Math.max(scale, 0.3), reach: 90 + 8 * Math.sqrt(count), pull: 0.06 }
}

// 링크 유무와 관계없이 모든 노드를 중심으로 약하게 끌어와, 덩어리가 가장자리로 밀려나지 않게 한다.
function pullToCenter(k: number) {
  let list: N[] = []
  const force = (alpha: number) => {
    for (const n of list) {
      n.vx! -= (n.x ?? 0) * k * alpha
      n.vy! -= (n.y ?? 0) * k * alpha
      n.vz! -= (n.z ?? 0) * k * alpha
    }
  }
  force.initialize = (nodes: N[]) => (list = nodes)
  return force
}

function disposeNode(object?: Object3D) {
  object?.traverse((child) => {
    const mesh = child as Mesh
    ;(mesh.material as MeshBasicMaterial | undefined)?.dispose()
  })
}
