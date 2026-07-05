import { Outlet } from 'react-router-dom'
import Sidebar from './Sidebar'
import { clearToken } from '../services/api'

export default function Layout() {
  const handleLogout = () => {
    clearToken()
    window.location.reload()
  }

  return (
    <div className="flex min-h-screen bg-gray-100">
      <Sidebar />
      <div className="flex-1 flex flex-col">
        <header className="h-14 bg-white shadow flex items-center justify-end px-6">
          <span className="text-sm text-gray-600 mr-4">Admin</span>
          <button
            onClick={handleLogout}
            className="text-sm text-red-500 hover:text-red-700"
          >
            退出
          </button>
        </header>
        <main className="flex-1 p-6">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
