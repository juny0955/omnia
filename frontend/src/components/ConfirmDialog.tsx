import { useState } from 'react'
import { Dialog } from './Dialog.tsx'

type Props = {
  title: string
  message: string
  confirmLabel: string
  onConfirm: () => Promise<void>
  onClose: () => void
}

export function ConfirmDialog({ title, message, confirmLabel, onConfirm, onClose }: Props) {
  const [error, setError] = useState('')
  const [pending, setPending] = useState(false)

  async function confirm() {
    setPending(true)
    setError('')
    try {
      await onConfirm()
      onClose()
    } catch (e) {
      setError((e as Error).message)
      setPending(false)
    }
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <p>{message}</p>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="actions">
        <button type="button" className="button button-secondary" onClick={onClose}>
          취소
        </button>
        <button type="button" className="button button-danger" disabled={pending} onClick={confirm}>
          {confirmLabel}
        </button>
      </div>
    </Dialog>
  )
}
