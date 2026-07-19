import { useState } from 'react'
import { useAdminAuth } from '../components/LoginGate'
import type { AdminAccount } from '../services/api'
import {
  useAccountsQuery,
  useAssignAccountRoleMutation,
  useRevokeAccountRoleMutation,
  useDisableAccountMutation,
  useRestoreAccountMutation,
} from '../services/queries'

function formatDate(value?: string): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' }).format(new Date(value)) : '-'
}

export default function Accounts() {
  const { hasPermission } = useAdminAuth()
  const canAssignRoles = hasPermission('access.role.assign')
  const canManageSupport = hasPermission('account.support.manage')
  const [roleDrafts, setRoleDrafts] = useState<Record<string, string>>({})
  const accountsQuery = useAccountsQuery()
  const assignRoleMutation = useAssignAccountRoleMutation()
  const revokeRoleMutation = useRevokeAccountRoleMutation()
  const disableAccountMutation = useDisableAccountMutation()
  const restoreAccountMutation = useRestoreAccountMutation()
  const accounts = accountsQuery.data?.items ?? []
  const activeMutation = assignRoleMutation.isPending ? assignRoleMutation : revokeRoleMutation
  const busy = activeMutation.isPending
    ? `${activeMutation.variables?.accountId}:${activeMutation.variables?.roleCode}`
    : ''
  const supportMutation = disableAccountMutation.isPending ? disableAccountMutation : restoreAccountMutation
  const supportBusy = supportMutation.isPending ? supportMutation.variables?.accountId ?? '' : ''
  const error = accountsQuery.isError
    ? '账号列表加载失败'
    : assignRoleMutation.isError
      ? `无法为账号分配角色 ${assignRoleMutation.variables?.roleCode ?? ''}`
      : revokeRoleMutation.isError
        ? `无法撤销角色 ${revokeRoleMutation.variables?.roleCode ?? ''}`
        : disableAccountMutation.isError
          ? '禁用账号失败（不能禁用自己或最后一名管理员）'
          : restoreAccountMutation.isError
            ? '恢复账号失败'
            : ''

  const assignRole = (accountId: string) => {
    const roleCode = roleDrafts[accountId]?.trim().toUpperCase()
    if (!roleCode) return
    revokeRoleMutation.reset()
    assignRoleMutation.mutate({ accountId, roleCode }, {
      onSuccess: () => setRoleDrafts(current => ({ ...current, [accountId]: '' })),
    })
  }

  const revokeRole = (accountId: string, roleCode: string) => {
    assignRoleMutation.reset()
    revokeRoleMutation.mutate({ accountId, roleCode })
  }

  const onDisable = (accountId: string) => {
    const reason = window.prompt('请输入禁用原因（将记录到审计日志）')?.trim()
    if (!reason) return
    restoreAccountMutation.reset()
    disableAccountMutation.mutate({ accountId, reason })
  }

  const onRestore = (accountId: string) => {
    const reason = window.prompt('请输入恢复原因（将记录到审计日志）')?.trim()
    if (!reason) return
    disableAccountMutation.reset()
    restoreAccountMutation.mutate({ accountId, reason })
  }

  const supportButton = (account: AdminAccount) => {
    const accountId = account.accountId ?? ''
    const isDisabled = account.status === 'DISABLED'
    return (
      <button
        type="button"
        disabled={supportBusy === accountId}
        onClick={() => (isDisabled ? onRestore(accountId) : onDisable(accountId))}
        className={`rounded px-3 py-1.5 text-sm disabled:opacity-40 ${
          isDisabled
            ? 'bg-emerald-600 text-white hover:bg-emerald-500'
            : 'border border-red-300 text-red-700 hover:bg-red-50'
        }`}
      >
        {isDisabled ? '恢复账号' : '禁用账号'}
      </button>
    )
  }

  const roleEditor = (account: AdminAccount) => {
    const accountId = account.accountId ?? ''
    return (
      <div className="space-y-2">
        <div className="flex flex-wrap gap-1.5">
          {(account.roles ?? []).map(role => (
            <span key={role} className="inline-flex items-center gap-1 rounded bg-neutral-100 px-2 py-1 text-xs font-medium text-neutral-700">
              {role}
              {canAssignRoles && (
                <button
                  type="button"
                  title={`撤销 ${role}`}
                  aria-label={`撤销 ${role}`}
                  disabled={busy === `${accountId}:${role}`}
                  onClick={() => revokeRole(accountId, role)}
                  className="text-neutral-400 hover:text-red-600 disabled:opacity-40"
                >
                  ×
                </button>
              )}
            </span>
          ))}
          {(account.roles?.length ?? 0) === 0 && <span className="text-xs text-neutral-400">无角色</span>}
        </div>

        {canAssignRoles && (
          <div className="flex max-w-xs gap-2">
            <input
              aria-label={`为 ${account.nickname ?? account.email ?? accountId} 添加角色`}
              value={roleDrafts[accountId] ?? ''}
              onChange={event => setRoleDrafts(current => ({ ...current, [accountId]: event.target.value }))}
              onKeyDown={event => {
                if (event.key === 'Enter') assignRole(accountId)
              }}
              placeholder="角色代码"
              className="min-w-0 flex-1 rounded border border-neutral-300 px-2 py-1.5 text-sm uppercase outline-none focus:border-emerald-600"
            />
            <button
              type="button"
              onClick={() => assignRole(accountId)}
              disabled={!roleDrafts[accountId]?.trim() || busy.startsWith(`${accountId}:`)}
              className="rounded bg-neutral-900 px-3 py-1.5 text-sm text-white hover:bg-neutral-700 disabled:opacity-40"
            >
              添加
            </button>
          </div>
        )}
      </div>
    )
  }

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">账号管理</h1>
        <p className="mt-1 text-sm text-neutral-500">查看账号状态并维护可并存的角色分配。</p>
      </div>

      {error && <p role="alert" className="mb-4 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">{error}</p>}
      {accountsQuery.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}

      {accountsQuery.isSuccess && (
        <>
          <div className="hidden overflow-x-auto rounded-md border border-neutral-200 bg-white md:block">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
                <tr>
                  <th className="px-4 py-3">账号</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">角色</th>
                  <th className="px-4 py-3">注册时间</th>
                  {canManageSupport && <th className="px-4 py-3">支持操作</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {accounts.map(account => (
                  <tr key={account.accountId} className="align-top">
                    <td className="px-4 py-4">
                      <div className="font-medium text-neutral-900">{account.nickname ?? '-'}</div>
                      <div className="mt-1 text-xs text-neutral-500">{account.email ?? account.accountId}</div>
                    </td>
                    <td className="px-4 py-4 text-neutral-700">{account.status ?? '-'}</td>
                    <td className="px-4 py-4">{roleEditor(account)}</td>
                    <td className="px-4 py-4 text-neutral-500">{formatDate(account.createdAt)}</td>
                    {canManageSupport && <td className="px-4 py-4">{supportButton(account)}</td>}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="space-y-3 md:hidden">
            {accounts.map(account => (
              <article key={account.accountId} className="rounded-md border border-neutral-200 bg-white p-4">
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="truncate font-medium text-neutral-900">{account.nickname ?? '-'}</h2>
                    <p className="truncate text-xs text-neutral-500">{account.email ?? account.accountId}</p>
                  </div>
                  <span className="text-xs text-neutral-600">{account.status ?? '-'}</span>
                </div>
                <div className="mt-4">{roleEditor(account)}</div>
                <p className="mt-3 text-xs text-neutral-400">注册于 {formatDate(account.createdAt)}</p>
                {canManageSupport && <div className="mt-3">{supportButton(account)}</div>}
              </article>
            ))}
          </div>

          {accounts.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">暂无账号</p>}
        </>
      )}
    </section>
  )
}
