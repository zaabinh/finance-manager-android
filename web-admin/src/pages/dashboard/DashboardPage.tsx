import { useState } from 'react'
import type { DashboardPeriod } from '../../types/dashboard'
import {
  AlertCircle,
  LoaderCircle,
  RefreshCw,
} from 'lucide-react'

import Button from '../../components/ui/Button'
import Card from '../../components/ui/Card'

import StatisticsCards from '../../components/dashboard/StatisticsCards'
import TransactionChart from '../../components/dashboard/TransactionChart'
import OcrStatistics from '../../components/dashboard/OcrStatistics'
import RecentUsersTable from '../../components/dashboard/RecentUsersTable'

import { useAuth } from '../../hooks/useAuth'
import { useDashboard } from '../../hooks/useDashboard'
import { getApiErrorMessage } from '../../utils/apiError'

const dateTimeFormatter = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  timeZone: 'Asia/Ho_Chi_Minh',
})

export default function DashboardPage() {
  const { user } = useAuth()
  const [period, setPeriod] =
  useState<DashboardPeriod>('7d')

  const {
  data,
  error,
  isPending,
  isError,
  isFetching,
  isPlaceholderData,
  refetch,
} = useDashboard(period)

  const displayName =
    user?.displayName?.trim() ||
    user?.username ||
    'Quản trị viên'

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-3xl font-bold text-ink">
            Tổng quan hệ thống
          </h1>

          <p className="mt-2 text-ink-secondary">
            Chào mừng bạn, {displayName}
          </p>
        </div>

        <Button
          variant="secondary"
          disabled={isFetching}
          onClick={() => void refetch()}
        >
          <RefreshCw
            size={16}
            className={isFetching ? 'animate-spin' : ''}
          />

          {isFetching ? 'Đang cập nhật...' : 'Làm mới'}
        </Button>
      </div>

      {isPending ? (
        <Card className="flex min-h-80 flex-col items-center justify-center gap-4 p-8">
          <LoaderCircle
            size={36}
            className="animate-spin text-brand"
          />

          <p className="text-sm text-ink-secondary">
            Đang tải dữ liệu tổng quan...
          </p>
        </Card>
      ) : isError && !data ? (
        <Card className="flex min-h-80 flex-col items-center justify-center gap-4 p-8 text-center">
          <AlertCircle
            size={40}
            className="text-danger"
          />

          <h2 className="text-lg font-semibold text-ink">
            Không thể tải dữ liệu
          </h2>

          <p className="text-sm text-ink-secondary">
            {getApiErrorMessage(error)}
          </p>

          <Button
            variant="primary"
            disabled={isFetching}
            onClick={() => void refetch()}
          >
            <RefreshCw size={16} />
            Thử lại
          </Button>
        </Card>
      ) : data ? (
        <>
          {isError && (
            <div
              role="alert"
              className="flex items-center gap-3 rounded-control border border-line bg-warning-bg p-4 text-sm text-warning"
            >
              <AlertCircle
                size={20}
                className="shrink-0"
              />

              <p>
                Không thể cập nhật dữ liệu mới.
                Đang hiển thị dữ liệu từ lần tải trước.
              </p>
            </div>
          )}

          <StatisticsCards
          statistics={data.statistics}
          monthlyGrowth={data.monthlyGrowth}
          />

          <div className="grid grid-cols-1 items-stretch gap-5 xl:grid-cols-5">
            <div className="min-w-0 xl:col-span-3">
              <TransactionChart
              transactions={data.transactions}
              period={period}
              onPeriodChange={setPeriod}
              isPeriodLoading={isPlaceholderData}
              />
            </div>

            <div className="min-w-0 xl:col-span-2">
              <OcrStatistics ocr={data.ocr} />
            </div>
          </div>

          <RecentUsersTable users={data.recentUsers} />

          <p className="text-right text-xs text-ink-secondary">
            Cập nhật lần cuối:{' '}
            {dateTimeFormatter.format(
              new Date(data.updatedAt)
            )}
          </p>
        </>
      ) : null}
    </div>
  )
}
