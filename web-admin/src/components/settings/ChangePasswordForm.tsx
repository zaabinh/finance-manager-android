
import { useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { ShieldCheck, LockKeyhole, CheckCircle2, LoaderCircle } from 'lucide-react'
import Card from '../ui/Card'
import Input from '../ui/Input'
import Button from '../ui/Button'
import { useAuth } from '../../hooks/useAuth'
import { getApiErrorMessage } from '../../utils/apiError'

export default function ChangePasswordForm() {
  const { changePassword } = useAuth()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [isSubmitting, setIsSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const submitting = useRef(false)

  const rules = [
    { label: 'Từ 8 đến 64 ký tự', valid: newPassword.length >= 8 && newPassword.length <= 64 },
    { label: 'Có ít nhất một chữ in hoa', valid: /[A-Z]/.test(newPassword) },
    { label: 'Có ít nhất một chữ in thường', valid: /[a-z]/.test(newPassword) },
    { label: 'Có ít nhất một chữ số', valid: /[0-9]/.test(newPassword) },
    { label: 'Có ít nhất một ký tự đặc biệt', valid: /[^\p{L}\p{N}\s]/u.test(newPassword) },
    { label: 'Không vượt quá 72 byte UTF-8', valid: newPassword.length > 0 && new TextEncoder().encode(newPassword).length <= 72 },
    { label: 'Không chứa ký tự điều khiển', valid: newPassword.length > 0 && !/\p{Cc}/u.test(newPassword) },
  ]

  function resetForm() {
    setCurrentPassword('')
    setNewPassword('')
    setConfirmPassword('')
    setShowPassword(false)
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current) return

    setError('')
    setSuccess('')

    if (!currentPassword.trim()) {
      setError('Vui lòng nhập mật khẩu hiện tại.')
      return
    }

    if (!rules.every((rule) => rule.valid)) {
      setError('Mật khẩu mới chưa đáp ứng yêu cầu bảo mật.')
      return
    }

    if (newPassword === currentPassword) {
      setError('Mật khẩu mới phải khác mật khẩu hiện tại.')
      return
    }

    if (newPassword !== confirmPassword) {
      setError('Mật khẩu xác nhận không khớp.')
      return
    }

    submitting.current = true
    setIsSubmitting(true)

    try {
      await changePassword({ currentPassword, newPassword })
      resetForm()
      setSuccess('Đổi mật khẩu thành công.')
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      submitting.current = false
      setIsSubmitting(false)
    }
  }

  return (
    <Card className="space-y-5 p-6">
      <div className="flex items-center gap-3 border-b border-line pb-4">
        <ShieldCheck size={22} className="text-brand" />
        <h2 className="text-lg font-semibold text-ink">Bảo mật tài khoản</h2>
      </div>

      <form onSubmit={handleSubmit} className="space-y-5">
        <Input label="Mật khẩu hiện tại"
          type={showPassword ? 'text' : 'password'}
          autoComplete="current-password"
          value={currentPassword} maxLength={128}
          disabled={isSubmitting}
          placeholder="Nhập mật khẩu hiện tại"
          onChange={(event) => setCurrentPassword(event.target.value)} />

        <Input label="Mật khẩu mới"
          type={showPassword ? 'text' : 'password'}
          autoComplete="new-password"
          value={newPassword} maxLength={64}
          disabled={isSubmitting}
          placeholder="Nhập mật khẩu mới"
          onChange={(event) => setNewPassword(event.target.value)} />

        <div className="space-y-2 rounded-control bg-surface-alt p-4">
          <p className="mb-3 text-sm font-medium text-ink">Yêu cầu mật khẩu</p>
          {rules.map((rule) => (
            <div key={rule.label} className={`flex items-center gap-2 text-xs ${rule.valid ? 'text-success' : 'text-ink-secondary'}`}>
              {rule.valid
                ? <CheckCircle2 size={15} />
                : <span className="size-3.5 rounded-full border border-line-strong" />}
              {rule.label}
            </div>
          ))}
        </div>

        <Input label="Xác nhận mật khẩu mới"
          type={showPassword ? 'text' : 'password'}
          autoComplete="new-password"
          value={confirmPassword} maxLength={64}
          disabled={isSubmitting}
          placeholder="Nhập lại mật khẩu mới"
          onChange={(event) => setConfirmPassword(event.target.value)}
          error={confirmPassword && confirmPassword !== newPassword ? 'Mật khẩu không khớp.' : undefined} />

        <label className="flex cursor-pointer items-center gap-2 text-sm text-ink-secondary">
          <input type="checkbox" checked={showPassword} disabled={isSubmitting}
            onChange={(event) => setShowPassword(event.target.checked)}
            className="size-4 accent-brand" />
          Hiển thị mật khẩu
        </label>

        <p className="rounded-control bg-warning-bg p-3 text-sm text-warning">
          Sau khi đổi mật khẩu, các phiên đăng nhập cũ sẽ bị thu hồi.
        </p>

        {error && (
          <p role="alert" className="rounded-control bg-danger-bg p-3 text-sm text-danger">{error}</p>
        )}

        {success && (
          <p role="status" className="rounded-control bg-success-bg p-3 text-sm text-success">{success}</p>
        )}

        <div className="flex justify-end gap-3 border-t border-line pt-4">
          <Button type="button" variant="secondary" disabled={isSubmitting}
            onClick={() => { resetForm(); setError(''); setSuccess('') }}>
            Nhập lại
          </Button>
          <Button type="submit" disabled={isSubmitting}>
            {isSubmitting ? <LoaderCircle size={18} className="animate-spin" /> : <LockKeyhole size={18} />}
            {isSubmitting ? 'Đang xử lý...' : 'Đổi mật khẩu'}
          </Button>
        </div>
      </form>
    </Card>
  )
}
