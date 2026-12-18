import { ChevronRight, FileText } from 'lucide-react'
import { useState } from 'react'
import { Link } from 'react-router'
import { useResource } from '../api/useResource.ts'
import {
  DOCUMENT_TYPES,
  DOCUMENT_TYPE_LABELS,
  formatDate,
  type ProjectDocument,
} from './types.ts'

export function DocumentsTab({ projectId }: { projectId: string }) {
  const [type, setType] = useState('')
  const documents = useResource<ProjectDocument[]>(
    `/api/admin/projects/${projectId}/documents${type ? `?type=${type}` : ''}`,
  )

  return (
    <>
      <div className="inbox-toolbar filter-toolbar project-tab-toolbar">
        <h2>문서</h2>
        <select className="input pill" aria-label="유형" value={type} onChange={(event) => setType(event.target.value)}>
          <option value="">전체 유형</option>
          {DOCUMENT_TYPES.map((value) => (
            <option key={value} value={value}>
              {DOCUMENT_TYPE_LABELS[value]}
            </option>
          ))}
        </select>
      </div>

      {documents.loading && <p className="note">불러오는 중…</p>}
      {documents.error && (
        <p className="error" role="alert">
          {documents.error}
        </p>
      )}
      {documents.data?.length === 0 && <p className="note">문서가 없습니다.</p>}
      <ul className="card-list project-document-list">
        {documents.data?.map((document) => (
          <li key={document.id}>
            <Link className="doc-card link-plain" to={`/projects/${projectId}/documents/${document.id}`}>
              <span className="doc-title">
                <FileText size={18} aria-hidden />
                <strong>{document.title}</strong>
                <ChevronRight size={18} aria-hidden />
              </span>
              <span className="doc-meta">
                <span className="chip">{DOCUMENT_TYPE_LABELS[document.type]}</span>
                <span>
                  v{document.version} · {formatDate(document.updatedAt)}
                </span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </>
  )
}
