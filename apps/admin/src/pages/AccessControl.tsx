import type { AdminPermission, AdminRole } from '../services/api'
import { useAccessCatalogQuery } from '../services/queries'

function groupByModule(permissions: AdminPermission[]): [string, AdminPermission[]][] {
  const groups = new Map<string, AdminPermission[]>()
  for (const permission of permissions) {
    const key = permission.module ?? 'OTHER'
    const bucket = groups.get(key) ?? []
    bucket.push(permission)
    groups.set(key, bucket)
  }
  return [...groups.entries()].sort((a, b) => a[0].localeCompare(b[0]))
}

function RoleCard({ role }: { role: AdminRole }) {
  const permissions = role.permissionCodes ?? []
  return (
    <article className="rounded-md border border-neutral-200 bg-white p-4">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <div>
          <h3 className="font-medium text-neutral-900">{role.name ?? role.code}</h3>
          <p className="font-mono text-xs text-neutral-500">{role.code}</p>
        </div>
        <div className="text-right text-xs text-neutral-500">
          <div>{role.isSystem ? '系统角色' : '自定义角色'}</div>
          <div>{role.assignmentCount ?? 0} 个账号</div>
        </div>
      </div>
      {role.description && <p className="mt-2 text-xs text-neutral-500">{role.description}</p>}
      <div className="mt-3 flex flex-wrap gap-1.5">
        {permissions.length === 0 && <span className="text-xs text-neutral-400">无授予权限</span>}
        {permissions.map(code => (
          <span key={code} className="rounded bg-neutral-100 px-2 py-0.5 font-mono text-[11px] text-neutral-700">
            {code}
          </span>
        ))}
      </div>
    </article>
  )
}

export default function AccessControl() {
  const query = useAccessCatalogQuery()
  const roles = query.data?.roles ?? []
  const permissions = query.data?.permissions ?? []

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">访问控制</h1>
        <p className="mt-1 text-sm text-neutral-500">
          只读查看角色及其授予的权限，以及完整权限目录。此处仅供审阅；实际授权由 Java Permission 强制，菜单不承担安全。
        </p>
      </div>

      {query.isError && <p role="alert" className="mb-4 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">访问控制目录加载失败</p>}
      {query.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}

      {query.isSuccess && (
        <div className="space-y-8">
          <div>
            <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-neutral-500">角色 · {roles.length}</h2>
            <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
              {roles.map(role => <RoleCard key={role.code} role={role} />)}
            </div>
            {roles.length === 0 && <p className="py-6 text-center text-sm text-neutral-400">暂无角色</p>}
          </div>

          <div>
            <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-neutral-500">权限目录 · {permissions.length}</h2>
            <div className="space-y-4">
              {groupByModule(permissions).map(([module, items]) => (
                <div key={module} className="rounded-md border border-neutral-200 bg-white">
                  <div className="border-b border-neutral-200 bg-neutral-50 px-4 py-2 text-xs font-semibold uppercase text-neutral-500">
                    {module} · {items.length}
                  </div>
                  <ul className="divide-y divide-neutral-100">
                    {items.map(permission => (
                      <li key={permission.code} className="flex flex-col gap-0.5 px-4 py-2 sm:flex-row sm:items-center sm:justify-between">
                        <span className="font-mono text-xs text-neutral-700">{permission.code}</span>
                        <span className="text-xs text-neutral-500">{permission.name ?? '-'}</span>
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
            {permissions.length === 0 && <p className="py-6 text-center text-sm text-neutral-400">暂无权限</p>}
          </div>
        </div>
      )}
    </section>
  )
}
