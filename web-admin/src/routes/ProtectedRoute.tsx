
import type { ReactNode } from 'react'
import { Navigate } from 'react-router-dom'
import { LoaderCircle } from 'lucide-react'

import { useAuth } from '../hooks/useAuth'

interface ProtectedRouteProps {
  children: ReactNode
}

export default function ProtectedRoute({
  children,
}: ProtectedRouteProps) {
  const {
    user,
    isAuthenticated,
    isInitializing,
  } = useAuth()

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

  if (
    !isAuthenticated ||
    user?.role !== 'ADMIN' ||
    user?.status !== 'ACTIVE'
  ) {
    return <Navigate to="/login" replace />
  }

  return children
}
