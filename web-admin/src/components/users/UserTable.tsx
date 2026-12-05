
import { Eye, UserRound } from 'lucide-react'

import Badge from '../ui/Badge'
import DataTable from '../ui/DataTable'

import type { Column } from '../ui/DataTable'
import type { UserStatus } from '../../types/auth'
import type { AdminUser } from '../../types/user'

interface UserTableProps {
  users: AdminUser[]
  page: number
  size: number
  onViewUser?: (user: AdminUser) => void
}

interface UserTableRow extends AdminUser {
  rowNumber: number
}

const numberFormatter = new Intl.NumberFormat('vi-VN')

const dateFormatter = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  timeZone: 'Asia/Ho_Chi_Minh',
})

const statusConfig = {
  ACTIVE: {
    label: 'Hoạt động',
    variant: 'success',
  },
  LOCKED: {
    label: 'Bị khóa',
    variant: 'warning',
  },
  DISABLED: {
    label: 'Vô hiệu hóa',
    variant: 'danger',
  },
} as const

function UserStatusBadge({
  status,
}: {
  status: UserStatus
}) {
  const config = statusConfig[status]

  return (
    <Badge variant={config.variant} dot>
      {config.label}
    </Badge>
  )
}

export default function UserTable({
  users,
  page,
  size,
  onViewUser,
}: UserTableProps) {
  const rows: UserTableRow[] = users.map(
    (user, index) => ({
      ...user,
      rowNumber: page * size + index + 1,
    })
  )

  const columns: Column<UserTableRow>[] = [
    {
      key: 'rowNumber',
      header: '#',
      render: (user) => (
        <span className="text-ink-secondary">
          {user.rowNumber}
        </span>
      ),
    },
    {
      key: 'displayName',
      header: 'Người dùng',
      render: (user) => (
        <div className="flex items-center gap-3">
          <div className="flex size-10 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-brand">
            <UserRound size={20} />
          </div>

          <div className="min-w-0">
            <p className="font-medium text-ink">
              {user.displayName?.trim() || user.username}
            </p>

            <p className="text-xs text-ink-secondary">
              @{user.username}
            </p>
          </div>
        </div>
      ),
    },
    {
      key: 'email',
      header: 'Email',
      render: (user) => (
        <span className="text-sm text-ink-secondary">
          {user.email}
        </span>
      ),
    },
    {
      key: 'createdAt',
      header: 'Ngày đăng ký',
      render: (user) => (
        <span className="whitespace-nowrap text-sm text-ink-secondary">
          {dateFormatter.format(new Date(user.createdAt))}
        </span>
      ),
    },
    {
      key: 'totalTransactions',
      header: 'Giao dịch',
      className: 'text-center',
      render: (user) => (
        <span className="font-medium tabular-nums">
          {numberFormatter.format(user.totalTransactions)}
        </span>
      ),
    },
    {
      key: 'totalWallets',
      header: 'Ví',
      className: 'text-center',
      render: (user) => (
        <span className="font-medium tabular-nums">
          {numberFormatter.format(user.totalWallets)}
        </span>
      ),
    },
    {
      key: 'status',
      header: 'Trạng thái',
      render: (user) => (
        <UserStatusBadge status={user.status} />
      ),
    },
    {
      key: 'actions',
      header: 'Thao tác',
      render: (user) => (
        <div className="flex items-center gap-2">
          <button
            type="button"
            disabled={!onViewUser}
            title={
              onViewUser
                ? 'Xem chi tiết'
                : 'Chưa triển khai chi tiết người dùng'
            }
            aria-label={`Xem chi tiết ${user.username}`}
            onClick={() => onViewUser?.(user)}
            className="flex size-9 items-center justify-center rounded-control text-brand transition-colors hover:bg-brand-subtle disabled:cursor-not-allowed disabled:opacity-40"
          >
            <Eye size={18} />
          </button>
        </div>
      ),
    },
  ]

  return (
    <DataTable
      columns={columns}
      data={rows}
      rowKey={(user) => user.id}
      emptyMessage="Không tìm thấy người dùng phù hợp."
    />
  )
}
