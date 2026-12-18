import type { GraphNode, GraphRelation } from '../types.ts'

const PALETTE = ['#7681c4', '#5aa8a0', '#c49a63', '#c4708d', '#86ad6c', '#9a85bd', '#6c9bc0', '#bfae67']
export const UNTAGGED_COLOR = '#777c85'

export const RELATION_STYLE: Record<GraphRelation, { color: string; label: string; directed: boolean }> = {
  RELATED: { color: '#8a8f98', label: '관련', directed: false },
  PREREQUISITE: { color: '#5aa8a0', label: '선행', directed: true },
  PART_OF: { color: '#c49a63', label: '부분', directed: true },
  SUPERSEDES: { color: '#c4708d', label: '대체', directed: true },
}

// 태그 이름 해시로 고정해 필터나 데이터 변경에도 같은 태그는 같은 색이다.
export function tagColor(tag?: string) {
  if (!tag) return UNTAGGED_COLOR
  let hash = 0
  for (const char of tag) hash = (hash * 31 + char.charCodeAt(0)) >>> 0
  return PALETTE[hash % PALETTE.length]
}

export const nodeColor = (node: Pick<GraphNode, 'tags'>) => tagColor(node.tags[0])

export const isRecent = (updatedAt: string) => Date.now() - Date.parse(updatedAt) < 7 * 86400_000

export function webglAvailable() {
  try {
    const canvas = document.createElement('canvas')
    return !!(canvas.getContext('webgl2') ?? canvas.getContext('webgl'))
  } catch {
    return false
  }
}
