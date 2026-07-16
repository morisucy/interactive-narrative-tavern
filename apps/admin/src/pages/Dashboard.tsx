import { useAdminAuth } from '../components/LoginGate'

export default function Dashboard() {
  const { authentication } = useAdminAuth()
  const capabilities = authentication.capabilities
  const metrics = [
    { label: '有效角色', value: capabilities?.roles?.length ?? 0 },
    { label: '有效权限', value: capabilities?.permissionCodes?.length ?? 0 },
    { label: '可见菜单', value: capabilities?.menus?.length ?? 0 },
  ]

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">总览</h1>
        <p className="mt-1 text-sm text-neutral-500">{authentication.account?.nickname ?? '管理员'} 的当前访问能力</p>
      </div>
      <div className="grid gap-3 sm:grid-cols-3">
        {metrics.map(metric => (
          <div key={metric.label} className="rounded-md border border-neutral-200 bg-white p-5">
            <p className="text-sm text-neutral-500">{metric.label}</p>
            <p className="mt-2 text-2xl font-semibold text-neutral-950">{metric.value}</p>
          </div>
        ))}
      </div>
      <div className="mt-6 border-t border-neutral-200 pt-5">
        <h2 className="text-sm font-semibold text-neutral-800">角色</h2>
        <div className="mt-3 flex flex-wrap gap-2">
          {(capabilities?.roles ?? []).map(role => (
            <span key={role} className="rounded bg-neutral-200 px-2.5 py-1 text-xs font-medium text-neutral-700">{role}</span>
          ))}
        </div>
      </div>
    </section>
  )
}
