import './KnowledgePage.css'
import { ChevronRight, Tag as TagIcon } from 'lucide-react'
import { Link } from 'react-router'
import { useResource } from '../api/useResource.ts'
import type { Tag } from './types.ts'

export function TagsPage() {
  const tags = useResource<Tag[]>('/api/admin/knowledge/tags')

  return (
    <div className="panel-page knowledge-page">
      <h1>Tags</h1>

      {tags.loading && <p className="note">불러오는 중…</p>}
      {tags.error && (
        <p className="error" role="alert">
          {tags.error}
        </p>
      )}
      {tags.data?.length === 0 && <p className="note">태그가 없습니다.</p>}
      <ul className="card-list knowledge-list">
        {tags.data?.map((tag) => (
          <li key={tag.name}>
            <Link className="doc-card dense-row link-plain" to={`/knowledge?${new URLSearchParams({ tag: tag.name })}`}>
              <span className="doc-title">
                <TagIcon size={18} aria-hidden />
                <strong>{tag.name}</strong>
                <span className="tag-count">문서 {tag.documentCount}</span>
                <ChevronRight size={18} aria-hidden />
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </div>
  )
}
