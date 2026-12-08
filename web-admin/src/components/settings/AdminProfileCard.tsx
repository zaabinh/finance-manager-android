
import { UserRound } from 'lucide-react'
import Card from '../ui/Card'
import Badge from '../ui/Badge'
import { useAuth } from '../../hooks/useAuth'

export default function AdminProfileCard() {
  const { user } = useAuth()

  if (!user) return null

  const fields = [
    { label: 'Họ và tên', value: user.displayName || '—' },
    { label: 'Tên đăng nhập', value: user.username },
    { label: 'Email', value: user.email },
    { label: 'Vai trò', value: user.role === 'ADMIN' ? 'Quản trị viên' : 'Người dùng' },
    {
      label: 'Ngày tạo tài khoản',
      value: new Date(user.createdAt).toLocaleDateString('vi-VN', {
        timeZone: 'Asia/Ho_Chi_Minh',
      }),
    },
    { label: 'Trạng thái', value: user.status === 'ACTIVE' ? 'Đang hoạt động' : 'Không hoạt động' },
  ]

  return (
    <Card className="space-y-5 p-6">
      <div className="flex items-center gap-3 border-b border-line pb-4">
        <UserRound size={22} className="text-brand" />
        <h2 className="text-lg font-semibold text-ink">Thông tin tài khoản</h2>
      </div>

      <div className="flex items-center gap-4">
        <div className="flex size-16 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-2xl font-semibold text-brand">
          {(user.displayName || user.username).charAt(0).toUpperCase()}
        </div>
        <div className="min-w-0 space-y-1">
          <h3 className="truncate text-lg font-semibold text-ink">{user.displayName || user.username}</h3>
          <p className="text-sm text-ink-secondary">@{user.username}</p>
          <div className="flex flex-wrap gap-2">
            <Badge variant="neutral">{user.role}</Badge>
            <Badge variant={user.status === 'ACTIVE' ? 'success' : 'danger'} dot>
              {user.status === 'ACTIVE' ? 'Đang hoạt động' : 'Không hoạt động'}
            </Badge>
          </div>
        </div>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        {fields.map((field) => (
          <div key={field.label} className="space-y-2">
            <p className="text-sm font-medium text-ink-secondary">{field.label}</p>
            <p className="break-words rounded-control bg-surface-alt px-4 py-3 text-sm text-ink">
              {field.value}
            </p>
          </div>
        ))}
      </div>
    </Card>
  )
}
