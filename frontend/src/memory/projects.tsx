import { createContext, useContext, type ReactNode } from 'react'
import { useResource } from '../api/useResource.ts'
import type { Machine } from '../machines/MachinesPage.tsx'
import type { Project } from '../project/types.ts'

type Named = { id: string; name: string }

const ProjectsContext = createContext<Named[]>([])
const MachinesContext = createContext<Named[]>([])

// 상태를 생략하면 완료·보관 프로젝트도 모두 내려온다.
export function ProjectsProvider({ children }: { children: ReactNode }) {
  const projects = useResource<Project[]>('/api/admin/projects')
  const machines = useResource<Machine[]>('/api/admin/machines')
  return (
    <ProjectsContext value={projects.data ?? []}>
      <MachinesContext value={machines.data ?? []}>{children}</MachinesContext>
    </ProjectsContext>
  )
}

export const useProjects = () => useContext(ProjectsContext)
export const useMachines = () => useContext(MachinesContext)

export function useProjectName() {
  const projects = useProjects()
  return (id: string | null) => (id && projects.find((project) => project.id === id)?.name) || id
}

// 범위 표시용 키: 프로젝트·머신이면 이름, 아니면 scopeKey 그대로.
export function useScopeKey() {
  const projects = useProjects()
  const machines = useMachines()
  return (scope: string, scopeKey: string | null) => {
    const list = scope === 'PROJECT' ? projects : scope === 'MACHINE' ? machines : []
    return list.find((item) => item.id === scopeKey)?.name ?? scopeKey
  }
}
