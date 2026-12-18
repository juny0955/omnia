import type { GraphNode, GraphRelation } from '../types.ts'

const PALETTE = ['#7c8cff', '#4fd1c5', '#f6ad55', '#f56e9a', '#9ae66e', '#b794f4', '#63b3ed', '#f6e05e']
export const UNTAGGED_COLOR = '#8a8f98'

export const RELATION_STYLE: Record<GraphRelation, { color: string; label: string; directed: boolean }> = {
  RELATED: { color: '#8a8f98', label: '관련', directed: false },
  PREREQUISITE: { color: '#4fd1c5', label: '선행', directed: true },
  PART_OF: { color: '#f6ad55', label: '부분', directed: true },
  SUPERSEDES: { color: '#f56e9a', label: '대체', directed: true },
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
