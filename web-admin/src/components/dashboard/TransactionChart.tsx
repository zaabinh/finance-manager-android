
import { useId } from 'react'
import { LoaderCircle } from 'lucide-react'

import {
  Area,
  AreaChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'

import Card from '../ui/Card'

import type {
  DashboardPeriod,
  TransactionChartData,
} from '../../types/dashboard'

interface TransactionChartProps {
  transactions: TransactionChartData[]
  period: DashboardPeriod
  onPeriodChange: (period: DashboardPeriod) => void
  isPeriodLoading: boolean
}

const numberFormatter = new Intl.NumberFormat('vi-VN')

const chartPeriods: {
  label: string
  value: DashboardPeriod
}[] = [
  { label: '7 ngày', value: '7d' },
  { label: '30 ngày', value: '30d' },
  { label: '3 tháng', value: '3m' },
  { label: '1 năm', value: '1y' },
]

function formatChartDate(
  date: string,
  period: DashboardPeriod
): string {
  const [year, month, day] = date.split('-')

  if (period === '1y') {
    return `${month}/${year}`
  }

  return `${day}/${month}`
}

export default function TransactionChart({
  transactions,
  period,
  onPeriodChange,
  isPeriodLoading,
}: TransactionChartProps) {
  const gradientId = useId()

  const chartData = transactions.map((item) => ({
    ...item,
    label: formatChartDate(item.date, period),
  }))

  const totalTransactions = transactions.reduce(
    (total, item) => total + item.count,
    0
  )

  const periodLabel =
    chartPeriods.find((item) => item.value === period)
      ?.label ?? '7 ngày'

  return (
    <Card className="h-full min-w-0 p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold text-ink">
          Giao dịch theo thời gian
        </h2>

        <div className="flex items-center gap-1 rounded-full bg-surface-alt p-1">
          {chartPeriods.map((item) => (
            <button
              key={item.value}
              type="button"
              aria-pressed={item.value === period}
              onClick={() => onPeriodChange(item.value)}
              className={`whitespace-nowrap rounded-full px-3 py-1.5 text-xs font-medium transition-colors ${
                item.value === period
                  ? 'bg-surface text-ink shadow-sm'
                  : 'text-ink-secondary hover:text-brand'
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>
      </div>

      <div className="mt-6 h-64 w-full min-w-0">
        {isPeriodLoading ? (
          <div className="flex h-full flex-col items-center justify-center gap-3">
            <LoaderCircle
              size={28}
              className="animate-spin text-brand"
            />

            <p className="text-sm text-ink-secondary">
              Đang tải dữ liệu...
            </p>
          </div>
        ) : (
          <ResponsiveContainer
            width="100%"
            height="100%"
          >
            <AreaChart
              data={chartData}
              margin={{
                top: 10,
                right: 12,
                left: -12,
                bottom: 0,
              }}
            >
              <defs>
                <linearGradient
                  id={gradientId}
                  x1="0"
                  y1="0"
                  x2="0"
                  y2="1"
                >
                  <stop
                    offset="0%"
                    stopColor="var(--color-info)"
                    stopOpacity={0.22}
                  />

                  <stop
                    offset="100%"
                    stopColor="var(--color-info)"
                    stopOpacity={0.02}
                  />
                </linearGradient>
              </defs>

              <CartesianGrid
                vertical={false}
                stroke="var(--color-line)"
                strokeDasharray="4 4"
              />

              <XAxis
                dataKey="label"
                axisLine={false}
                tickLine={false}
                tickMargin={10}
                interval="preserveStartEnd"
                minTickGap={20}
                tick={{
                  fontSize: 11,
                  fill: 'var(--color-ink-secondary)',
                }}
              />

              <YAxis
                allowDecimals={false}
                domain={[
                  0,
                  (dataMax: number) =>
                    Math.max(
                      4,
                      Math.ceil(dataMax * 1.1)
                    ),
                ]}
                axisLine={false}
                tickLine={false}
                tick={{
                  fontSize: 11,
                  fill: 'var(--color-ink-secondary)',
                }}
              />

              <Tooltip
                labelFormatter={(label) =>
                  period === '3m'
                    ? `Tuần từ ${label}`
                    : period === '1y'
                      ? `Tháng ${label}`
                      : `Ngày ${label}`
                }
                contentStyle={{
                  backgroundColor:
                    'var(--color-surface)',
                  border: '1px solid var(--color-line)',
                  borderRadius: 12,
                  fontSize: 13,
                }}
                labelStyle={{
                  color: 'var(--color-ink)',
                  fontWeight: 600,
                }}
              />

              <Area
                type="linear"
                dataKey="count"
                name="Giao dịch"
                stroke="var(--color-info)"
                strokeWidth={2.5}
                fill={`url(#${gradientId})`}
                dot={
                  period === '30d'
                    ? false
                    : {
                        r: 3,
                        fill: 'var(--color-surface)',
                        stroke: 'var(--color-info)',
                        strokeWidth: 2,
                      }
                }
                activeDot={{
                  r: 5,
                  stroke: 'var(--color-info)',
                  strokeWidth: 2,
                }}
                isAnimationActive={false}
              />
            </AreaChart>
          </ResponsiveContainer>
        )}
      </div>

      <div className="mt-3 flex items-center justify-between border-t border-line pt-3">
        <p className="text-xs text-ink-secondary">
          Tổng giao dịch trong {periodLabel}
        </p>

        <p className="text-sm font-semibold tabular-nums text-ink">
          {isPeriodLoading
            ? '—'
            : numberFormatter.format(totalTransactions)}
        </p>
      </div>
    </Card>
  )
}
