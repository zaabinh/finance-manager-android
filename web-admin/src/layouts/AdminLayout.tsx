
import type { ReactNode } from 'react'
import Sidebar from './Sidebar'
import Header from './Header'
import type { SidebarPage } from './Sidebar'
import { useEffect, useRef } from 'react'

interface AdminLayoutProps {
  children: ReactNode
  activePage: SidebarPage
  onNavigate: (page: SidebarPage) => void
  onLogout: () => void
}

export default function AdminLayout({
  children,
  activePage,
  onNavigate,
  onLogout,
}: AdminLayoutProps) {
  const mobileMenuRef = useRef<HTMLDialogElement>(null)

useEffect(() => {
  const media = window.matchMedia('(min-width: 768px)')

  function handleResize() {
    if (media.matches) mobileMenuRef.current?.close()
  }

  media.addEventListener('change', handleResize)
  return () => media.removeEventListener('change', handleResize)
}, [])

function handleNavigate(page: SidebarPage) {
  mobileMenuRef.current?.close()
  onNavigate(page)
}
  return (
    <div className="flex min-h-screen bg-canvas">
      <div className="sticky top-0 hidden shrink-0 self-start md:block">
  <Sidebar activePage={activePage} onNavigate={handleNavigate} />
</div>

<dialog
  ref={mobileMenuRef}
  aria-label="Menu quản trị"
  className="fixed inset-y-0 left-0 right-auto m-0 h-dvh max-h-none w-64 max-w-[90vw] border-0 bg-brand p-0 backdrop:bg-black/40"
  onClick={(event) => {
    if (event.target === event.currentTarget) mobileMenuRef.current?.close()
  }}
>
  <Sidebar
    activePage={activePage}
    onNavigate={handleNavigate}
    onClose={() => mobileMenuRef.current?.close()}
  />
</dialog>

      <div className="min-w-0 flex-1">
        <Header
          onNavigate={onNavigate}
          onNotificationClick={() =>
            onNavigate('notifications')
          }
          onProfileClick={() =>
            onNavigate('settings')
          }
          onLogout={onLogout}
          onMenuClick={() => mobileMenuRef.current?.showModal()}
        />

        <main className="min-w-0 p-3 sm:p-5 lg:p-6 2xl:p-8">
          {children}
        </main>
      </div>
    </div>
  )
}
