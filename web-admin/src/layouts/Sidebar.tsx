import { useAuth } from '../hooks/useAuth'
import logoMark from '../assets/logo-mark.svg'
import { House, Users, Archive, Bell, Settings, UserRound,
} from 'lucide-react'

const menuItems = [
  {
    id: 'dashboard',
    label: 'Tổng quan',
    icon: House,
  },
  {
    id: 'users',
    label: 'Người dùng',
    icon: Users,
  },
  {
    id: 'categories',
    label: 'Danh mục',
    icon: Archive,
  },
  {
    id: 'notifications',
    label: 'Thông báo',
    icon: Bell,
  },
  {
    id: 'settings',
    label: 'Cài đặt',
    icon: Settings,
  },
] as const

export type SidebarPage = (typeof menuItems)[number]['id']

interface SidebarProps {
  activePage: SidebarPage
  onNavigate: (page: SidebarPage) => void
}

export default function Sidebar({
  activePage,
  onNavigate,
}: SidebarProps) {
  const { user } = useAuth()

const displayName =
  user?.displayName?.trim() ||
  user?.username ||
  'Quản trị viên'
  return (
    <aside className="sticky top-0 flex h-screen w-64 shrink-0 flex-col bg-brand text-white">
      
<div className="border-b border-white/20 px-5 py-6">
  <div className="flex items-center gap-3">
    <div className="flex size-12 shrink-0 items-center justify-center rounded-full bg-white">
      <img
        src={logoMark}
        alt="Logo Đồng"
        className="size-11 object-contain"
      />
    </div>

    <div>
      <h1 className="text-3xl font-bold">
        Đồng
      </h1>

      <p className="mt-1 text-xs font-medium tracking-widest text-brand-subtle">
        ADMIN PORTAL
      </p>
    </div>
  </div>
</div>


      <nav
        aria-label="Menu quản trị"
        className="flex-1 space-y-2 overflow-y-auto px-3 py-6"
      >
        {menuItems.map((item) => {
          const Icon = item.icon
          const isActive = activePage === item.id

          return (
            <button
              key={item.id}
              type="button"
              aria-current={isActive ? 'page' : undefined}
              onClick={() => onNavigate(item.id)}
              className={`
                flex h-11 w-full items-center gap-3
                rounded-control px-4 text-left
                text-sm font-medium transition-colors
                focus-visible:outline-2
                focus-visible:outline-offset-2
                focus-visible:outline-white
                ${
                  isActive
                    ? 'bg-brand-subtle text-brand'
                    : 'text-white hover:bg-white/10'
                }
              `}
            >
              <Icon size={22} className="shrink-0" />

              <span>{item.label}</span>
            </button>
          )
        })}
      </nav>

      <div className="border-t border-white/20 p-4">
        <div className="flex items-center gap-3">
          <div className="flex size-11 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-brand">
            <UserRound size={24} />
          </div>

          <div className="min-w-0">
            <p className="truncate text-sm font-semibold">
              {displayName}
            </p>

            <p className="truncate text-xs text-brand-subtle">
              {user?.role === 'ADMIN' ? 'Quản trị viên' : 'Người dùng'}
            </p>
          </div>
        </div>
      </div>
    </aside>
  )
}
