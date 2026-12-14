type Props<T extends string> = { options: readonly T[]; value: T; onChange: (value: T) => void }

export function Tabs<T extends string>({ options, value, onChange }: Props<T>) {
  return (
    <div className="tabs" role="tablist">
      {options.map((option) => (
        <button
          key={option}
          type="button"
          role="tab"
          aria-selected={option === value}
          className="tab"
          onClick={() => onChange(option)}
        >
          {option}
        </button>
      ))}
    </div>
  )
}
