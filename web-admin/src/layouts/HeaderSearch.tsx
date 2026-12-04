
import { useState } from 'react'
import { Search, House, Users, Archive, Bell, Settings, ArrowUpRight } from 'lucide-react'
import Input from '../components/ui/Input'
import type { SidebarPage } from './Sidebar'

interface HeaderSearchProps {
  onNavigate: (page: SidebarPage) => void
}

const SEARCH_ITEMS = [
  { page: 'dashboard', label: 'Tổng quan', keywords: 'dashboard thống kê báo cáo', icon: House },
  { page: 'users', label: 'Quản lý người dùng', keywords: 'users tài khoản thành viên', icon: Users },
  { page: 'categories', label: 'Danh mục mặc định', keywords: 'categories category danh mục thu chi', icon: Archive },
  { page: 'notifications', label: 'Thông báo', keywords: 'notification gửi thông báo lịch sử', icon: Bell },
  { page: 'settings', label: 'Cài đặt', keywords: 'settings bảo mật đổi mật khẩu tài khoản admin', icon: Settings },
] as const

function normalize(value: string) {
  return value.toLowerCase().normalize('NFD')
    .replace(/\p{M}/gu, '').replace(/đ/g, 'd').trim()
}

export default function HeaderSearch({ onNavigate }: HeaderSearchProps) {
  const [search, setSearch] = useState('')
  const [open, setOpen] = useState(false)
  const keyword = normalize(search)

  const results = SEARCH_ITEMS.filter((item) => {
    const content = normalize(`${item.label} ${item.keywords}`)
    return keyword.split(/\s+/).every((word) => content.includes(word))
  })

  function handleSelect(page: SidebarPage) {
    setSearch('')
    setOpen(false)
    onNavigate(page)
  }

  return (
    <div className="relative w-full min-w-0 max-w-lg"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) setOpen(false)
      }}
      onKeyDown={(event) => {
        if (event.key === 'Escape') setOpen(false)
      }}>
      <form onSubmit={(event) => {
        event.preventDefault()
        if (open && keyword && results.length > 0) handleSelect(results[0].page)
      }}>
        <Input aria-label="Tìm kiếm chức năng"
          placeholder="Tìm kiếm chức năng..."
          value={search} maxLength={100}
          leftIcon={<Search size={20} />}
          onFocus={() => setOpen(true)}
          onChange={(event) => {
            setSearch(event.target.value)
            setOpen(true)
          }} />
      </form>

      {open && (
        <div className="absolute left-0 right-0 top-full z-50 mt-2 rounded-card border border-line bg-surface p-2 shadow-lg">
          <p className="px-3 py-2 text-xs font-medium text-ink-secondary">
            {keyword ? 'Kết quả tìm kiếm' : 'Truy cập nhanh'}
          </p>
          {results.length === 0 ? (
            <p className="px-3 py-5 text-center text-sm text-ink-secondary">
              Không tìm thấy chức năng phù hợp.
            </p>
          ) : (
            results.map((item) => {
              const Icon = item.icon
              return (
                <button key={item.page} type="button"
                  onClick={() => handleSelect(item.page)}
                  className="flex w-full items-center gap-3 rounded-control px-3 py-3 text-left text-sm text-ink hover:bg-brand-subtle focus-visible:outline-2 focus-visible:outline-brand">
                  <Icon size={18} className="text-brand" />
                  <span className="flex-1">{item.label}</span>
                  <ArrowUpRight size={16} className="text-ink-secondary" />
                </button>
              )
            })
          )}
        </div>
      )}
    </div>
  )
}
