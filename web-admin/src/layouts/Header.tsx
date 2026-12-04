import { useAuth } from '../hooks/useAuth'
import { useEffect, useRef, useState } from 'react'
import {
  Bell,
  ChevronDown,
  UserRound,
  LogOut,
  Menu,
} from 'lucide-react'
import HeaderSearch from './HeaderSearch'
import type { SidebarPage } from './Sidebar'

interface HeaderProps {
  onNotificationClick: () => void
  onProfileClick: () => void
  onLogout: () => void
  onNavigate: (page: SidebarPage) => void
  onMenuClick: () => void
}

export default function Header({
  onNotificationClick,
  onProfileClick,
  onLogout,
  onNavigate,
  onMenuClick,
}: HeaderProps) {
  const { user } = useAuth()
  const displayName =
  user?.displayName?.trim() ||
  user?.username ||
  'Quản trị viên'

  const [menuOpen, setMenuOpen] = useState(false)
  const menuRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)

  useEffect(() => {
    function handleClickOutside(event: MouseEvent) {
      if (
        menuRef.current &&
        !menuRef.current.contains(event.target as Node)
      ) {
        setMenuOpen(false)
      }
    }

    function handleEscape(event: KeyboardEvent) {
      if (event.key === 'Escape' && menuOpen) {
        setMenuOpen(false)
        triggerRef.current?.focus()
      }
    }

    document.addEventListener('mousedown', handleClickOutside)
    document.addEventListener('keydown', handleEscape)

    return () => {
      document.removeEventListener('mousedown', handleClickOutside)
      document.removeEventListener('keydown', handleEscape)
    }
  }, [menuOpen])

  return (
    <header className="sticky top-0 z-30 flex min-h-20 flex-wrap items-center justify-between gap-3 border-b border-line bg-surface px-3 py-3 sm:px-4 md:flex-nowrap lg:px-6">
  <button
    type="button"
    aria-label="Mở menu"
    onClick={onMenuClick}
    className="rounded-control p-2.5 text-ink-secondary hover:bg-brand-subtle md:hidden"
  >
    <Menu size={24} />
  </button>

  <div className="order-last min-w-0 basis-full md:order-none md:flex-1 md:basis-auto">
    <HeaderSearch onNavigate={onNavigate} />
  </div>

  <div className="flex shrink-0 items-center gap-2 sm:gap-4">

        <button
          type="button"
          aria-label="Thông báo"
          onClick={onNotificationClick}
          className="relative rounded-control p-2.5 text-ink-secondary transition-colors hover:bg-brand-subtle hover:text-brand focus-visible:outline-2 focus-visible:outline-brand"
        >
          <Bell size={23} />
        </button>

        <div className="relative" ref={menuRef}>
          <button
            ref={triggerRef}
            type="button"
            aria-label="Tài khoản quản trị viên"
            aria-expanded={menuOpen}
            aria-controls="admin-account-menu"
            onClick={() => setMenuOpen(!menuOpen)}
            className="flex items-center gap-3 rounded-control p-2 transition-colors hover:bg-surface-alt focus-visible:outline-2 focus-visible:outline-brand"
          >
            <div className="flex size-10 items-center justify-center rounded-full bg-brand-subtle text-brand">
              <UserRound size={22} />
            </div>

            <span className="hidden max-w-40 truncate text-sm font-semibold text-ink lg:block">
              {displayName}
              </span>

            <ChevronDown
              size={18}
              className={`text-ink-secondary transition-transform ${
                menuOpen ? 'rotate-180' : ''
              }`}
            />
          </button>

          {menuOpen && (
            <div
              id="admin-account-menu"
              className="absolute right-0 top-full mt-2 w-60 rounded-card border border-line bg-surface p-2 shadow-lg"
            >
              <div className="border-b border-line px-3 py-3">
                <p className="text-sm font-semibold text-ink">
                  {displayName}
                </p>

                <p className="mt-1 text-xs text-ink-secondary">
                  {user?.role === 'ADMIN' ? 'Quản trị viên' : 'Người dùng'}
                </p>
              </div>

              <div className="mt-2 space-y-1">
                <button
                  type="button"
                  onClick={() => {
                    setMenuOpen(false)
                    onProfileClick()
                  }}
                  className="flex w-full items-center gap-3 rounded-control px-3 py-3 text-left text-sm text-ink transition-colors hover:bg-surface-alt"
                >
                  <UserRound size={18} />
                  Tài khoản
                </button>

                <button
                  type="button"
                  onClick={() => {
                    setMenuOpen(false)
                    onLogout()
                  }}
                  className="flex w-full items-center gap-3 rounded-control px-3 py-3 text-left text-sm text-danger transition-colors hover:bg-danger-bg"
                >
                  <LogOut size={18} />
                  Đăng xuất
                </button>
              </div>
            </div>
          )}
        </div>
      </div>
    </header>
  )
}
