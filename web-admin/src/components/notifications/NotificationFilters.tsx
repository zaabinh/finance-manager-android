
import { Search, Plus } from 'lucide-react'
import Input from '../ui/Input'
import Button from '../ui/Button'
import type { NotificationTargetFilter, NotificationPeriod } from '../../types/notification'

interface NotificationFiltersProps {
  keyword: string
  targetType: NotificationTargetFilter
  period: NotificationPeriod
  onKeywordChange: (value: string) => void
  onTargetTypeChange: (value: NotificationTargetFilter) => void
  onPeriodChange: (value: NotificationPeriod) => void
  onCreate: () => void
}

const TARGET_OPTIONS: { value: NotificationTargetFilter; label: string }[] = [
  { value: 'ANY', label: 'Tất cả đối tượng' },
  { value: 'ALL', label: 'Tất cả người dùng' },
  { value: 'SPECIFIC', label: 'Người dùng cụ thể' },
]

const PERIOD_OPTIONS: { value: NotificationPeriod; label: string }[] = [
  { value: 'ALL', label: 'Tất cả thời gian' },
  { value: 'TODAY', label: 'Hôm nay' },
  { value: '7D', label: '7 ngày gần đây' },
  { value: '30D', label: '30 ngày gần đây' },
  { value: '3M', label: '3 tháng gần đây' },
]

const SELECT_CLASS = 'h-11 rounded-control border border-line bg-surface px-3 text-sm text-ink outline-none focus:border-brand'

export default function NotificationFilters({
  keyword, targetType, period, onKeywordChange,
  onTargetTypeChange, onPeriodChange, onCreate,
}: NotificationFiltersProps) {
  return (
    <div className="flex flex-col gap-3 xl:flex-row xl:items-center">
      <div className="min-w-0 flex-1">
        <Input type="search" value={keyword} maxLength={200}
          placeholder="Tìm kiếm thông báo..." aria-label="Tìm kiếm thông báo"
          leftIcon={<Search size={18} />}
          onChange={(event) => onKeywordChange(event.target.value)} />
      </div>
      <div className="flex flex-wrap items-center gap-3">
        <select value={targetType} aria-label="Lọc đối tượng nhận"
          className={SELECT_CLASS}
          onChange={(event) => onTargetTypeChange(event.target.value as NotificationTargetFilter)}>
          {TARGET_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>{option.label}</option>
          ))}
        </select>
        <select value={period} aria-label="Lọc thời gian"
          className={SELECT_CLASS}
          onChange={(event) => onPeriodChange(event.target.value as NotificationPeriod)}>
          {PERIOD_OPTIONS.map((option) => (
            <option key={option.value} value={option.value}>{option.label}</option>
          ))}
        </select>
        <Button onClick={onCreate}>
          <Plus size={18} />
          Thêm thông báo
        </Button>
      </div>
    </div>
  )
}
