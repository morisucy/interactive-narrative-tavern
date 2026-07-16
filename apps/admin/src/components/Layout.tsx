import { useState } from 'react'
import { Outlet } from 'react-router-dom'
import { useAdminAuth } from './LoginGate'
import Sidebar from './Sidebar'
import { LogOut, Menu } from 'lucide-react'

export default function Layout() {
  const [navigationOpen, setNavigationOpen] = useState(false)
  const { authentication, logout } = useAdminAuth()
  const account = authentication.account

  return (
    <div className="min-h-screen bg-neutral-100 md:flex">
      <Sidebar open={navigationOpen} onClose={() => setNavigationOpen(false)} />
      <div className="min-w-0 flex-1">
        <header className="sticky top-0 z-20 flex h-14 items-center justify-between border-b border-neutral-200 bg-white px-4 sm:px-6">
          <button
            type="button"
            aria-label="打开导航"
            title="打开导航"
            onClick={() => setNavigationOpen(true)}
            className="flex h-10 w-10 items-center justify-center rounded text-neutral-700 hover:bg-neutral-100 md:hidden"
          >
            <Menu size={20} />
          </button>
          <div className="ml-auto flex min-w-0 items-center gap-3">
            <div className="min-w-0 text-right">
              <p className="truncate text-sm font-medium text-neutral-800">{account?.nickname ?? 'Administrator'}</p>
              <p className="hidden truncate text-xs text-neutral-400 sm:block">{account?.email}</p>
            </div>
            <button
              type="button"
              onClick={() => void logout()}
              className="inline-flex min-h-9 items-center gap-2 rounded px-3 py-2 text-sm text-red-700 hover:bg-red-50"
            >
              <LogOut size={15} />退出
            </button>
          </div>
        </header>
        <main className="p-4 sm:p-6 lg:p-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
