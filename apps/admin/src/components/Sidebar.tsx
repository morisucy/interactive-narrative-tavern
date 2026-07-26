import { NavLink } from 'react-router-dom'
import { useAdminAuth } from './LoginGate'
import { X } from 'lucide-react'

const items = [
  { to: '/player-support/accounts', label: '玩家支持', menuCodes: ['accounts'] },
  { to: '/player-support/adventures', label: '冒险诊断', menuCodes: ['adventures'] },
  { to: '/quota', label: '配额与用量', menuCodes: ['quota'] },
  { to: '/quota-governance', label: '配额方案治理', menuCodes: ['quota-governance'] },
  { to: '/generation-governance', label: '生成治理', menuCodes: ['generation-governance'] },
  { to: '/operations', label: '运行监控', menuCodes: ['operations'] },
  { to: '/reference-data', label: '版本化配置', menuCodes: ['reference-data'] },
  { to: '/content-governance', label: '内容治理', menuCodes: ['content-governance', 'content-governance-safety'] },
  { to: '/audit-logs', label: '审计日志', menuCodes: ['audit-logs'] },
  { to: '/access-control', label: '访问与功能', menuCodes: ['access-control'] },
  { to: '/test-console', label: '测试控制台', menuCodes: ['test-console'] },
]

export default function Sidebar({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { authentication } = useAdminAuth()
  const visibleMenus = new Set(
    (authentication.capabilities?.menus ?? [])
      .filter(menu => {
        const clientCode = menu.clientApplicationCode
        return !clientCode || clientCode === 'ADMIN_CONSOLE'
      })
      .map(menu => menu.code),
  )

  return (
    <>
      {open && (
        <button
          type="button"
          aria-label="关闭导航"
          onClick={onClose}
          className="fixed inset-0 z-30 bg-black/40 md:hidden"
        />
      )}
      <aside className={`fixed inset-y-0 left-0 z-40 flex w-64 flex-col bg-neutral-950 text-white transition-transform md:static md:w-56 md:translate-x-0 ${open ? 'translate-x-0' : '-translate-x-full'}`}>
        <div className="flex h-14 items-center justify-between border-b border-neutral-800 px-4">
          <span className="font-semibold">叙事酒馆管理端</span>
          <button
            type="button"
            aria-label="关闭导航"
            title="关闭导航"
            onClick={onClose}
            className="flex h-9 w-9 items-center justify-center rounded text-neutral-400 hover:bg-neutral-800 hover:text-white md:hidden"
          >
            <X size={19} />
          </button>
        </div>
        <nav className="flex-1 space-y-1 p-3">
          {items.filter(item => item.menuCodes.some(code => visibleMenus.has(code))).map(item => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/'}
              onClick={onClose}
              className={({ isActive }) =>
                `block rounded px-3 py-2.5 text-sm transition-colors ${
                  isActive ? 'bg-emerald-600 text-white' : 'text-neutral-300 hover:bg-neutral-800 hover:text-white'
                }`
              }
            >
              {item.label}
            </NavLink>
          ))}
        </nav>
      </aside>
    </>
  )
}
