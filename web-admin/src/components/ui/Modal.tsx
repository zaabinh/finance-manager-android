
import { useEffect, useId, useRef } from 'react'
import type { ReactNode } from 'react'
import { X } from 'lucide-react'

interface ModalProps {
  open: boolean
  onClose: () => void
  title: string
  children: ReactNode
  footer?: ReactNode
  size?: 'sm' | 'md' | 'lg'
}

const sizeStyles = {
  sm: 'max-w-sm',
  md: 'max-w-lg',
  lg: 'max-w-2xl',
}

export default function Modal({
  open,
  onClose,
  title,
  children,
  footer,
  size = 'md',
}: ModalProps) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    const dialog = dialogRef.current

    if (!dialog) return

    if (open && !dialog.open) {
      dialog.showModal()
    } else if (!open && dialog.open) {
      dialog.close()
    }
  }, [open])

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault()
        onClose()
      }}
      className={`
        fixed inset-0 m-auto
        w-[calc(100%-2rem)]
        max-h-[90vh] overflow-y-auto
        rounded-card border border-line
        bg-surface p-0 text-ink shadow-xl
        backdrop:bg-ink/40
        ${sizeStyles[size]}
      `}
    >
      <div className="flex items-center justify-between gap-4 border-b border-line px-6 py-5">
        <h2
          id={titleId}
          className="text-xl font-semibold"
        >
          {title}
        </h2>

        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng hộp thoại"
          className="rounded-lg p-2 text-ink-secondary transition-colors hover:bg-surface-alt focus-visible:outline-2 focus-visible:outline-brand"
        >
          <X size={20} />
        </button>
      </div>

      <div className="p-6">
        {children}
      </div>

      {footer && (
        <div className="flex flex-wrap justify-end gap-3 border-t border-line px-6 py-4">
          {footer}
        </div>
      )}
    </dialog>
  )
}
