import { useProjectName } from './projects.tsx'
import { EXPERIENCE_STATUS_LABELS, TYPE_LABELS, type Experience, type ListedExperience } from './types.ts'

export function ExperienceItem({ experience }: { experience: Experience | ListedExperience }) {
  const projectName = useProjectName()
  return (
    <div className="run-item">
      <p>
        <span className="badge">{TYPE_LABELS[experience.type] ?? experience.type}</span>
        {'status' in experience && (
          <span className={`badge${experience.status === 'FAILED' ? ' badge-fail' : ''}`}>
            {EXPERIENCE_STATUS_LABELS[experience.status] ?? experience.status}
          </span>
        )}
        {experience.projectId && <span className="break"> {projectName(experience.projectId)}</span>}
      </p>
      <p className="break">상황: {experience.context}</p>
      <p className="break">관찰: {experience.observation}</p>
      <p className="break">피드백: {experience.feedback}</p>
      {'reason' in experience && experience.reason && ['DEFERRED', 'FAILED', 'EXCLUDED'].includes(experience.status) && (
        <p className="break note">사유: {experience.reason}</p>
      )}
    </div>
  )
}
