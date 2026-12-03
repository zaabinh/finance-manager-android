
import { Eye, Trash2 } from 'lucide-react'
import DataTable from '../ui/DataTable'
import Badge from '../ui/Badge'
import type { Column } from '../ui/DataTable'
import type { AdminNotification } from '../../types/notification'

interface NotificationTableProps {
  notifications: AdminNotification[]
  onView: (notification: AdminNotification) => void
  onDelete: (notification: AdminNotification) => void
}

const dateFormatter = new Intl.DateTimeFormat('vi-VN', {
  timeZone: 'Asia/Ho_Chi_Minh',
  day: '2-digit', month: '2-digit', year: 'numeric',
  hour: '2-digit', minute: '2-digit', hour12: false,
})

export default function NotificationTable({ notifications, onView, onDelete }: NotificationTableProps) {
  const columns: Column<AdminNotification>[] = [
    {
      key: 'title', header: 'Tiêu đề',
      render: (item) => <span className="font-medium text-ink">{item.title}</span>,
    },
    {
      key: 'recipient', header: 'Người nhận',
      render: (item) => item.targetType === 'ALL'
        ? 'Tất cả người dùng'
        : `${item.recipientCount.toLocaleString('vi-VN')} người dùng`,
    },
    {
      key: 'sentAt', header: 'Thời gian',
      render: (item) => dateFormatter.format(new Date(item.sentAt)),
    },
    {
      key: 'status', header: 'Trạng thái',
      render: () => <Badge variant="success" dot>Đã gửi</Badge>,
    },
    {
      key: 'actions', header: 'Thao tác',
      render: (item) => (
        <div className="flex items-center gap-2">
          <button type="button" title="Xem chi tiết"
            aria-label={`Xem ${item.title}`} onClick={() => onView(item)}
            className="flex size-9 items-center justify-center rounded-control text-brand hover:bg-brand-subtle">
            <Eye size={18} />
          </button>
          <button type="button" title="Xóa lịch sử"
            aria-label={`Xóa ${item.title}`} onClick={() => onDelete(item)}
            className="flex size-9 items-center justify-center rounded-control text-danger hover:bg-danger-bg">
            <Trash2 size={18} />
          </button>
        </div>
      ),
    },
  ]

  return <DataTable columns={columns} data={notifications}
    rowKey={(item) => item.id} emptyMessage="Không tìm thấy thông báo phù hợp." />
}
