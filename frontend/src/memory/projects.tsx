import { createContext, useContext, type ReactNode } from 'react'
import { useResource } from '../api/useResource.ts'
import type { Project } from '../project/types.ts'

type Named = { id: string; name: string }

const ProjectsContext = createContext<Named[]>([])

// 상태를 생략하면 완료·보관 프로젝트도 모두 내려온다.
export function ProjectsProvider({ children }: { children: ReactNode }) {
  const projects = useResource<Project[]>('/api/admin/projects')
  return <ProjectsContext value={projects.data ?? []}>{children}</ProjectsContext>
}

export const useProjects = () => useContext(ProjectsContext)

export function useProjectName() {
  const projects = useProjects()
  return (id: string | null) => (id && projects.find((project) => project.id === id)?.name) || id
}

// 범위 표시용 키: 프로젝트면 이름, 아니면 scopeKey 그대로.
export function useScopeKey() {
  const projectName = useProjectName()
  return (scope: string, scopeKey: string | null) => (scope === 'PROJECT' ? projectName(scopeKey) : scopeKey)
}
