import './ProjectDocumentPage.css'
import { Link, useParams } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { Markdown } from '../components/Markdown.tsx'
import { DOCUMENT_TYPE_LABELS, formatDate, type Project, type ProjectDocumentDetail } from './types.ts'

export function ProjectDocumentPage() {
  const { projectId = '', documentId = '' } = useParams()
  const project = useResource<Project>(`/api/admin/projects/${projectId}`)
  const detail = useResource<ProjectDocumentDetail>(`/api/admin/project-documents/${documentId}`)
  const document = detail.data

  return (
    <article className="document project-document">
      <p className="crumbs">
        <Link to="/projects">Projects</Link>
        {' / '}
        <Link to={`/projects/${projectId}?tab=문서`}>{project.data?.name ?? '프로젝트'}</Link>
        {document && ` / ${document.title}`}
      </p>
      {detail.loading && <p className="note">불러오는 중…</p>}
      {detail.error && (
        <p className="error" role="alert">
          {detail.error}
        </p>
      )}
      {document && (
        <>
          <h1>{document.title}</h1>
          <div className="chips">
            <span className="chip">{DOCUMENT_TYPE_LABELS[document.type]}</span>
          </div>
          <p className="document-info">
            Version {document.version} · 수정일 {formatDate(document.updatedAt)}
          </p>
          <Markdown className="document-body">{document.body}</Markdown>
        </>
      )}
    </article>
  )
}
