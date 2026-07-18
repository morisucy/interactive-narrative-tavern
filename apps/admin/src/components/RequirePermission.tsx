import type { ReactNode } from 'react'
import { useAdminAuth } from './LoginGate'

export default function RequirePermission({ permission, children }: { permission: string | string[]; children: ReactNode }) {
  const { hasPermission } = useAdminAuth()
  const allowed = Array.isArray(permission)
    ? permission.some(candidate => hasPermission(candidate))
    : hasPermission(permission)

  if (!allowed) {
    return (
      <div className="border-l-4 border-amber-500 bg-amber-50 p-4 text-sm text-amber-900">
        当前账号没有访问此工作区所需的权限。
      </div>
    )
  }

  return <>{children}</>
}
