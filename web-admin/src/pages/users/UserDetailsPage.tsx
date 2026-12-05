
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'

import {
  ArrowLeft,
  ArrowLeftRight,
  Wallet,
  Layers,
  UserRound,
  LoaderCircle,
  AlertCircle,
  RefreshCw,
} from 'lucide-react'

import Card from '../../components/ui/Card'
import Badge from '../../components/ui/Badge'
import Button from '../../components/ui/Button'

import RecentActivities from '../../components/users/RecentActivities'

import { useUserDetails } from '../../hooks/useUserDetails'
import { getApiErrorMessage } from '../../utils/apiError'

type DetailTab = 'activities' | 'details'

const statusConfig = {
  ACTIVE: {
    label: 'Hoạt động',
    variant: 'success',
  },
  LOCKED: {
    label: 'Bị khóa',
    variant: 'warning',
  },
  DISABLED: {
    label: 'Vô hiệu hóa',
    variant: 'danger',
  },
} as const

const numberFormatter = new Intl.NumberFormat('vi-VN')

const dateFormatter = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  timeZone: 'Asia/Ho_Chi_Minh',
})

const dateTimeFormatter = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: 'Asia/Ho_Chi_Minh',
})

export default function UserDetailsPage() {
  const { id = '' } = useParams<{ id: string }>()

  const [activeTab, setActiveTab] =
    useState<DetailTab>('activities')

  const {
    data: user,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
  } = useUserDetails(id)

  const statistics = user
    ? [
        {
          label: 'Giao dịch',
          value: user.totalTransactions,
          icon: ArrowLeftRight,
          className: 'bg-blue-50 text-blue-600',
        },
        {
          label: 'Ví',
          value: user.totalWallets,
          icon: Wallet,
          className: 'bg-amber-50 text-amber-600',
        },
        {
          label: 'Danh mục',
          value: user.totalCategories,
          icon: Layers,
          className: 'bg-purple-50 text-purple-600',
        },
      ]
    : []

  return (
    <div className="space-y-6">
      <Link
        to="/users"
        className="inline-flex items-center gap-2 text-sm font-medium text-brand hover:underline"
      >
        <ArrowLeft size={18} />
        Quay lại danh sách người dùng
      </Link>

      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-ink">
            Chi tiết người dùng
          </h1>

          <p className="mt-2 text-sm text-ink-secondary">
            Xem thông tin tài khoản và thống kê hoạt động
          </p>
        </div>

        <Button
          variant="secondary"
          disabled={isFetching || !id}
          onClick={() => void refetch()}
        >
          <RefreshCw
            size={17}
            className={isFetching ? 'animate-spin' : ''}
          />

          Làm mới thông tin
        </Button>
      </div>

      {!id ? (
        <Card className="p-6 text-center text-danger">
          ID người dùng không hợp lệ.
        </Card>
      ) : isPending ? (
        <Card className="flex min-h-64 flex-col items-center justify-center gap-3 p-6">
          <LoaderCircle
            size={32}
            className="animate-spin text-brand"
          />

          <p className="text-sm text-ink-secondary">
            Đang tải thông tin người dùng...
          </p>
        </Card>
      ) : isError ? (
        <Card className="flex min-h-64 flex-col items-center justify-center gap-3 p-6 text-center">
          <div className="flex size-12 items-center justify-center rounded-full bg-danger-bg text-danger">
            <AlertCircle size={24} />
          </div>

          <h2 className="font-semibold text-ink">
            Không thể tải thông tin người dùng
          </h2>

          <p className="text-sm text-ink-secondary">
            {getApiErrorMessage(error)}
          </p>

          <Button
            variant="secondary"
            onClick={() => void refetch()}
          >
            Thử lại
          </Button>
        </Card>
      ) : user ? (
        <>
          <Card className="p-6">
            <div className="flex flex-wrap items-center gap-5">
              <div className="flex size-24 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-brand">
                <UserRound size={42} />
              </div>

              <div className="min-w-0 flex-1">
                <h2 className="text-2xl font-bold text-ink">
                  {user.displayName?.trim() ||
                    user.username}
                </h2>

                <p className="mt-1 text-sm text-ink-secondary">
                  @{user.username}
                </p>

                <p className="mt-1 break-all text-sm text-ink-secondary">
                  {user.email}
                </p>

                <p className="mt-2 text-xs text-ink-secondary">
                  Tham gia:{' '}
                  {dateFormatter.format(
                    new Date(user.createdAt)
                  )}
                </p>
              </div>

              <Badge
                variant={statusConfig[user.status].variant}
                dot
              >
                {statusConfig[user.status].label}
              </Badge>
            </div>
          </Card>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            {statistics.map((item) => {
              const Icon = item.icon

              return (
                <Card
                  key={item.label}
                  className="p-5"
                >
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex size-11 items-center justify-center rounded-control ${item.className}`}
                    >
                      <Icon size={22} />
                    </div>

                    <p className="text-sm font-medium text-ink-secondary">
                      {item.label}
                    </p>
                  </div>

                  <p className="mt-4 text-3xl font-bold tabular-nums text-ink">
                    {numberFormatter.format(item.value)}
                  </p>
                </Card>
              )
            })}
          </div>

          <Card className="min-h-96 p-5">
            <div className="flex gap-6 border-b border-line">
              <button
                type="button"
                aria-pressed={activeTab === 'activities'}
                onClick={() => setActiveTab('activities')}
                className={`border-b-2 px-1 pb-3 text-sm font-semibold transition-colors ${
                  activeTab === 'activities'
                    ? 'border-brand text-brand'
                    : 'border-transparent text-ink-secondary hover:text-brand'
                }`}
              >
                Hoạt động gần đây
              </button>

              <button
                type="button"
                aria-pressed={activeTab === 'details'}
                onClick={() => setActiveTab('details')}
                className={`border-b-2 px-1 pb-3 text-sm font-semibold transition-colors ${
                  activeTab === 'details'
                    ? 'border-brand text-brand'
                    : 'border-transparent text-ink-secondary hover:text-brand'
                }`}
              >
                Thông tin chi tiết
              </button>
            </div>

            <div className="pt-5">
              {activeTab === 'activities' ? (
                <RecentActivities userId={user.id} />
              ) : (
                <div className="grid grid-cols-1 gap-6 sm:grid-cols-2">
                  <div>
                    <p className="text-sm text-ink-secondary">
                      Họ và tên
                    </p>

                    <p className="mt-1 font-medium text-ink">
                      {user.displayName?.trim() ||
                        user.username}
                    </p>
                  </div>

                  <div>
                    <p className="text-sm text-ink-secondary">
                      Tên đăng nhập
                    </p>

                    <p className="mt-1 font-medium text-ink">
                      {user.username}
                    </p>
                  </div>

                  <div>
                    <p className="text-sm text-ink-secondary">
                      Email
                    </p>

                    <p className="mt-1 break-all font-medium text-ink">
                      {user.email}
                    </p>
                  </div>

                  <div>
                    <p className="mb-2 text-sm text-ink-secondary">
                      Trạng thái tài khoản
                    </p>

                    <Badge
                      variant={statusConfig[user.status].variant}
                      dot
                    >
                      {statusConfig[user.status].label}
                    </Badge>
                  </div>

                  <div>
                    <p className="text-sm text-ink-secondary">
                      Ngày đăng ký
                    </p>

                    <p className="mt-1 font-medium text-ink">
                      {dateFormatter.format(
                        new Date(user.createdAt)
                      )}
                    </p>
                  </div>

                  <div>
                    <p className="text-sm text-ink-secondary">
                      Cập nhật lần cuối
                    </p>

                    <p className="mt-1 font-medium text-ink">
                      {dateTimeFormatter.format(
                        new Date(user.updatedAt)
                      )}
                    </p>
                  </div>

                  <div>
                    <p className="mb-2 text-sm text-ink-secondary">
                      Xác thực email
                    </p>

                    <Badge
                      variant={
                        user.emailVerified
                          ? 'success'
                          : 'warning'
                      }
                    >
                      {user.emailVerified
                        ? 'Đã xác thực'
                        : 'Chưa xác thực'}
                    </Badge>
                  </div>

                  <div>
                    <p className="mb-2 text-sm text-ink-secondary">
                      Thiết lập tài khoản
                    </p>

                    <Badge
                      variant={
                        user.onboardingCompleted
                          ? 'success'
                          : 'neutral'
                      }
                    >
                      {user.onboardingCompleted
                        ? 'Đã hoàn thành'
                        : 'Chưa hoàn thành'}
                    </Badge>
                  </div>

                  <div className="sm:col-span-2">
                    <p className="text-sm text-ink-secondary">
                      ID người dùng
                    </p>

                    <p className="mt-1 break-all text-sm font-medium text-ink">
                      {user.id}
                    </p>
                  </div>
                </div>
              )}
            </div>
          </Card>
        </>
      ) : null}
    </div>
  )
}
