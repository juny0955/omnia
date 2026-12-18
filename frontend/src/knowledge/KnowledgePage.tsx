import './KnowledgePage.css'
import { ChevronRight, FileText, Network, Search } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { useResource } from '../api/useResource.ts'
import { PageHeader } from '../components/PageHeader.tsx'
import { ListStatus } from '../components/ListStatus.tsx'
import { Pager } from '../components/Pager.tsx'
import { formatDate, type DocumentSummary, type KnowledgeStats, type Tag } from './types.ts'

const PAGE_SIZE = 50

const STATS = [
  { key: 'documents', label: '전체 문서' },
  { key: 'tags', label: '태그' },
  { key: 'recentlyUpdated', label: '최근 7일 수정' },
] as const

export function KnowledgePage() {
  const [input, setInput] = useState('')
  const [search, setSearch] = useState('')
  const [params, setParams] = useSearchParams()
  const tag = params.get('tag') ?? ''
  const [page, setPage] = useState(0)
  const navigate = useNavigate()
  const query = new URLSearchParams({ limit: String(PAGE_SIZE), offset: String(page * PAGE_SIZE) })
  if (search) query.set('q', search)
  if (tag) query.set('tag', tag)
  const documents = useResource<DocumentSummary[]>(`/api/admin/knowledge/documents?${query}`)
  const stats = useResource<KnowledgeStats>('/api/admin/knowledge/stats')
  const tags = useResource<Tag[]>('/api/admin/knowledge/tags')

  useEffect(() => {
    const next = input.trim()
    if (next === search) return
    const timer = setTimeout(() => {
      setSearch(next)
      setPage(0)
    }, 300)
    return () => clearTimeout(timer)
  }, [input, search])

  return (
    <div className="panel-page knowledge-page">
      <PageHeader title="Knowledge">
        <Link className="button button-secondary link-plain" to="graph">
          <Network size={16} aria-hidden /> 그래프
        </Link>
      </PageHeader>

      <dl className="stats knowledge-summary">
        {STATS.map((stat) => (
          <div key={stat.key}>
            <dt>{stat.label}</dt>
            <dd className="summary-number">{stats.data?.[stat.key] ?? '-'}</dd>
          </div>
        ))}
      </dl>

      <div className="filter-toolbar knowledge-toolbar">
      <label className="search-field">
        <Search size={16} aria-hidden />
        <input
          className="input pill"
          type="search"
          aria-label="문서 검색"
          placeholder="제목, 요약, 본문 검색"
          value={input}
          onChange={(event) => setInput(event.target.value)}
        />
      </label>

      <select
        className="input pill"
        aria-label="태그"
        value={tag}
        onChange={(event) => {
          const next = event.target.value
          setParams(next ? { tag: next } : {}, { replace: true })
          setPage(0)
        }}
      >
        <option value="">모든 태그</option>
        {tags.data?.map((item) => (
          <option key={item.name} value={item.name}>
            {item.name} ({item.documentCount})
          </option>
        ))}
      </select>

      </div>

      <ListStatus loading={documents.loading} error={documents.error} empty={documents.data?.length === 0} emptyText={search || tag ? '검색 결과가 없습니다.' : '문서가 없습니다.'} />
      <ul className="card-list knowledge-list">
        {documents.data?.map((document) => (
          <li key={document.id}>
            <button type="button" className="doc-card dense-row" onClick={() => navigate(document.id)}>
              <span className="doc-title">
                <FileText size={18} aria-hidden />
                <strong>{document.title}</strong>
                <ChevronRight size={18} aria-hidden />
              </span>
              <span className="doc-summary">{document.summary}</span>
              <span className="doc-meta">
                <span className="chips">
                  {document.tags.map((name) => (
                    <span key={name} className="chip">
                      {name}
                    </span>
                  ))}
                </span>
                <span>
                  v{document.version} · {formatDate(document.updatedAt)}
                </span>
              </span>
            </button>
          </li>
        ))}
      </ul>
      {documents.data && <Pager page={page} hasNext={documents.data.length === PAGE_SIZE} onChange={setPage} />}
    </div>
  )
}
