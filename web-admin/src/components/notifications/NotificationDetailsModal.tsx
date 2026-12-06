
import { LoaderCircle, AlertCircle } from 'lucide-react'
import Modal from '../ui/Modal'
import Button from '../ui/Button'
import Badge from '../ui/Badge'
import { useNotificationDetails } from '../../hooks/useNotifications'
import { getApiErrorMessage } from '../../utils/apiError'

interface NotificationDetailsModalProps {
  id: string
  onClose: () => void
}

export default function NotificationDetailsModal({ id, onClose }: NotificationDetailsModalProps) {
  const { data, error, isPending, isError, refetch } = useNotificationDetails(id)

  return (
    <Modal open title="Chi tiết thông báo" onClose={onClose}>
      <div className="space-y-5">
        {isPending ? (
          <div className="flex justify-center py-10">
            <LoaderCircle size={28} className="animate-spin text-brand" />
          </div>
        ) : isError ? (
          <div className="space-y-3 py-5 text-center">
            <AlertCircle size={28} className="mx-auto text-danger" />
            <p className="text-sm text-danger">{getApiErrorMessage(error)}</p>
            <Button variant="secondary" onClick={() => void refetch()}>Thử lại</Button>
          </div>
        ) : data ? (
          <>
            <div className="flex items-start justify-between gap-3">
              <h2 className="break-words font-semibold text-lg text-ink">{data.title}</h2>
              <Badge variant="success" dot>Đã gửi</Badge>
            </div>
            <div className="space-y-2">
              <p className="text-sm font-medium text-ink-secondary">Nội dung</p>
              <p className="whitespace-pre-wrap break-words rounded-control bg-surface-alt p-4 text-sm text-ink">
                {data.body}
              </p>
            </div>
            <div className="grid grid-cols-2 gap-4 rounded-control border border-line p-4">
              <div>
                <p className="text-xs text-ink-secondary">Đối tượng nhận</p>
                <p className="mt-1 text-sm font-medium text-ink">
                  {data.targetType === 'ALL' ? 'Tất cả người dùng' : 'Người dùng cụ thể'}
                </p>
              </div>
              <div>
                <p className="text-xs text-ink-secondary">Số người nhận</p>
                <p className="mt-1 text-sm font-medium text-ink">{data.recipientCount.toLocaleString('vi-VN')}</p>
              </div>
              <div className="col-span-2">
                <p className="text-xs text-ink-secondary">Thời gian gửi</p>
                <p className="mt-1 text-sm font-medium text-ink">
                  {new Date(data.sentAt).toLocaleString('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh' })}
                </p>
              </div>
            </div>
          </>
        ) : null}
        <div className="flex justify-end border-t border-line pt-4">
          <Button variant="secondary" onClick={onClose}>Đóng</Button>
        </div>
      </div>
    </Modal>
  )
}
