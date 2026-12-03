
import { Search, ChevronDown } from 'lucide-react'

import Input from '../ui/Input'

import type { UserStatusFilter } from '../../types/user'

interface UserFiltersProps {
  keyword: string
  status: UserStatusFilter
  onKeywordChange: (keyword: string) => void
  onStatusChange: (status: UserStatusFilter) => void
}

const statusOptions: {
  label: string
  value: UserStatusFilter
}[] = [
  { label: 'Tất cả trạng thái', value: 'ALL' },
  { label: 'Hoạt động', value: 'ACTIVE' },
  { label: 'Bị khóa', value: 'LOCKED' },
  { label: 'Vô hiệu hóa', value: 'DISABLED' },
]

export default function UserFilters({
  keyword,
  status,
  onKeywordChange,
  onStatusChange,
}: UserFiltersProps) {
  return (
    <div className="flex flex-col gap-3 sm:flex-row sm:items-center">
      <div className="min-w-0 flex-1">
        <Input
          type="search"
          value={keyword}
          placeholder="Tìm kiếm theo tên, username, email..."
          aria-label="Tìm kiếm người dùng"
          maxLength={200}
          leftIcon={<Search size={19} />}
          onChange={(event) =>
            onKeywordChange(event.target.value)
          }
        />
      </div>

      <div className="relative shrink-0">
        <select
          value={status}
          aria-label="Lọc trạng thái người dùng"
          onChange={(event) =>
            onStatusChange(
              event.target.value as UserStatusFilter
            )
          }
          className="h-11 w-full appearance-none rounded-control border border-line bg-surface py-2 pl-4 pr-10 text-sm font-medium text-ink outline-none transition-colors focus:border-brand sm:w-48"
        >
          {statusOptions.map((option) => (
            <option
              key={option.value}
              value={option.value}
            >
              {option.label}
            </option>
          ))}
        </select>

        <ChevronDown
          size={16}
          className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-ink-secondary"
        />
      </div>
    </div>
  )
}
