import type { ReactNode } from 'react'
import { useAdminAuth } from './LoginGate'

type RequirePermissionProps = {
  permission: string | string[]
  mode?: 'any' | 'all'
  children: ReactNode
}

export default function RequirePermission({ permission, mode = 'any', children }: RequirePermissionProps) {
  const { hasPermission } = useAdminAuth()
  const permissions = Array.isArray(permission) ? permission : [permission]
  const allowed = mode === 'all'
    ? permissions.every(candidate => hasPermission(candidate))
    : permissions.some(candidate => hasPermission(candidate))

  if (!allowed) {
    return (
      <div className="border-l-4 border-amber-500 bg-amber-50 p-4 text-sm text-amber-900">
        当前账号没有访问此工作区所需的权限。
      </div>
    )
  }

  return <>{children}</>
}
