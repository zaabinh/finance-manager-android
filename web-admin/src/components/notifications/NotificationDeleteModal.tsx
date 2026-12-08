
import { useState } from 'react'
import { Bell, Trash2, LoaderCircle } from 'lucide-react'
import Modal from '../ui/Modal'
import Button from '../ui/Button'
import { getApiErrorMessage } from '../../utils/apiError'
import type { AdminNotification } from '../../types/notification'

interface NotificationDeleteModalProps {
  notification: AdminNotification
  onClose: () => void
  onConfirm: () => Promise<void>
}

export default function NotificationDeleteModal({ notification, onClose, onConfirm }: NotificationDeleteModalProps) {
  const [isDeleting, setIsDeleting] = useState(false)
  const [error, setError] = useState('')

  async function handleDelete() {
    if (isDeleting) return
    setIsDeleting(true)
    setError('')
    try {
      await onConfirm()
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      setIsDeleting(false)
    }
  }

  return (
    <Modal open title="Xóa lịch sử thông báo" onClose={() => { if (!isDeleting) onClose() }}>
      <div className="space-y-4">
        <p className="text-sm text-ink-secondary">
          Bạn có chắc chắn muốn xóa thông báo này khỏi lịch sử không?
        </p>
        <div className="flex items-center gap-3 rounded-control border border-line p-4">
          <div className="flex size-10 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-brand">
            <Bell size={20} />
          </div>
          <div className="min-w-0">
            <p className="break-words font-semibold text-ink">{notification.title}</p>
            <p className="text-sm text-ink-secondary">
              Đã gửi đến {notification.recipientCount.toLocaleString('vi-VN')} người dùng
            </p>
          </div>
        </div>
        <p className="rounded-control bg-warning-bg p-3 text-sm text-warning">
          Thao tác này chỉ xóa lịch sử quản lý, không thu hồi thông báo đã gửi đến người dùng.
        </p>
        {error && <p role="alert" className="rounded-control bg-danger-bg p-3 text-sm text-danger">{error}</p>}
        <div className="flex justify-end gap-3 border-t border-line pt-4">
          <Button variant="secondary" disabled={isDeleting} onClick={onClose}>Hủy</Button>
          <Button variant="danger" disabled={isDeleting} onClick={() => void handleDelete()}>
            {isDeleting ? <LoaderCircle size={18} className="animate-spin" /> : <Trash2 size={18} />}
            Xóa lịch sử
          </Button>
        </div>
      </div>
    </Modal>
  )
}
