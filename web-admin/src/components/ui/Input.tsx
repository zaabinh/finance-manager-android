
import { useId } from 'react'
import type { InputHTMLAttributes, ReactNode } from 'react'

interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  label?: string
  error?: string
  leftIcon?: ReactNode
  rightIcon?: ReactNode
}

export default function Input({
  label,
  error,
  leftIcon,
  rightIcon,
  className = '',
  id,
  ...props
}: InputProps) {
  const generatedId = useId()
  const inputId = id ?? generatedId

  return (
    <div className="w-full">
      {label && (
        <label
          htmlFor={inputId}
          className="mb-2 block text-sm font-medium text-ink"
        >
          {label}
        </label>
      )}

      <div className="relative">
        {leftIcon && (
          <span className="pointer-events-none absolute inset-y-0 left-3 flex items-center text-ink-secondary">
            {leftIcon}
          </span>
        )}

        <input
          {...props}
          id={inputId}
          aria-invalid={Boolean(error)}
          aria-describedby={
            error ? `${inputId}-error` : undefined
          }
          className={`
            h-11 w-full rounded-control border
            bg-surface px-4 text-sm text-ink
            outline-none transition-colors
            placeholder:text-ink-secondary
            focus:ring-2
            disabled:cursor-not-allowed
            disabled:bg-surface-alt
            disabled:text-ink-disabled
            ${error
              ? 'border-danger focus:ring-danger/20'
              : 'border-line-strong focus:border-brand focus:ring-brand/20'
            }
            ${leftIcon ? 'pl-10' : ''}
            ${rightIcon ? 'pr-10' : ''}
            ${className}
          `}
        />

        {rightIcon && (
          <span className="absolute inset-y-0 right-3 flex items-center text-ink-secondary">
            {rightIcon}
          </span>
        )}
      </div>

      {error && (
        <p
          id={`${inputId}-error`}
          className="mt-1.5 text-sm text-danger"
        >
          {error}
        </p>
      )}
    </div>
  )
}
