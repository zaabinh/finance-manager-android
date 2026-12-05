
import {
  ArrowLeftRight,
  Wallet,
  Layers,
  LogIn,
  History,
  LoaderCircle,
  AlertCircle,
  RefreshCw,
} from 'lucide-react'

import Button from '../ui/Button'

import { useUserActivities } from '../../hooks/useUserActivities'
import { getApiErrorMessage } from '../../utils/apiError'

import type { UserActivityType } from '../../types/user'

interface RecentActivitiesProps {
  userId: string
}

const activityConfig = {
  TRANSACTION_CREATED: {
    label: 'Thêm giao dịch',
    icon: ArrowLeftRight,
    className: 'bg-blue-50 text-blue-600',
  },

  WALLET_CREATED: {
    label: 'Tạo ví',
    icon: Wallet,
    className: 'bg-amber-50 text-amber-600',
  },

  CATEGORY_CREATED: {
    label: 'Tạo danh mục',
    icon: Layers,
    className: 'bg-purple-50 text-purple-600',
  },

  LOGIN_SESSION: {
    label: 'Phiên đăng nhập',
    icon: LogIn,
    className: 'bg-brand-subtle text-brand',
  },
} satisfies Record<
  UserActivityType,
  {
    label: string
    icon: typeof History
    className: string
  }
>

const dateTimeFormatter = new Intl.DateTimeFormat(
  'vi-VN',
  {
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    timeZone: 'Asia/Ho_Chi_Minh',
  }
)

export default function RecentActivities({
  userId,
}: RecentActivitiesProps) {
  const {
    data,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
  } = useUserActivities(userId)

  if (isPending) {
    return (
      <div className="flex min-h-48 flex-col items-center justify-center gap-3">
        <LoaderCircle
          size={28}
          className="animate-spin text-brand"
        />

        <p className="text-sm text-ink-secondary">
          Đang tải hoạt động gần đây...
        </p>
      </div>
    )
  }

  if (isError) {
    return (
      <div className="flex min-h-48 flex-col items-center justify-center gap-3 text-center">
        <AlertCircle
          size={28}
          className="text-danger"
        />

        <p className="font-medium text-ink">
          Không thể tải hoạt động
        </p>

        <p className="text-sm text-ink-secondary">
          {getApiErrorMessage(error)}
        </p>

        <Button
          variant="secondary"
          onClick={() => void refetch()}
        >
          Thử lại
        </Button>
      </div>
    )
  }

  const activities = data ?? []

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-ink-secondary">
          {activities.length} hoạt động gần nhất
        </p>

        <Button
          variant="ghost"
          size="sm"
          disabled={isFetching}
          onClick={() => void refetch()}
        >
          <RefreshCw
            size={16}
            className={isFetching ? 'animate-spin' : ''}
          />

          Làm mới
        </Button>
      </div>

      {activities.length === 0 ? (
        <div className="flex min-h-48 flex-col items-center justify-center gap-3">
          <div className="flex size-14 items-center justify-center rounded-full bg-surface-alt text-ink-secondary">
            <History size={26} />
          </div>

          <p className="text-sm font-medium text-ink">
            Chưa có hoạt động
          </p>

          <p className="text-sm text-ink-secondary">
            Người dùng chưa có hoạt động được ghi nhận.
          </p>
        </div>
      ) : (
        <div className="divide-y divide-line">
          {activities.map((activity, index) => {
            const config =
              activityConfig[activity.activityType]

            const Icon = config?.icon ?? History

            return (
              <div
                key={`${activity.activityType}-${activity.activityAt}-${index}`}
                className="flex flex-wrap items-center gap-4 py-4"
              >
                <time
                  dateTime={activity.activityAt}
                  className="w-40 shrink-0 text-sm text-ink-secondary"
                >
                  {dateTimeFormatter.format(
                    new Date(activity.activityAt)
                  )}
                </time>

                <div className="flex flex-1 items-center gap-3">
                  <div
                    className={`flex size-9 shrink-0 items-center justify-center rounded-control ${
                      config?.className ??
                      'bg-surface-alt text-ink-secondary'
                    }`}
                  >
                    <Icon size={18} />
                  </div>

                  <span className="text-sm font-medium text-ink">
                    {config?.label ?? 'Hoạt động khác'}
                  </span>
                </div>
              </div>
            )
          })}
        </div>
      )}
    </div>
  )
}
