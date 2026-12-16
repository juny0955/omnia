import { ChevronRight, FileText } from 'lucide-react'
import { useState } from 'react'
import { useResource } from '../api/useResource.ts'
import { Dialog } from '../components/Dialog.tsx'
import { Markdown } from '../components/Markdown.tsx'
import {
  DOCUMENT_TYPES,
  DOCUMENT_TYPE_LABELS,
  formatDate,
  type ProjectDocument,
  type ProjectDocumentDetail,
} from './types.ts'

export function DocumentsTab({ projectId }: { projectId: string }) {
  const [type, setType] = useState('')
  const [selected, setSelected] = useState<string | null>(null)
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
            <button type="button" className="doc-card" onClick={() => setSelected(document.id)}>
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
            </button>
          </li>
        ))}
      </ul>

      {selected && <DocumentDialog id={selected} onClose={() => setSelected(null)} />}
    </>
  )
}

function DocumentDialog({ id, onClose }: { id: string; onClose: () => void }) {
  const detail = useResource<ProjectDocumentDetail>(`/api/admin/project-documents/${id}`)
  const document = detail.data

  return (
    <Dialog title={document?.title ?? '문서'} wide onClose={onClose}>
      {detail.loading && <p className="note">불러오는 중…</p>}
      {detail.error && (
        <p className="error" role="alert">
          {detail.error}
        </p>
      )}
      {document && (
        <>
          <p>
            {DOCUMENT_TYPE_LABELS[document.type]} · v{document.version} · {formatDate(document.updatedAt)} 수정
          </p>
          <Markdown className="document-body">{document.body}</Markdown>
        </>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          닫기
        </button>
      </div>
    </Dialog>
  )
}
