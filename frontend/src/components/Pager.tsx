type Props = { page: number; hasNext: boolean; onChange: (page: number) => void }

export function Pager({ page, hasNext, onChange }: Props) {
  if (page === 0 && !hasNext) return null

  return (
    <div className="actions pager">
      <button type="button" className="button button-secondary" disabled={page === 0} onClick={() => onChange(page - 1)}>
        이전
      </button>
      <span>{page + 1}쪽</span>
      <button type="button" className="button button-secondary" disabled={!hasNext} onClick={() => onChange(page + 1)}>
        다음
      </button>
    </div>
  )
}
