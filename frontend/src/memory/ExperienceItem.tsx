import { useProjectName } from './projects.tsx'
import { TYPE_LABELS, type Experience } from './types.ts'

export function ExperienceItem({ experience }: { experience: Experience }) {
  const projectName = useProjectName()
  return (
    <div className="run-item">
      <p>
        <span className="badge">{TYPE_LABELS[experience.type] ?? experience.type}</span>
        {experience.projectId && <span className="break"> {projectName(experience.projectId)}</span>}
      </p>
      <p className="break">상황: {experience.context}</p>
      <p className="break">관찰: {experience.observation}</p>
      <p className="break">피드백: {experience.feedback}</p>
    </div>
  )
}
