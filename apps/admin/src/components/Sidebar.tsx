import { NavLink } from 'react-router-dom'

const items = [
  { to: '/', label: 'Dashboard', icon: '📊' },
  { to: '/pipelines', label: 'Pipelines', icon: '🔗' },
  { to: '/releases', label: 'Releases', icon: '📦' },
  { to: '/deployments', label: 'Deployments', icon: '🚀' },
  { to: '/users', label: 'Users', icon: '👥' },
  { to: '/sessions', label: 'Sessions', icon: '🔑' }
]

export default function Sidebar() {
  return (
    <aside className="w-56 bg-gray-900 text-white flex flex-col min-h-screen">
      <div className="p-4 text-lg font-bold border-b border-gray-700">⚙️ Admin Panel</div>
      <nav className="flex-1 py-2">
        {items.map(item => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === '/'}
            className={({ isActive }) =>
              `flex items-center gap-2 px-4 py-2.5 text-sm transition-colors ${
                isActive ? 'bg-blue-600 text-white' : 'text-gray-300 hover:bg-gray-800'
              }`
            }
          >
            <span>{item.icon}</span>
            <span>{item.label}</span>
          </NavLink>
        ))}
      </nav>
    </aside>
  )
}
