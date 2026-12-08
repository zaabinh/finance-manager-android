
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { ArrowLeft, Send, LoaderCircle } from 'lucide-react'
import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Input from '../../components/ui/Input'
import RecipientPicker from '../../components/notifications/RecipientPicker'
import NotificationSuccessModal from '../../components/notifications/NotificationSuccessModal'
import { useNotificationMutations } from '../../hooks/useNotifications'
import { getApiErrorMessage } from '../../utils/apiError'
import type { AdminUser } from '../../types/user'
import type {
  AdminNotification,
  NotificationTargetType,
  NotificationRequest,
} from '../../types/notification'

const MAX_TITLE_LENGTH = 300
const MAX_BODY_LENGTH = 500

export default function CreateNotificationPage() {
  const navigate = useNavigate()
  const { sendNotification } = useNotificationMutations()
  const [title, setTitle] = useState('')
  const [body, setBody] = useState('')
  const [targetType, setTargetType] = useState<NotificationTargetType>('ALL')
  const [recipients, setRecipients] = useState<AdminUser[]>([])
  const [error, setError] = useState('')
  const [sentNotification, setSentNotification] = useState<AdminNotification | null>(null)
  const submitting = useRef(false)
  const idempotencyKeys = useRef(new Map<string, string>())
  const isSubmitting = sendNotification.isPending

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current || sentNotification) return

    if (!title.trim() || title.trim().length > MAX_TITLE_LENGTH) {
      setError('Tiêu đề phải từ 1 đến 300 ký tự.')
      return
    }
    if (!body.trim() || body.trim().length > MAX_BODY_LENGTH) {
      setError('Nội dung phải từ 1 đến 500 ký tự.')
      return
    }
    if (targetType === 'SPECIFIC' && recipients.length === 0) {
      setError('Vui lòng chọn ít nhất một người nhận.')
      return
    }

    setError('')
    submitting.current = true
    try {
      const data: NotificationRequest = {
  title: title.trim(),
  body: body.trim(),
  targetType,
  recipientIds: targetType === 'SPECIFIC'
    ? [...new Set(recipients.map((user) => user.id))].sort()
    : [],
}

const fingerprint = JSON.stringify(data)

let idempotencyKey = idempotencyKeys.current.get(fingerprint)

if (!idempotencyKey) {
  idempotencyKey = crypto.randomUUID()
  idempotencyKeys.current.set(fingerprint, idempotencyKey)
}

const result = await sendNotification.mutateAsync({
  data,
  idempotencyKey,
})
      setSentNotification(result)
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      submitting.current = false
    }
  }

  function handleClose() {
    navigate('/notifications', { replace: true })
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center gap-4">
        <Button variant="secondary" disabled={isSubmitting} onClick={handleClose}>
          <ArrowLeft size={18} />
        </Button>
        <div>
          <h1 className="text-3xl font-bold text-ink">Tạo thông báo</h1>
          <p className="mt-2 text-sm text-ink-secondary">Soạn và gửi thông báo đến người dùng</p>
        </div>
      </div>

      <Card className="p-6">
        <form onSubmit={handleSubmit} className="space-y-6">
          <Input label="Tiêu đề" placeholder="Nhập tiêu đề thông báo"
            value={title} maxLength={MAX_TITLE_LENGTH} disabled={isSubmitting}
            onChange={(event) => setTitle(event.target.value)} />

          <div className="space-y-2">
            <label htmlFor="notification-body" className="text-sm font-medium text-ink">Nội dung</label>
            <textarea id="notification-body" rows={6} value={body}
              maxLength={MAX_BODY_LENGTH} disabled={isSubmitting}
              placeholder="Nhập nội dung thông báo..."
              onChange={(event) => setBody(event.target.value)}
              className="w-full resize-y rounded-control border border-line bg-surface p-3 text-sm text-ink outline-none focus:border-brand disabled:opacity-50" />
            <p className="text-right text-xs text-ink-secondary">
              {body.length}/{MAX_BODY_LENGTH}
            </p>
          </div>

          <fieldset disabled={isSubmitting} className="space-y-3">
            <legend className="mb-3 text-sm font-medium text-ink">Đối tượng nhận</legend>
            <label className="flex cursor-pointer items-center gap-3 text-sm text-ink">
              <input type="radio" name="targetType" checked={targetType === 'ALL'}
                onChange={() => setTargetType('ALL')} className="size-4 accent-brand" />
              Tất cả người dùng
            </label>
            <label className="flex cursor-pointer items-center gap-3 text-sm text-ink">
              <input type="radio" name="targetType" checked={targetType === 'SPECIFIC'}
                onChange={() => setTargetType('SPECIFIC')} className="size-4 accent-brand" />
              Người dùng cụ thể
            </label>

            {targetType === 'SPECIFIC' ? (
              <RecipientPicker value={recipients} onChange={setRecipients} disabled={isSubmitting} />
            ) : (
              <p className="rounded-control bg-brand-subtle p-3 text-sm text-brand">
                Thông báo sẽ được gửi đến tất cả người dùng đang hoạt động trong hệ thống.
              </p>
            )}
          </fieldset>

          {error && (
            <p role="alert" className="rounded-control bg-danger-bg p-3 text-sm text-danger">{error}</p>
          )}

          <div className="flex justify-end gap-3 border-t border-line pt-5">
            <Button type="button" variant="secondary" disabled={isSubmitting} onClick={handleClose}>
              Hủy
            </Button>
            <Button type="submit" disabled={isSubmitting || !!sentNotification}>
              {isSubmitting ? <LoaderCircle size={18} className="animate-spin" /> : <Send size={18} />}
              {isSubmitting ? 'Đang gửi...' : 'Gửi thông báo'}
            </Button>
          </div>
        </form>
      </Card>

      {sentNotification && (
        <NotificationSuccessModal notification={sentNotification} onClose={handleClose} />
      )}
    </div>
  )
}
