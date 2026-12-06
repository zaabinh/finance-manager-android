
import {
  Users,
  ArrowLeftRight,
  Wallet,
  Layers,
  TrendingUp,
  TrendingDown,
  Minus,
} from 'lucide-react'

import Card from '../ui/Card'

import type {
  DashboardStatistics,
  MonthlyGrowth,
  GrowthMetric,
} from '../../types/dashboard'

interface StatisticsCardsProps {
  statistics: DashboardStatistics
  monthlyGrowth: MonthlyGrowth
}

const numberFormatter = new Intl.NumberFormat('vi-VN')

const percentageFormatter = new Intl.NumberFormat('vi-VN', {
  maximumFractionDigits: 1,
  signDisplay: 'exceptZero',
})

function GrowthIndicator({
  growth,
}: {
  growth: GrowthMetric
}) {
  const { current, previous, percentage } = growth

  const TrendIcon =
    percentage === null || percentage === 0
      ? Minus
      : percentage > 0
        ? TrendingUp
        : TrendingDown

  const colorClass =
    percentage === null || percentage === 0
      ? 'text-ink-secondary'
      : percentage > 0
        ? 'text-success'
        : 'text-danger'

  return (
    <div
      className="mt-2 flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs"
      title={`Kỳ này: ${numberFormatter.format(current)} | Cùng kỳ tháng trước: ${numberFormatter.format(previous)}`}
    >
      <span
        className={`inline-flex items-center gap-1 font-semibold ${colorClass}`}
      >
        <TrendIcon size={14} />

        {percentage === null
          ? 'Chưa có kỳ đối chiếu'
          : `${percentageFormatter.format(percentage)}%`}
      </span>

      {percentage !== null && (
        <span className="text-ink-secondary">
          so với cùng kỳ tháng trước
        </span>
      )}
    </div>
  )
}

export default function StatisticsCards({
  statistics,
  monthlyGrowth,
}: StatisticsCardsProps) {
  const items = [
    {
      title: 'Người dùng',
      value: statistics.totalUsers,
      icon: Users,
      growth: monthlyGrowth.users,
    },
    {
      title: 'Giao dịch',
      value: statistics.totalTransactions,
      icon: ArrowLeftRight,
      growth: monthlyGrowth.transactions,
    },
    {
      title: 'Ví',
      value: statistics.totalWallets,
      icon: Wallet,
      growth: monthlyGrowth.wallets,
    },
    {
      title: 'Danh mục',
      value: statistics.totalCategories,
      icon: Layers,
      growth: monthlyGrowth.categories,
    },
  ]

  return (
    <div className="grid grid-cols-1 gap-5 sm:grid-cols-2 xl:grid-cols-4">
      {items.map((item) => {
        const Icon = item.icon

        return (
          <Card
            key={item.title}
            className="min-w-0 p-5"
          >
            <div className="flex items-center gap-3">
              <div className="flex size-11 shrink-0 items-center justify-center rounded-control bg-brand-subtle text-brand">
                <Icon size={22} />
              </div>

              <p className="text-sm font-medium text-ink-secondary">
                {item.title}
              </p>
            </div>

            <p className="mt-4 text-3xl font-bold tabular-nums text-ink">
              {numberFormatter.format(item.value)}
            </p>

            <GrowthIndicator growth={item.growth} />
          </Card>
        )
      })}
    </div>
  )
}
