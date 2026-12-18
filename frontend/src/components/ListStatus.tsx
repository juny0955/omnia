type Props = { loading: boolean; error?: string; empty: boolean; emptyText: string }

export function ListStatus({ loading, error, empty, emptyText }: Props) {
  return (
    <>
      {loading && <p className="note">불러오는 중…</p>}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {empty && <p className="note">{emptyText}</p>}
    </>
  )
}
