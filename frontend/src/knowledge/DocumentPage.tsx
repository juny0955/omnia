import './DocumentPage.css'
import { FileText } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { Markdown } from '../components/Markdown.tsx'
import { Tabs } from '../components/Tabs.tsx'
import type { DocumentChange, DocumentDetail } from './types.ts'

const formatDotted = (value: string) =>
  new Date(value).toLocaleDateString('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit' }).replaceAll('-', '.')

const TABS = ['Document', 'History', 'Relations'] as const

export function DocumentPage() {
  const { documentId } = useParams()
  // 관련 문서로 이동하면 탭이 처음으로 돌아가도록 문서마다 새로 만든다.
  return <Document key={documentId} id={documentId!} />
}

function Document({ id }: { id: string }) {
  const path = `/api/admin/knowledge/documents/${id}`
  const detail = useResource<DocumentDetail>(path)
  const history = useResource<DocumentChange[]>(`${path}/history`)
  const [tab, setTab] = useState<(typeof TABS)[number]>('Document')
  const document = detail.data

  if (!document) {
    return (
      <div className="document knowledge-document">
        <p className="crumbs">
          <Link to="/knowledge">Knowledge</Link>
        </p>
        {detail.error ? (
          <p className="error" role="alert">
            {detail.error}
          </p>
        ) : (
          <p className="note">불러오는 중…</p>
        )}
      </div>
    )
  }

  const sources = sourcesOf(document)

  return (
    <article className="document knowledge-document">
      <p className="crumbs">
        <Link to="/knowledge">Knowledge</Link>
        {document.tags[0] && ` / ${document.tags[0]}`}
      </p>
      <h1>{document.title}</h1>
      {tab !== 'Document' && (
        <>
          <div className="chips">
            {document.tags.map((tag) => <span key={tag} className="chip">{tag}</span>)}
          </div>
          <p className="document-info">Version {document.version} · 수정일 {formatDotted(document.updatedAt)}</p>
        </>
      )}

      <div className="document-tabs">
        <Tabs options={TABS} value={tab} onChange={setTab} />
      </div>

      {tab === 'Document' && (
        <div className="content-with-aside knowledge-document-layout">
          <Markdown className="document-body">{document.body}</Markdown>
          <aside className="knowledge-document-aside">
      <div className="chips">
        {document.tags.map((tag) => (
          <span key={tag} className="chip">
            {tag}
          </span>
        ))}
      </div>
      <p className="document-info">
        Version {document.version} · 수정일 {formatDotted(document.updatedAt)}
      </p>

          {document.links.length > 0 && (
            <section className="document-section">
              <h2>관련 문서</h2>
              {document.links.map((link) => (
                <DocumentLink key={`${link.documentId}-${link.relation}-${link.direction}`} {...link} />
              ))}
            </section>
          )}
          {sources.length > 0 && (
            <section className="document-section">
              <h2>출처</h2>
              {sources.map((source, index) => (
                <p key={index}>{source}</p>
              ))}
            </section>
          )}
          </aside>
        </div>
      )}

      {tab === 'History' && (
        <>
          {history.loading && <p className="note">불러오는 중…</p>}
          {history.error && (
            <p className="error" role="alert">
              {history.error}
            </p>
          )}
          {history.data?.length === 0 && <p className="note">처리 이력이 없습니다.</p>}
          {history.data?.map((change) => (
            <div key={change.processedAt} className="run-item">
              <p>{change.operation}</p>
              <small>{new Date(change.processedAt).toLocaleString('ko-KR')}</small>
            </div>
          ))}
        </>
      )}

      {tab === 'Relations' &&
        (document.links.length === 0 ? (
          <p className="note">관련 문서가 없습니다.</p>
        ) : (
          document.links.map((link) => (
            <div key={`${link.documentId}-${link.relation}-${link.direction}`} className="run-item">
              <small className="mono">
                {link.relation} · {link.direction}
              </small>
              <DocumentLink {...link} />
            </div>
          ))
        ))}
    </article>
  )
}

function DocumentLink({ documentId, title }: { documentId: string; title: string }) {
  return (
    <Link className="document-link link-plain" to={`/knowledge/${documentId}`}>
      <FileText size={16} aria-hidden />
      {title}
    </Link>
  )
}

function sourcesOf(document: DocumentDetail): string[] {
  return [document.metadata.source, document.metadata.sources].flat().filter((value) => typeof value === 'string')
}
