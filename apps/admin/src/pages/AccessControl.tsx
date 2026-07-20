import { useEffect, useMemo, useState, type Dispatch, type FormEvent, type SetStateAction } from 'react'
import { Plus, Save } from 'lucide-react'
import { useAdminAuth } from '../components/LoginGate'
import type { AdminMenu, AdminPermission, AdminRole } from '../services/api'
import { useAccessCatalogQuery, useCreateRoleMutation, useUpdateRoleMutation } from '../services/queries'

function grouped<T>(items: T[], key: (item: T) => string): [string, T[]][] {
  const groups = new Map<string, T[]>()
  for (const item of items) groups.set(key(item), [...(groups.get(key(item)) ?? []), item])
  return [...groups.entries()].sort((a, b) => a[0].localeCompare(b[0]))
}

function ToggleList<T extends { code?: string }>(props: {
  items: T[]
  selected: Set<string>
  value: (item: T) => string
  label: (item: T) => string
  onToggle: (value: string) => void
  disabled?: boolean
}) {
  return (
    <div className="grid gap-2 sm:grid-cols-2">
      {props.items.map(item => {
        const value = props.value(item)
        return (
          <label key={value} className="flex min-w-0 cursor-pointer items-start gap-2 rounded border border-neutral-200 p-2.5 text-xs hover:bg-neutral-50">
            <input
              type="checkbox"
              checked={props.selected.has(value)}
              disabled={props.disabled}
              onChange={() => props.onToggle(value)}
              className="mt-0.5 h-4 w-4 shrink-0 accent-emerald-600 disabled:cursor-not-allowed"
            />
            <span className="min-w-0 break-words text-neutral-700">{props.label(item)}</span>
          </label>
        )
      })}
    </div>
  )
}

function RoleSummary({ role, active, onSelect }: { role: AdminRole; active: boolean; onSelect: () => void }) {
  return (
    <button
      type="button"
      onClick={onSelect}
      className={`w-full rounded-md border p-3 text-left ${active ? 'border-emerald-500 bg-emerald-50' : 'border-neutral-200 bg-white hover:border-neutral-300'}`}
    >
      <span className="flex items-center justify-between gap-2">
        <span className="font-medium text-neutral-900">{role.name ?? role.code}</span>
        <span className="text-xs text-neutral-500">{role.assignmentCount ?? 0} 个账号</span>
      </span>
      <span className="mt-1 block font-mono text-xs text-neutral-500">{role.code}</span>
      <span className="mt-2 block text-xs text-neutral-500">
        {role.isSystem ? '系统角色，只读' : '自定义角色'} · {role.permissionCodes?.length ?? 0} 项权限 · {role.menuIds?.length ?? 0} 个入口
      </span>
    </button>
  )
}

export default function AccessControl() {
  const { hasPermission } = useAdminAuth()
  const canManage = hasPermission('access.role.assign')
  const query = useAccessCatalogQuery()
  const createMutation = useCreateRoleMutation()
  const updateMutation = useUpdateRoleMutation()
  const roles = query.data?.roles ?? []
  const permissions = query.data?.permissions ?? []
  const templates = query.data?.templates ?? []
  const menus = query.data?.menus ?? []
  const [selectedCode, setSelectedCode] = useState('')
  const selectedRole = roles.find(role => role.code === selectedCode) ?? roles[0]
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [permissionCodes, setPermissionCodes] = useState<Set<string>>(new Set())
  const [menuIds, setMenuIds] = useState<Set<string>>(new Set())

  useEffect(() => {
    if (!selectedRole) return
    setSelectedCode(selectedRole.code ?? '')
    setName(selectedRole.name ?? '')
    setDescription(selectedRole.description ?? '')
    setPermissionCodes(new Set(selectedRole.permissionCodes ?? []))
    setMenuIds(new Set(selectedRole.menuIds ?? []))
  }, [selectedRole?.code])

  const permissionGroups = useMemo(
    () => grouped(permissions, permission => permission.module ?? 'OTHER'),
    [permissions],
  )
  const menuGroups = useMemo(
    () => grouped(menus, menu => menu.clientApplicationName ?? menu.clientApplicationCode ?? 'OTHER'),
    [menus],
  )

  const toggle = (setter: Dispatch<SetStateAction<Set<string>>>, value: string) => {
    setter(current => {
      const next = new Set(current)
      if (next.has(value)) next.delete(value)
      else next.add(value)
      return next
    })
  }

  const create = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    createMutation.mutate({
      code: String(form.get('code') ?? '').trim(),
      name: String(form.get('name') ?? '').trim(),
      description: String(form.get('description') ?? '').trim(),
      templateCode: String(form.get('templateCode') ?? '') || undefined,
      reason: String(form.get('reason') ?? '').trim(),
    }, { onSuccess: role => setSelectedCode(role.code ?? '') })
  }

  const save = () => {
    if (!selectedRole?.code || selectedRole.isSystem) return
    const reason = window.prompt('请输入更新角色的原因（将记录到审计日志）')?.trim()
    if (!reason) return
    updateMutation.mutate({
      roleCode: selectedRole.code,
      body: {
        name: name.trim(),
        description: description.trim(),
        permissionCodes: [...permissionCodes],
        menuIds: [...menuIds],
        reason,
      },
    })
  }

  return (
    <section className="space-y-6">
      <div>
        <h1 className="text-xl font-semibold text-neutral-950">访问与功能</h1>
        <p className="mt-1 text-sm text-neutral-500">固定 Permission 由 Java 执行；Role 可编辑，Menu Grant 只控制各客户端导航入口。</p>
      </div>

      {query.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">访问控制目录加载失败</p>}
      {query.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}
      {(createMutation.isError || updateMutation.isError) && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">角色操作失败，请检查代码、权限和并发状态。</p>}

      {query.isSuccess && canManage && (
        <form onSubmit={create} className="grid gap-3 border-y border-neutral-200 bg-white py-4 sm:grid-cols-2 lg:grid-cols-5">
          <input required name="code" pattern="[A-Za-z][A-Za-z0-9_]{2,31}" placeholder="角色代码" className="rounded border border-neutral-300 px-3 py-2 text-sm" />
          <input required name="name" placeholder="角色名称" className="rounded border border-neutral-300 px-3 py-2 text-sm" />
          <select name="templateCode" className="rounded border border-neutral-300 px-3 py-2 text-sm">
            <option value="">空白角色</option>
            {templates.map(template => <option key={template.code} value={template.code}>模板：{template.name}</option>)}
          </select>
          <input required name="reason" placeholder="创建原因" className="rounded border border-neutral-300 px-3 py-2 text-sm" />
          <button type="submit" disabled={createMutation.isPending} className="inline-flex min-h-10 items-center justify-center gap-2 rounded bg-emerald-700 px-3 py-2 text-sm font-medium text-white hover:bg-emerald-600 disabled:opacity-50">
            <Plus size={16} />创建角色
          </button>
          <input name="description" placeholder="角色说明（可选）" className="rounded border border-neutral-300 px-3 py-2 text-sm sm:col-span-2 lg:col-span-5" />
        </form>
      )}

      {query.isSuccess && (
        <div className="grid min-w-0 gap-5 lg:grid-cols-[280px_minmax(0,1fr)]">
          <aside className="space-y-2">
            <h2 className="text-sm font-semibold text-neutral-700">角色 · {roles.length}</h2>
            {roles.map(role => <RoleSummary key={role.code} role={role} active={role.code === selectedRole?.code} onSelect={() => setSelectedCode(role.code ?? '')} />)}
          </aside>

          {selectedRole && (
            <div className="min-w-0 space-y-6">
              <div className="grid gap-3 sm:grid-cols-2">
                <label className="text-sm text-neutral-600">名称<input value={name} disabled={selectedRole.isSystem} onChange={event => setName(event.target.value)} className="mt-1 w-full rounded border border-neutral-300 px-3 py-2 disabled:bg-neutral-100" /></label>
                <label className="text-sm text-neutral-600">代码<input value={selectedRole.code ?? ''} disabled className="mt-1 w-full rounded border border-neutral-300 bg-neutral-100 px-3 py-2 font-mono" /></label>
                <label className="text-sm text-neutral-600 sm:col-span-2">说明<textarea value={description} disabled={selectedRole.isSystem} onChange={event => setDescription(event.target.value)} className="mt-1 min-h-20 w-full resize-y rounded border border-neutral-300 px-3 py-2 disabled:bg-neutral-100" /></label>
              </div>

              <div className="space-y-4">
                <h2 className="text-sm font-semibold text-neutral-800">权限</h2>
                {permissionGroups.map(([module, items]) => (
                  <div key={module}>
                    <h3 className="mb-2 text-xs font-semibold text-neutral-500">{module}</h3>
                    <ToggleList<AdminPermission> items={items} selected={permissionCodes} value={item => item.code ?? ''} label={item => `${item.code} · ${item.name ?? ''}`} disabled={selectedRole.isSystem} onToggle={value => toggle(setPermissionCodes, value)} />
                  </div>
                ))}
              </div>

              <div className="space-y-4">
                <h2 className="text-sm font-semibold text-neutral-800">客户端菜单</h2>
                {menuGroups.map(([application, items]) => (
                  <div key={application}>
                    <h3 className="mb-2 text-xs font-semibold text-neutral-500">{application}</h3>
                    <ToggleList<AdminMenu> items={items} selected={menuIds} value={item => item.id ?? ''} label={item => `${item.name} · ${item.path}`} disabled={selectedRole.isSystem} onToggle={value => toggle(setMenuIds, value)} />
                  </div>
                ))}
              </div>

              {!selectedRole.isSystem && (
                <button type="button" onClick={save} disabled={updateMutation.isPending} className="inline-flex min-h-10 items-center gap-2 rounded bg-emerald-700 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-600 disabled:opacity-50">
                  <Save size={16} />保存角色
                </button>
              )}
            </div>
          )}
        </div>
      )}
    </section>
  )
}
