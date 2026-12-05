
import { useEffect, useState } from 'react'
import { Search, X, LoaderCircle, Users } from 'lucide-react'
import Input from '../ui/Input'
import Button from '../ui/Button'
import Pagination from '../ui/Pagination'
import { useUsers } from '../../hooks/useUsers'
import { getApiErrorMessage } from '../../utils/apiError'
import type { AdminUser, UserListParams } from '../../types/user'

interface RecipientPickerProps {
  value: AdminUser[]
  onChange: (users: AdminUser[]) => void
  disabled?: boolean
}

const MAX_RECIPIENTS = 1000
const PAGE_SIZE = 5

export default function RecipientPicker({ value, onChange, disabled = false }: RecipientPickerProps) {
  const [keyword, setKeyword] = useState('')
  const [params, setParams] = useState<UserListParams>({
    page: 0, size: PAGE_SIZE, keyword: '', status: 'ACTIVE',
  })

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      const search = keyword.trim()
      setParams((previous) => previous.keyword === search
        ? previous : { ...previous, keyword: search, page: 0 })
    }, 400)
    return () => window.clearTimeout(timeoutId)
  }, [keyword])

  const { data, error, isPending, isError, refetch } = useUsers(params)
  const selectedIds = new Set(value.map((user) => user.id))

  function toggleUser(user: AdminUser) {
    if (disabled) return
    if (selectedIds.has(user.id)) {
      onChange(value.filter((item) => item.id !== user.id))
    } else if (value.length < MAX_RECIPIENTS) {
      onChange([...value, user])
    }
  }

  return (
    <div className="space-y-3 rounded-control border border-line bg-surface p-4">
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-sm font-medium text-ink">
          <Users size={18} className="text-brand" />
          Đã chọn {value.length.toLocaleString('vi-VN')} người dùng
        </div>
        {value.length > 0 && (
          <button type="button" disabled={disabled} onClick={() => onChange([])}
            className="text-sm font-medium text-brand hover:underline disabled:opacity-50">
            Bỏ chọn tất cả
          </button>
        )}
      </div>

      {value.length > 0 && (
        <div className="flex max-h-32 flex-wrap gap-2 overflow-y-auto">
          {value.map((user) => (
            <span key={user.id} className="inline-flex items-center gap-2 rounded-full bg-brand-subtle px-3 py-1.5 text-sm text-brand">
              {user.displayName || user.username}
              <button type="button" disabled={disabled}
                aria-label={`Bỏ chọn ${user.username}`}
                onClick={() => toggleUser(user)}
                className="rounded-full hover:bg-line disabled:opacity-50">
                <X size={14} />
              </button>
            </span>
          ))}
        </div>
      )}

      <Input type="search" value={keyword} maxLength={200} disabled={disabled}
        placeholder="Tìm theo tên, username hoặc email..."
        aria-label="Tìm kiếm người nhận" leftIcon={<Search size={18} />}
        onChange={(event) => setKeyword(event.target.value)} />

      {isPending ? (
        <div className="flex justify-center py-8">
          <LoaderCircle size={24} className="animate-spin text-brand" />
        </div>
      ) : isError ? (
        <div className="space-y-3 py-4 text-center">
          <p className="text-sm text-danger">{getApiErrorMessage(error)}</p>
          <Button type="button" variant="secondary" disabled={disabled}
            onClick={() => void refetch()}>Thử lại</Button>
        </div>
      ) : data ? (
        <>
          <div className="divide-y divide-line">
            {data.items.length === 0 && (
              <p className="py-6 text-center text-sm text-ink-secondary">
                Không tìm thấy người dùng phù hợp.
              </p>
            )}
            {data.items.map((user) => (
              <label key={user.id} className="flex cursor-pointer items-center gap-3 rounded-control px-3 py-3 hover:bg-surface-alt">
                <input type="checkbox" checked={selectedIds.has(user.id)}
                  disabled={disabled || (!selectedIds.has(user.id) && value.length >= MAX_RECIPIENTS)}
                  onChange={() => toggleUser(user)}
                  className="size-4 shrink-0 accent-brand" />
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium text-ink">{user.displayName || user.username}</p>
                  <p className="truncate text-xs text-ink-secondary">{user.username} · {user.email}</p>
                </div>
              </label>
            ))}
          </div>
          {data.totalPages > 1 && (
            <div className={disabled ? 'pointer-events-none opacity-50' : ''}>
              <Pagination currentPage={data.page + 1} pageSize={data.size}
                totalItems={data.totalElements}
                onPageChange={(page) => {
                  if (!disabled) setParams((previous) => ({ ...previous, page: page - 1 }))
                }} />
            </div>
          )}
        </>
      ) : null}

      <p className="text-xs text-ink-secondary">
        Chỉ hiển thị người dùng đang hoạt động. Tối đa 1.000 người nhận.
      </p>
    </div>
  )
}
