
import { Check } from 'lucide-react'
import Modal from '../ui/Modal'
import Button from '../ui/Button'
import type { AdminNotification } from '../../types/notification'

interface NotificationSuccessModalProps {
  notification: AdminNotification
  onClose: () => void
}

export default function NotificationSuccessModal({ notification, onClose }: NotificationSuccessModalProps) {
  return (
    <Modal open title="Gửi thông báo thành công" onClose={onClose}>
      <div className="flex flex-col items-center gap-5 py-6 text-center">
        <div className="flex size-16 items-center justify-center rounded-full bg-success-bg text-success">
          <Check size={32} strokeWidth={3} />
        </div>
        <p className="text-sm text-ink-secondary">
          Thông báo đã được gửi đến {notification.recipientCount.toLocaleString('vi-VN')} người dùng trong hệ thống.
        </p>
        <Button onClick={onClose}>Đóng</Button>
      </div>
    </Modal>
  )
}
