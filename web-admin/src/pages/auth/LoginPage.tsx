
import { useState } from 'react'
import type { FormEvent } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'

import {
  UserRound,
  LockKeyhole,
  ShieldCheck,
  AlertCircle,
  LoaderCircle,
} from 'lucide-react'

import logoMark from '../../assets/logo-mark.svg'

import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'
import Input from '../../components/ui/Input'

import { useAuth } from '../../hooks/useAuth'
import { getApiErrorMessage } from '../../utils/apiError'

export default function LoginPage() {
  const navigate = useNavigate()
  const { login, isAuthenticated, isInitializing,} = useAuth()

  const [usernameOrEmail, setUsernameOrEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [isLoading, setIsLoading] = useState(false)
  const [error, setError] = useState('')

  async function handleSubmit(
    event: FormEvent<HTMLFormElement>
  ) {
    event.preventDefault()

    if (isLoading) return

    setError('')

    if (!usernameOrEmail.trim() || !password) {
      setError('Vui lòng nhập đầy đủ thông tin đăng nhập.')
      return
    }

    setIsLoading(true)

    try {
      await login({
        usernameOrEmail: usernameOrEmail.trim(),
        password,
        rememberMe: false,
      })

      navigate('/dashboard', { replace: true })
    } catch (error) {
      setError(getApiErrorMessage(error))
    } finally {
      setIsLoading(false)
    }
  }

  
if (isInitializing) {
  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-3 bg-canvas">
      <LoaderCircle className="size-8 animate-spin text-brand" />

      <p className="text-sm text-ink-secondary">
        Đang kiểm tra phiên đăng nhập...
      </p>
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
          <img
            src={logoMark}
            alt="Logo Đồng"
            className="mb-4 size-24 object-contain"
          />

          <h1 className="text-3xl font-bold text-brand">
            Đồng
          </h1>

          <p className="mt-1 text-xs font-semibold tracking-widest text-ink-secondary">
            ADMIN PORTAL
          </p>
        </div>

        <div className="mb-6 text-center">
          <h2 className="text-2xl font-bold text-ink">
            Đăng nhập
          </h2>

          <p className="mt-2 text-sm text-ink-secondary">
            Chào mừng bạn đến với hệ thống quản trị Đồng.
          </p>
        </div>

        {error && (
          <div
            role="alert"
            className="mb-5 flex items-start gap-3 rounded-control bg-danger-bg p-4 text-sm text-danger"
          >
            <AlertCircle
              size={20}
              className="shrink-0"
            />

            <span>{error}</span>
          </div>
        )}

        <form
          onSubmit={handleSubmit}
          className="space-y-5"
        >
          <Input
            label="Email hoặc tên đăng nhập"
            placeholder="Nhập email hoặc tên đăng nhập"
            value={usernameOrEmail}
            onChange={(event) =>
              setUsernameOrEmail(event.target.value)
            }
            leftIcon={<UserRound size={18} />}
            autoComplete="username"
            disabled={isLoading}
            maxLength={254}
            required
          />

          <Input
            label="Mật khẩu"
            type={showPassword ? 'text' : 'password'}
            placeholder="Nhập mật khẩu"
            value={password}
            onChange={(event) =>
              setPassword(event.target.value)
            }
            leftIcon={<LockKeyhole size={18} />}
            autoComplete="current-password"
            disabled={isLoading}
            maxLength={256}
            required
          />

          <label className="flex cursor-pointer items-center gap-2 text-sm text-ink-secondary">
            <input
              type="checkbox"
              checked={showPassword}
              onChange={(event) =>
                setShowPassword(event.target.checked)
              }
              className="size-4 accent-brand"
            />

            Hiển thị mật khẩu
          </label>
          <div className="text-right">
            <Link to="/forgot-password"
              className="text-sm font-medium text-brand hover:underline">
              Quên mật khẩu?
            </Link>
          </div>

          <Button
            type="submit"
            size="lg"
            className="w-full"
            disabled={isLoading}
          >
            {isLoading ? (
              <>
                <LoaderCircle
                  size={20}
                  className="animate-spin"
                />

                Đang đăng nhập...
              </>
            ) : (
              'Đăng nhập'
            )}
          </Button>
        </form>

        <div className="mt-8 flex items-center justify-center gap-2 border-t border-line pt-5 text-xs text-ink-secondary">
          <ShieldCheck
            size={18}
            className="shrink-0 text-brand"
          />

          <span>
            Chỉ dành cho quản trị viên hệ thống
          </span>
        </div>

      </Card>

      <p className="mt-6 text-xs text-ink-secondary">
        © 2026 Đồng — FinTrack
      </p>

    </main>
  )
}
