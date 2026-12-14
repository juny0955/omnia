import { useEffect, useRef, type ReactNode } from 'react'

type Props = { title: string; wide?: boolean; onClose: () => void; children: ReactNode }

export function Dialog({ title, wide, onClose, children }: Props) {
  const ref = useRef<HTMLDialogElement>(null)

  useEffect(() => {
    const dialog = ref.current
    dialog?.showModal()
    return () => dialog?.close()
  }, [])

  return (
    <dialog
      ref={ref}
      className={wide ? 'dialog dialog-wide' : 'dialog'}
      aria-label={title}
      // Chrome은 Esc를 연달아 누르면 cancel을 막아도 닫으므로 키 입력에서 끊는다.
      onKeyDown={(event) => {
        if (event.key !== 'Escape') return
        event.preventDefault()
        onClose()
      }}
      // 누른 버튼이 사라져 포커스가 창 밖으로 가면 keydown 대신 cancel만 온다.
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
    >
      <h2>{title}</h2>
      {children}
    </dialog>
  )
}
