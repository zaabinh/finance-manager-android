
import {
  Mic,
  ScanLine,
  MessageSquare,
  Sparkles,
  LoaderCircle,
} from 'lucide-react'

import Card from '../ui/Card'

import type {
  AiFeature,
  AiUsageStatistics as AiUsageData,
  DashboardPeriod,
} from '../../types/dashboard'

interface AiUsageStatisticsProps {
  aiUsage?: AiUsageData[]
  period: DashboardPeriod
  isPeriodLoading: boolean
}

const numberFormatter = new Intl.NumberFormat('vi-VN')

const percentageFormatter = new Intl.NumberFormat('vi-VN', {
  maximumFractionDigits: 1,
})

const periodLabels: Record<DashboardPeriod, string> = {
  '7d': '7 ngày',
  '30d': '30 ngày',
  '3m': '3 tháng',
  '1y': '1 năm',
}

const features = [
  {
    key: 'VOICE',
    title: 'Nhập bằng giọng nói',
    icon: Mic,
    color: 'bg-info/10 text-info',
  },
  {
    key: 'OCR',
    title: 'Nhận diện hóa đơn',
    icon: ScanLine,
    color: 'bg-brand-subtle text-brand',
  },
  {
    key: 'CHAT',
    title: 'Trợ lý AI',
    icon: MessageSquare,
    color: 'bg-violet-100 text-violet-600',
  },
] as const

function percentage(value: number, total: number) {
  return total > 0 ? (value / total) * 100 : 0
}

function formatRate(value: number, total: number) {
  if (total === 0) return '—'

  return `${percentageFormatter.format(
    percentage(value, total)
  )}%`
}

function emptyUsage(feature: AiFeature): AiUsageData {
  return {
    feature,
    total: 0,
    successful: 0,
    noResult: 0,
    failed: 0,
  }
}

export default function AiUsageStatistics({
  aiUsage,
  period,
  isPeriodLoading,
}: Readonly<AiUsageStatisticsProps>) {
  const items = features.map((feature) => ({
    ...feature,
    data:
      aiUsage?.find(
        (item) => item.feature === feature.key
      ) ?? emptyUsage(feature.key),
  }))

  const total = items.reduce(
    (sum, item) => sum + item.data.total,
    0
  )

  const successful = items.reduce(
    (sum, item) => sum + item.data.successful,
    0
  )

  const failed = items.reduce(
    (sum, item) => sum + item.data.failed,
    0
  )

  let content
  if (isPeriodLoading) {
    content = (
        <div className="flex min-h-64 flex-1 flex-col items-center justify-center gap-3">
          <LoaderCircle
            size={28}
            className="animate-spin text-brand"
          />

          <p className="text-sm text-ink-secondary">
            Đang tải dữ liệu...
          </p>
        </div>
    )
  } else if (!aiUsage) {
    content = (
        <div className="flex min-h-64 flex-1 items-center justify-center text-center">
          <p className="text-sm text-ink-secondary">
            Chưa có dữ liệu thống kê AI
          </p>
        </div>
    )
  } else {
    content = (
        <>
          <div className="mt-4 grid grid-cols-3 gap-2">
            <div className="min-w-0 rounded-control bg-surface-alt p-3">
              <p className="text-xs text-ink-secondary">
                Tổng lượt
              </p>

              <p className="mt-1 break-words text-xl font-bold tabular-nums text-ink">
                {numberFormatter.format(total)}
              </p>
            </div>

            <div className="min-w-0 rounded-control bg-success-bg p-3">
              <p className="text-xs text-ink-secondary">
                Có kết quả
              </p>

              <p className="mt-1 break-words text-xl font-bold tabular-nums text-success">
                {formatRate(successful, total)}
              </p>
            </div>

            <div className="min-w-0 rounded-control bg-danger-bg p-3">
              <p className="text-xs text-ink-secondary">
                Lỗi kỹ thuật
              </p>

              <p className="mt-1 break-words text-xl font-bold tabular-nums text-danger">
                {numberFormatter.format(failed)}
              </p>
            </div>
          </div>

          <div className="mt-3 flex flex-1 flex-col justify-evenly divide-y divide-line">
            {items.map((item) => {
              const Icon = item.icon
              const data = item.data

              const segments = [
                {
                  label: 'Có kết quả',
                  value: data.successful,
                  color: 'bg-success',
                },
                {
                  label: 'Không có kết quả',
                  value: data.noResult,
                  color: 'bg-amber-400',
                },
                {
                  label: 'Lỗi kỹ thuật',
                  value: data.failed,
                  color: 'bg-danger',
                },
              ]

              return (
                <div
                  key={item.key}
                  className="rounded-control px-2 py-3 transition-colors hover:bg-surface-alt"
                >
                  <div className="flex items-center gap-3">
                    <div
                      className={`flex size-9 shrink-0 items-center justify-center rounded-control ${item.color}`}
                    >
                      <Icon size={18} aria-hidden="true" />
                    </div>

                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-semibold text-ink">
                        {item.title}
                      </p>

                      <p className="mt-0.5 text-xs text-ink-secondary">
                        {data.total > 0
                          ? `${formatRate(
                              data.successful,
                              data.total
                            )} có kết quả`
                          : 'Chưa phát sinh lượt sử dụng'}
                      </p>
                    </div>

                    <div className="shrink-0 text-right">
                      <p className="text-lg font-bold tabular-nums text-ink">
                        {numberFormatter.format(data.total)}
                      </p>

                      <p className="text-xs text-ink-secondary">
                        Lượt sử dụng
                      </p>
                    </div>
                  </div>

                  <div
                    className="mt-3 flex h-2 overflow-hidden rounded-full bg-line"
                    role="img"
                    aria-label={`${data.successful} có kết quả, ${data.noResult} không có kết quả, ${data.failed} lỗi kỹ thuật`}
                  >
                    {segments.map((segment) => (
                      <div
                        key={segment.label}
                        title={`${segment.label}: ${numberFormatter.format(segment.value)}`}
                        className={`${segment.color} h-full transition-all duration-500`}
                        style={{
                          width: `${percentage(
                            segment.value,
                            data.total
                          )}%`,
                        }}
                      />
                    ))}
                  </div>

                  <div className="mt-2 flex flex-wrap justify-between gap-x-2 gap-y-1 text-xs tabular-nums">
                    <span className="text-success">
                      {numberFormatter.format(data.successful)} có kết quả
                    </span>

                    <span className="text-warning">
                      {numberFormatter.format(data.noResult)} không có
                    </span>

                    <span className="text-danger">
                      {numberFormatter.format(data.failed)} lỗi
                    </span>
                  </div>
                </div>
              )
            })}
          </div>
        </>
    )
  }

  return (
    <Card
      className="flex h-full min-w-0 flex-col p-5"
      aria-busy={isPeriodLoading}
    >
      <div className="flex items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-ink">
            Thống kê sử dụng AI
          </h2>

          <p className="mt-1 text-xs text-ink-secondary">
            Trong {periodLabels[period]} gần nhất
          </p>
        </div>

        <Sparkles
          size={22}
          className="shrink-0 text-brand"
          aria-hidden="true"
        />
      </div>

      {content}
    </Card>
  )
}
