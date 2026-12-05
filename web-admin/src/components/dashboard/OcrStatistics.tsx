
import Card from '../ui/Card'

import type {
  OcrStatistics as OcrStatisticsData,
} from '../../types/dashboard'

interface OcrStatisticsProps {
  ocr: OcrStatisticsData
}

const numberFormatter = new Intl.NumberFormat('vi-VN')

export default function OcrStatistics({
  ocr,
}: OcrStatisticsProps) {
  const { available, total, successful, failed } = ocr

  const hasData =
    available &&
    total !== null &&
    successful !== null &&
    failed !== null

  const percentage =
    available &&
    total !== null &&
    total > 0 &&
    successful !== null
      ? Math.min(
          100,
          Math.max(0, (successful / total) * 100)
        )
      : null

  return (
    <Card className="flex h-full min-w-0 flex-col p-5">
      <h2 className="text-lg font-semibold text-ink">
        Sử dụng OCR
      </h2>

      <div className="flex flex-1 flex-wrap items-center justify-center gap-6 py-6">
        <div className="relative size-36 shrink-0">
          <svg
            viewBox="0 0 120 120"
            className="size-full"
            aria-hidden="true"
          >
            <circle
              cx="60"
              cy="60"
              r="48"
              fill="none"
              stroke="var(--color-line)"
              strokeWidth="15"
            />

            {percentage !== null && (
              <circle
                cx="60"
                cy="60"
                r="48"
                fill="none"
                stroke="var(--color-brand-accent)"
                strokeWidth="15"
                pathLength="100"
                strokeDasharray={`${percentage} 100`}
                transform="rotate(-90 60 60)"
              />
            )}
          </svg>

          <div className="absolute inset-0 flex items-center justify-center">
            <span className="text-2xl font-bold tabular-nums text-ink">
              {percentage !== null
                ? `${Math.round(percentage)}%`
                : '—'}
            </span>
          </div>
        </div>

        <div className="min-w-36 flex-1">
          <p className="text-2xl font-bold tabular-nums text-ink">
            {hasData
              ? `${numberFormatter.format(successful)}/${numberFormatter.format(total)}`
              : '— / —'}
          </p>

          <div className="mt-3 h-2.5 overflow-hidden rounded-full bg-line">
            {percentage !== null && (
              <div
                className="h-full rounded-full bg-brand-accent transition-all duration-500"
                style={{ width: `${percentage}%` }}
              />
            )}
          </div>

          <p className="mt-3 text-xs text-ink-secondary">
            {!hasData
              ? 'Chưa có dữ liệu thống kê OCR'
              : total === 0
                ? 'Chưa phát sinh lượt nhận diện'
                : 'Tỷ lệ nhận diện thành công'}
          </p>
        </div>
      </div>

      {hasData && (
        <div className="grid grid-cols-2 gap-4 border-t border-line pt-4">
          <div>
            <p className="text-xs text-ink-secondary">
              Thành công
            </p>

            <p className="mt-1 font-semibold tabular-nums text-success">
              {numberFormatter.format(successful)}
            </p>
          </div>

          <div>
            <p className="text-xs text-ink-secondary">
              Thất bại
            </p>

            <p className="mt-1 font-semibold tabular-nums text-danger">
              {numberFormatter.format(failed)}
            </p>
          </div>
        </div>
      )}
    </Card>
  )
}
