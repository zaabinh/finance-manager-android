
import type { ReactNode } from 'react'
import Sidebar from './Sidebar'
import Header from './Header'
import type { SidebarPage } from './Sidebar'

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
  return (
    <div className="flex min-h-screen bg-canvas">
      <Sidebar
        activePage={activePage}
        onNavigate={onNavigate}
      />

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
        />

        <main className="p-6 lg:p-8">
          {children}
        </main>
      </div>
    </div>
  )
}
