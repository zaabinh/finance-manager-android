import { lazy, Suspense } from 'react'
import { LoaderCircle } from 'lucide-react'
import { useAuth } from '../hooks/useAuth'
import ProtectedRoute from './ProtectedRoute'
import LoginPage from '../pages/auth/LoginPage'
import {
  Routes,
  Route,
  Navigate,
  Outlet,
  Link,
  useLocation,
  useNavigate,
} from 'react-router-dom'

import AdminLayout from '../layouts/AdminLayout'
import type { SidebarPage } from '../layouts/Sidebar'
const DashboardPage = lazy(() => import('../pages/dashboard/DashboardPage'))
const UserManagementPage = lazy(() => import('../pages/users/UserManagementPage'))
const UserDetailsPage = lazy(() => import('../pages/users/UserDetailsPage'))
const DefaultCategoryPage = lazy(() => import('../pages/categories/DefaultCategoryPage'))
const NotificationPage = lazy(() => import('../pages/notifications/NotificationPage'))
const CreateNotificationPage = lazy(() => import('../pages/notifications/CreateNotificationPage'))
const SettingsPage = lazy(() => import('../pages/settings/SettingsPage'))
const ForgotPasswordPage = lazy(() => import('../pages/auth/ForgotPasswordPage'))

const pagePaths: Record<SidebarPage, string> = {
  dashboard: '/dashboard',
  users: '/users',
  categories: '/categories',
  notifications: '/notifications',
  settings: '/settings',
}

function PageLoading() {
  return (
    <div role="status" className="flex min-h-80 flex-col items-center justify-center gap-3">
      <LoaderCircle size={32} className="animate-spin text-brand" />
      <p className="text-sm text-ink-secondary">Đang tải trang...</p>
    </div>
  )
}

function AdminRouteLayout() {
  const location = useLocation()
  const navigate = useNavigate()
  const { logout } = useAuth()

  const activePage =
    (Object.keys(pagePaths) as SidebarPage[]).find(
      (page) =>
        location.pathname === pagePaths[page] ||
        location.pathname.startsWith(`${pagePaths[page]}/`)
    ) ?? 'dashboard'

  function handleNavigate(page: SidebarPage) {
    navigate(pagePaths[page])
  }

  
async function handleLogout() {
  try {
    await logout()
  } catch {
    alert(
      'Đã đăng xuất trên trình duyệt, nhưng không thể xác nhận thu hồi phiên trên máy chủ.'
    )
  } finally {
    navigate('/login', { replace: true })
  }
}

  return (
    <AdminLayout
      activePage={activePage}
      onNavigate={handleNavigate}
      onLogout={handleLogout}
    >
      <Suspense fallback={<PageLoading />}>
      <Outlet />
      </Suspense>
    </AdminLayout>
  )
}

function NotFoundPage() {
  return (
    <main className="flex min-h-screen flex-col items-center justify-center bg-canvas p-6 text-center">
      <h1 className="text-7xl font-bold text-brand">
        404
      </h1>

      <h2 className="mt-4 text-2xl font-semibold text-ink">
        Không tìm thấy trang
      </h2>

      <p className="mt-2 text-ink-secondary">
        Đường dẫn bạn truy cập không tồn tại.
      </p>

      <Link
        to="/dashboard"
        className="mt-6 rounded-control bg-brand px-6 py-3 font-medium text-white transition-colors hover:bg-brand-pressed"
      >
        Quay về Tổng quan
      </Link>
    </main>
  )
}

export default function AppRoutes() {
  return (
    <Routes>
  <Route path="/login" element={<LoginPage />} />
  <Route
  path="/forgot-password"
  element={
    <Suspense fallback={<PageLoading />}>
      <ForgotPasswordPage />
    </Suspense>
  }
/>

  <Route
  element={
    <ProtectedRoute>
      <AdminRouteLayout />
    </ProtectedRoute>
  }
>
        <Route
          index
          element={<Navigate to="/dashboard" replace />}
        />

        <Route
        path="dashboard"
        element={<DashboardPage />}
        />

        <Route
        path="users"
        element={<UserManagementPage />}
        />

        <Route path="users/:id" element={<UserDetailsPage />} />

        <Route path="categories" element={<DefaultCategoryPage />} />

        <Route path="notifications" element={<NotificationPage />} />
        <Route path="notifications/create" element={<CreateNotificationPage />} />

        <Route path="settings" element={<SettingsPage />} />
      </Route>

      <Route path="*" element={<NotFoundPage />} />
    </Routes>
  )
}
