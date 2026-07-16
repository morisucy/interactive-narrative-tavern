import type { ReactNode } from 'react'
import { useAdminAuth } from './LoginGate'

export default function RequirePermission({ permission, children }: { permission: string; children: ReactNode }) {
  const { hasPermission } = useAdminAuth()

  if (!hasPermission(permission)) {
    return (
      <div className="border-l-4 border-amber-500 bg-amber-50 p-4 text-sm text-amber-900">
        当前账号没有访问此工作区所需的权限。
      </div>
    )
  }

  return <>{children}</>
}
