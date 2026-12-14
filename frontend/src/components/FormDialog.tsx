import { useState, type ReactNode, type SubmitEvent } from 'react'
import { Dialog } from './Dialog.tsx'

type Props = {
  title: string
  wide?: boolean
  closeOnSubmit?: boolean
  submitLabel: string
  onSubmit: (form: FormData) => Promise<unknown>
  onClose: () => void
  children: ReactNode
}

export function FormDialog({ title, wide, closeOnSubmit = true, submitLabel, onSubmit, onClose, children }: Props) {
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault()
    setPending(true)
    setError('')
    try {
      await onSubmit(new FormData(event.currentTarget))
      if (closeOnSubmit) onClose()
    } catch (e) {
      setError((e as Error).message)
      setPending(false)
    }
  }

  return (
    <Dialog title={title} wide={wide} onClose={onClose}>
      <form onSubmit={submit}>
        {children}
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <div className="actions">
          <button type="button" className="button button-secondary" onClick={onClose}>
            취소
          </button>
          <button className="button button-primary" disabled={pending}>
            {submitLabel}
          </button>
        </div>
      </form>
    </Dialog>
  )
}
