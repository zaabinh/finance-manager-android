import { useAuth } from '../hooks/useAuth'
import logoMark from '../assets/logo-mark.svg'
import { House, Users, Archive, Bell, Settings, UserRound, X,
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
   onClose?: () => void
}

export default function Sidebar({
  activePage,
  onNavigate,
  onClose,
}: SidebarProps) {
  const { user } = useAuth()

const displayName =
  user?.displayName?.trim() ||
  user?.username ||
  'Quản trị viên'
  return (
    <aside className={`flex h-dvh shrink-0 flex-col bg-brand text-white ${
  onClose ? 'w-full' : 'w-20 xl:w-64'
}`}>
  {onClose && (
  <div className="flex justify-end px-3 pt-3">
    <button type="button" aria-label="Đóng menu" onClick={onClose}
      className="rounded-control p-2 hover:bg-white/10">
      <X size={22} />
    </button>
  </div>
)}

<div className={`border-b border-white/20 py-6 ${onClose ? 'px-5' : 'px-2 xl:px-5'}`}>
  <div className={`flex items-center gap-3 ${onClose ? '' : 'justify-center xl:justify-start'}`}>
    <div className="flex size-12 shrink-0 items-center justify-center rounded-full bg-white">
      <img
        src={logoMark}
        alt="Logo Đồng"
        className="size-11 object-contain"
      />
    </div>

    <div className={onClose ? 'min-w-0' : 'hidden xl:block'}>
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
              aria-label={item.label}
              title={item.label}
              aria-current={isActive ? 'page' : undefined}
              onClick={() => onNavigate(item.id)}
              className={`
                flex h-11 w-full items-center gap-3
                rounded-control text-left
                ${onClose ? 'px-4' : 'justify-center px-2 xl:justify-start xl:px-4'}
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

              <span className={onClose ? '' : 'hidden xl:inline'}>{item.label}</span>
            </button>
          )
        })}
      </nav>

      <div className="border-t border-white/20 p-4">
        <div className={`flex items-center gap-3 ${onClose ? '' : 'justify-center xl:justify-start'}`}>
          <div className="flex size-11 shrink-0 items-center justify-center rounded-full bg-brand-subtle text-brand">
            <UserRound size={24} />
          </div>

          <div className={`min-w-0 ${onClose ? '' : 'hidden xl:block'}`}>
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
