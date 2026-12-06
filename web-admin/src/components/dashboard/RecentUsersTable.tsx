
import { ArrowRight, UserRound } from 'lucide-react'
import { Link } from 'react-router-dom'

import Card from '../ui/Card'
import Badge from '../ui/Badge'
import DataTable from '../ui/DataTable'

import type { Column } from '../ui/DataTable'
import type { RecentUser } from '../../types/dashboard'
import type { UserStatus } from '../../types/auth'

interface RecentUsersTableProps {
  users: RecentUser[]
}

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
} as const satisfies Record<
  UserStatus,
  {
    label: string
    variant: 'success' | 'warning' | 'danger'
  }
>

const columns: Column<RecentUser>[] = [
  {
    key: 'username',
    header: 'Tên người dùng',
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
    key: 'status',
    header: 'Trạng thái',
    render: (user) => {
      const status = statusConfig[user.status]

      return (
        <Badge variant={status.variant} dot>
          {status.label}
        </Badge>
      )
    },
  },
]

export default function RecentUsersTable({
  users,
}: RecentUsersTableProps) {
  return (
    <Card className="min-w-0 p-5">
      <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold text-ink">
          Người dùng mới
        </h2>

        <Link
          to="/users"
          className="inline-flex items-center gap-2 text-sm font-medium text-brand transition-colors hover:text-brand-pressed"
        >
          Xem tất cả
          <ArrowRight size={16} />
        </Link>
      </div>

      <DataTable
        columns={columns}
        data={users}
        rowKey={(user) => user.id}
        emptyMessage="Chưa có người dùng đăng ký."
      />
    </Card>
  )
}
