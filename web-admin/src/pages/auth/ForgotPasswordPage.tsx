
import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, Navigate } from 'react-router-dom'
import { Mail, LockKeyhole, ArrowLeft, CheckCircle2, LoaderCircle } from 'lucide-react'
import logoMark from '../../assets/logo-mark.svg'
import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Input from '../../components/ui/Input'
import { authApi } from '../../api/authApi'
import { useAuth } from '../../hooks/useAuth'
import { getApiErrorMessage } from '../../utils/apiError'

type Step = 'email' | 'reset' | 'success'

export default function ForgotPasswordPage() {
  const { isAuthenticated, isInitializing } = useAuth()
  const [step, setStep] = useState<Step>('email')
  const [email, setEmail] = useState('')
  const [otp, setOtp] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [isLoading, setIsLoading] = useState(false)
  const [cooldown, setCooldown] = useState(0)
  const [error, setError] = useState('')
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

  useEffect(() => {
    if (cooldown === 0) return
    const timer = window.setTimeout(() => {
      setCooldown((previous) => Math.max(0, previous - 1))
    }, 1000)
    return () => window.clearTimeout(timer)
  }, [cooldown])

  async function requestCode() {
    if (submitting.current || cooldown > 0) return

    if (!email.trim()) {
      setError('Vui lòng nhập địa chỉ email.')
      return
    }

    submitting.current = true
    setIsLoading(true)
    setError('')

    try {
      await authApi.forgotPassword({ email: email.trim() })
      setEmail(email.trim())
      setOtp('')
      setCooldown(60)
      setStep('reset')
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      submitting.current = false
      setIsLoading(false)
    }
  }

  async function handleResetPassword(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (submitting.current) return

    setError('')

    if (!/^[0-9]{4}$/.test(otp)) {
      setError('Vui lòng nhập mã OTP gồm 4 chữ số.')
      return
    }

    if (!rules.every((rule) => rule.valid)) {
      setError('Mật khẩu mới chưa đáp ứng yêu cầu bảo mật.')
      return
    }

    if (newPassword !== confirmPassword) {
      setError('Mật khẩu xác nhận không khớp.')
      return
    }

    submitting.current = true
    setIsLoading(true)

    try {
      await authApi.resetPassword({ email, otp, newPassword })
      setOtp('')
      setNewPassword('')
      setConfirmPassword('')
      setShowPassword(false)
      setCooldown(0)
      setStep('success')
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      submitting.current = false
      setIsLoading(false)
    }
  }

  function handleChangeEmail() {
    setOtp('')
    setNewPassword('')
    setConfirmPassword('')
    setShowPassword(false)
    setError('')
    setStep('email')
  }

  if (isInitializing) {
    return (
      <div className="flex min-h-screen flex-col items-center justify-center gap-3 bg-canvas">
        <LoaderCircle className="size-8 animate-spin text-brand" />
        <p className="text-sm text-ink-secondary">Đang kiểm tra phiên đăng nhập...</p>
      </div>
    )
  }

  if (isAuthenticated) {
    return <Navigate to="/dashboard" replace />
  }

  return (
    <main className="flex min-h-screen flex-col items-center justify-center bg-canvas px-4 py-10">
      <Card className="w-full max-w-md p-8">
        <div className="mb-8 flex flex-col items-center">
          <img src={logoMark} alt="Logo Đồng" className="mb-4 size-24 object-contain" />
          <h1 className="text-3xl font-bold text-brand">Đồng</h1>
          <p className="mt-1 text-xs font-semibold tracking-widest text-ink-secondary">
            ADMIN PORTAL
          </p>
        </div>

        {error && (
          <p role="alert" className="mb-5 rounded-control bg-danger-bg p-4 text-sm text-danger">
            {error}
          </p>
        )}

        {step === 'email' && (
          <>
            <div className="mb-6 text-center">
              <h2 className="text-2xl font-bold text-ink">Quên mật khẩu</h2>
              <p className="mt-2 text-sm text-ink-secondary">
                Nhập email tài khoản để nhận mã xác thực.
              </p>
            </div>

            <form className="space-y-5" onSubmit={(event) => {
              event.preventDefault()
              void requestCode()
            }}>
              <Input label="Email" type="email" value={email}
                placeholder="Nhập địa chỉ email"
                leftIcon={<Mail size={18} />}
                autoComplete="email" maxLength={254}
                disabled={isLoading} required
                onChange={(event) => setEmail(event.target.value)} />

              <Button type="submit" size="lg" className="w-full"
                disabled={isLoading || cooldown > 0}>
                {isLoading ? <LoaderCircle size={20} className="animate-spin" /> : <Mail size={18} />}
                {isLoading ? 'Đang xử lý...' : cooldown > 0 ? `Gửi mã sau ${cooldown}s` : 'Gửi mã OTP'}
              </Button>
            </form>
          </>
        )}

        {step === 'reset' && (
          <>
            <div className="mb-6 text-center">
              <h2 className="text-2xl font-bold text-ink">Đặt lại mật khẩu</h2>
              <p className="mt-2 text-sm text-ink-secondary">
                Nếu email đủ điều kiện, bạn sẽ nhận được mã xác thực.
              </p>
              <p className="mt-2 break-all text-sm font-medium text-brand">{email}</p>
              <button type="button" disabled={isLoading}
                onClick={handleChangeEmail}
                className="mt-2 text-xs font-medium text-brand hover:underline">
                Thay đổi email
              </button>
            </div>

            <form onSubmit={handleResetPassword} className="space-y-5">
              <Input label="Mã xác thực OTP" value={otp}
                placeholder="Nhập 4 chữ số"
                inputMode="numeric" autoComplete="one-time-code"
                maxLength={4} disabled={isLoading}
                onChange={(event) => setOtp(event.target.value.replace(/\D/g, '').slice(0, 4))} />

              <div className="text-right">
                <button type="button" disabled={isLoading || cooldown > 0}
                  onClick={() => void requestCode()}
                  className="text-sm font-medium text-brand hover:underline disabled:text-ink-disabled disabled:no-underline">
                  {cooldown > 0 ? `Gửi lại mã sau ${cooldown}s` : 'Gửi lại mã OTP'}
                </button>
              </div>

              <Input label="Mật khẩu mới"
                type={showPassword ? 'text' : 'password'}
                placeholder="Nhập mật khẩu mới"
                leftIcon={<LockKeyhole size={18} />}
                autoComplete="new-password"
                value={newPassword} maxLength={64} disabled={isLoading}
                onChange={(event) => setNewPassword(event.target.value)} />

              <div className="space-y-2 rounded-control bg-surface-alt p-4">
                <p className="text-sm font-medium text-ink">Yêu cầu mật khẩu</p>
                {rules.map((rule) => (
                  <div key={rule.label}
                    className={`flex items-center gap-2 text-xs ${rule.valid ? 'text-success' : 'text-ink-secondary'}`}>
                    {rule.valid ? <CheckCircle2 size={15} /> : <span className="size-3.5 rounded-full border border-line-strong" />}
                    {rule.label}
                  </div>
                ))}
              </div>

              <Input label="Xác nhận mật khẩu mới"
                type={showPassword ? 'text' : 'password'}
                placeholder="Nhập lại mật khẩu mới"
                leftIcon={<LockKeyhole size={18} />}
                autoComplete="new-password"
                value={confirmPassword} maxLength={64} disabled={isLoading}
                onChange={(event) => setConfirmPassword(event.target.value)}
                error={confirmPassword && confirmPassword !== newPassword ? 'Mật khẩu không khớp.' : undefined} />

              <label className="flex cursor-pointer items-center gap-2 text-sm text-ink-secondary">
                <input type="checkbox" checked={showPassword} disabled={isLoading}
                  onChange={(event) => setShowPassword(event.target.checked)}
                  className="size-4 accent-brand" />
                Hiển thị mật khẩu
              </label>

              <Button type="submit" size="lg" className="w-full" disabled={isLoading}>
                {isLoading ? <LoaderCircle size={20} className="animate-spin" /> : <LockKeyhole size={18} />}
                {isLoading ? 'Đang xử lý...' : 'Đặt lại mật khẩu'}
              </Button>
            </form>
          </>
        )}

        {step === 'success' && (
          <div className="space-y-5 text-center">
            <div className="mx-auto flex size-16 items-center justify-center rounded-full bg-success-bg text-success">
              <CheckCircle2 size={36} />
            </div>
            <h2 className="text-2xl font-bold text-ink">Đặt lại mật khẩu thành công</h2>
            <p className="text-sm text-ink-secondary">
              Bạn có thể đăng nhập lại bằng mật khẩu mới.
            </p>
            <Link to="/login" replace
              className="block rounded-control bg-brand px-4 py-3 font-medium text-white hover:bg-brand-pressed">
              Đăng nhập
            </Link>
          </div>
        )}

        {step !== 'success' && (
          <div className="mt-8 border-t border-line pt-5">
            <Link to="/login"
              className="flex items-center justify-center gap-2 text-sm font-medium text-brand hover:underline">
              <ArrowLeft size={16} />
              Quay lại đăng nhập
            </Link>
          </div>
        )}
      </Card>

      <p className="mt-6 text-xs text-ink-secondary">© 2026 Đồng — FinTrack</p>
    </main>
  )
}
