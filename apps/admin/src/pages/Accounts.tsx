import { useState } from 'react'
import { Mail, RefreshCw } from 'lucide-react'
import { useNavigate, useParams } from 'react-router-dom'
import { useAdminAuth } from '../components/LoginGate'
import type { AdminAccount } from '../services/api'
import {
  useAccountsQuery,
  useAssignAccountRoleMutation,
  useRevokeAccountRoleMutation,
  useDisableAccountMutation,
  useRestoreAccountMutation,
  useAccountSessionsQuery,
  useRevokeSessionMutation,
  useAccountFeaturesQuery,
  useAssignAccountFeatureMutation,
  useAccountVerificationDeliveriesQuery,
  useResendAccountVerificationMutation,
} from '../services/queries'

function formatDate(value?: string): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium' }).format(new Date(value)) : '-'
}

function AccountFeaturesPanel({ accountId, label }: { accountId: string; label: string }) {
  const query = useAccountFeaturesQuery(accountId)
  const mutation = useAssignAccountFeatureMutation()
  const features = query.data ?? []

  const change = (featureCode: string, enabled: boolean) => {
    const reason = window.prompt('请输入功能变更原因（将记录到审计日志）')?.trim()
    if (!reason) return
    mutation.mutate({ accountId, featureCode, enabled, reason })
  }

  return (
    <div className="mt-4 rounded-md border border-neutral-200 bg-white">
      <div className="border-b border-neutral-200 px-4 py-3">
        <h2 className="text-sm font-semibold text-neutral-800">功能 · {label}</h2>
        <p className="mt-1 text-xs text-neutral-400">功能开关不授予 Permission，也不改变 Quota。</p>
      </div>
      <div className="grid gap-2 p-4 sm:grid-cols-2 lg:grid-cols-3">
        {query.isPending && <p className="text-sm text-neutral-500">正在加载功能...</p>}
        {query.isError && <p role="alert" className="text-sm text-red-700">功能加载失败</p>}
        {features.map(feature => (
          <label key={feature.code} className="flex cursor-pointer items-start justify-between gap-3 rounded border border-neutral-200 p-3">
            <span className="min-w-0">
              <span className="block text-sm font-medium text-neutral-800">{feature.name ?? feature.code}</span>
              <span className="mt-0.5 block break-all font-mono text-xs text-neutral-400">{feature.code}</span>
              <span className="mt-1 block text-xs text-neutral-500">
                {feature.explicitAssignment == null ? `默认 ${feature.defaultEnabled ? '开启' : '关闭'}` : '账号显式配置'}
              </span>
            </span>
            <input
              type="checkbox"
              checked={feature.enabled ?? false}
              disabled={mutation.isPending && mutation.variables?.featureCode === feature.code}
              onChange={event => change(feature.code ?? '', event.target.checked)}
              className="mt-1 h-5 w-5 shrink-0 accent-emerald-600"
            />
          </label>
        ))}
      </div>
    </div>
  )
}

function formatDateTime(value?: string): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value)) : '-'
}

function AccountSessionsPanel({ accountId, label }: { accountId: string; label: string }) {
  const query = useAccountSessionsQuery(accountId)
  const revokeMutation = useRevokeSessionMutation()
  const sessions = query.data ?? []

  const onRevoke = (sessionId: string) => {
    const reason = window.prompt('请输入撤销该会话的原因（将记录到审计日志）')?.trim()
    if (!reason) return
    revokeMutation.mutate({ accountId, sessionId, reason })
  }

  return (
    <div className="mt-4 rounded-md border border-neutral-200 bg-white">
      <div className="flex items-center justify-between border-b border-neutral-200 px-4 py-3">
        <h2 className="text-sm font-semibold text-neutral-800">认证会话 · {label}</h2>
        <span className="text-xs text-neutral-400">仅展示认证会话元数据，不含令牌</span>
      </div>
      <div className="p-4">
        {query.isError && <p role="alert" className="text-sm text-red-700">认证会话加载失败</p>}
        {query.isPending && <p className="text-sm text-neutral-500">正在加载认证会话...</p>}
        {revokeMutation.isError && <p role="alert" className="mb-2 text-sm text-red-700">撤销认证会话失败</p>}
        {query.isSuccess && sessions.length === 0 && <p className="text-sm text-neutral-400">该账号暂无认证会话</p>}
        {query.isSuccess && sessions.length > 0 && (
          <ul className="space-y-2">
            {sessions.map(session => (
              <li key={session.sessionId} className="flex flex-col gap-2 rounded border border-neutral-200 p-3 text-xs sm:flex-row sm:items-center sm:justify-between">
                <div className="min-w-0 space-y-0.5">
                  <div className="flex items-center gap-2">
                    <span className={`rounded px-2 py-0.5 font-medium ${session.status === 'ACTIVE' ? 'bg-emerald-100 text-emerald-700' : 'bg-neutral-100 text-neutral-500'}`}>{session.status}</span>
                    <span className="truncate font-mono text-neutral-400">{session.sessionId}</span>
                  </div>
                  <div className="text-neutral-500">{session.ipAddress ?? '-'} · {session.userAgent ?? '未知设备'}</div>
                  <div className="text-neutral-400">活跃 {formatDateTime(session.lastActiveAt)} · 过期 {formatDateTime(session.expiresAt)}</div>
                </div>
                {session.status === 'ACTIVE' && (
                  <button
                    type="button"
                    disabled={revokeMutation.isPending && revokeMutation.variables?.sessionId === session.sessionId}
                    onClick={() => onRevoke(session.sessionId ?? '')}
                    className="shrink-0 rounded border border-red-300 px-3 py-1.5 text-red-700 hover:bg-red-50 disabled:opacity-40"
                  >
                    撤销
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}

function AccountMailPanel({ accountId, label }: { accountId: string; label: string }) {
  const query = useAccountVerificationDeliveriesQuery(accountId)
  const deliveries = query.data ?? []

  return (
    <div className="mt-4 rounded-md border border-neutral-200 bg-white">
      <div className="border-b border-neutral-200 px-4 py-3">
        <h2 className="text-sm font-semibold text-neutral-800">邮件投递 · {label}</h2>
        <p className="mt-1 text-xs text-neutral-400">仅展示验证邮件投递状态，不包含令牌或邮件正文。</p>
      </div>
      <div className="p-4">
        {query.isError && <p role="alert" className="text-sm text-red-700">邮件投递记录加载失败</p>}
        {query.isPending && <p className="text-sm text-neutral-500">正在加载邮件投递记录...</p>}
        {query.isSuccess && deliveries.length === 0 && <p className="text-sm text-neutral-400">该账号暂无验证邮件投递记录</p>}
        {query.isSuccess && deliveries.length > 0 && (
          <ul className="space-y-2">
            {deliveries.map(delivery => (
              <li key={delivery.deliveryId} className="rounded border border-neutral-200 p-3">
                <div className="flex min-w-0 flex-wrap items-center gap-2">
                  <span className="rounded bg-neutral-100 px-2 py-0.5 text-xs font-medium text-neutral-700">
                    {delivery.status ?? '-'}
                  </span>
                  <span className="min-w-0 break-all font-mono text-xs text-neutral-400">{delivery.deliveryId}</span>
                </div>
                <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-3 text-xs sm:grid-cols-3">
                  <div className="min-w-0">
                    <dt className="text-neutral-400">失败分类</dt>
                    <dd className="mt-0.5 break-all font-medium text-neutral-700">{delivery.failureClass ?? '-'}</dd>
                  </div>
                  <div className="min-w-0">
                    <dt className="text-neutral-400">错误代码</dt>
                    <dd className="mt-0.5 break-all font-mono text-neutral-700">{delivery.lastErrorCode ?? '-'}</dd>
                  </div>
                  <div>
                    <dt className="text-neutral-400">尝试次数</dt>
                    <dd className="mt-0.5 font-medium text-neutral-700">{delivery.attemptCount ?? 0}</dd>
                  </div>
                  <div>
                    <dt className="text-neutral-400">最后尝试</dt>
                    <dd className="mt-0.5 text-neutral-700">{formatDateTime(delivery.lastAttemptAt)}</dd>
                  </div>
                  <div>
                    <dt className="text-neutral-400">过期时间</dt>
                    <dd className="mt-0.5 text-neutral-700">{formatDateTime(delivery.expiresAt)}</dd>
                  </div>
                </dl>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}

export default function Accounts({ diagnostic }: { diagnostic?: 'sessions' | 'features' | 'mail' }) {
  const { hasPermission } = useAdminAuth()
  const navigate = useNavigate()
  const { accountId: selectedAccountId = '' } = useParams()
  const canAssignRoles = hasPermission('access.role.assign')
  const canManageSupport = hasPermission('account.support.manage')
  const canManageFeatures = hasPermission('feature.manage')
  const [roleDrafts, setRoleDrafts] = useState<Record<string, string>>({})
  const accountsQuery = useAccountsQuery()
  const assignRoleMutation = useAssignAccountRoleMutation()
  const revokeRoleMutation = useRevokeAccountRoleMutation()
  const disableAccountMutation = useDisableAccountMutation()
  const restoreAccountMutation = useRestoreAccountMutation()
  const resendVerificationMutation = useResendAccountVerificationMutation()
  const sessionsAccountId = diagnostic === 'sessions' ? selectedAccountId : ''
  const featuresAccountId = diagnostic === 'features' ? selectedAccountId : ''
  const mailAccountId = diagnostic === 'mail' ? selectedAccountId : ''
  const accounts = accountsQuery.data?.items ?? []
  const activeMutation = assignRoleMutation.isPending ? assignRoleMutation : revokeRoleMutation
  const busy = activeMutation.isPending
    ? `${activeMutation.variables?.accountId}:${activeMutation.variables?.roleCode}`
    : ''
  const supportMutation = disableAccountMutation.isPending ? disableAccountMutation : restoreAccountMutation
  const supportBusy = supportMutation.isPending ? supportMutation.variables?.accountId ?? '' : ''
  const resendBusy = resendVerificationMutation.isPending
    ? resendVerificationMutation.variables?.accountId ?? ''
    : ''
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
            : resendVerificationMutation.isError
              ? '重发验证邮件失败'
            : ''

  const assignRole = (accountId: string) => {
    const roleCode = roleDrafts[accountId]?.trim().toUpperCase()
    if (!roleCode) return
    revokeRoleMutation.reset()
    const reason = window.prompt('请输入分配角色的原因（将记录到审计日志）')?.trim()
    if (!reason) return
    assignRoleMutation.mutate({ accountId, roleCode, reason }, {
      onSuccess: () => setRoleDrafts(current => ({ ...current, [accountId]: '' })),
    })
  }

  const revokeRole = (accountId: string, roleCode: string) => {
    const reason = window.prompt(`请输入撤销 ${roleCode} 的原因（将记录到审计日志）`)?.trim()
    if (!reason) return
    assignRoleMutation.reset()
    revokeRoleMutation.mutate({ accountId, roleCode, reason })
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

  const onResendVerification = (accountId: string) => {
    const reason = window.prompt('请输入重发验证邮件的原因（将记录到审计日志）')?.trim()
    if (!reason) return
    resendVerificationMutation.mutate({ accountId, reason })
  }

  const supportButton = (account: AdminAccount) => {
    const accountId = account.accountId ?? ''
    const isDisabled = account.status === 'DISABLED'
    return (
      <div className="flex flex-wrap gap-2">
        {canManageSupport && (
          <>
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
            <button
              type="button"
              onClick={() => navigate(sessionsAccountId === accountId
                ? '/player-support/accounts'
                : `/player-support/accounts/${accountId}/sessions`)}
              className="rounded border border-neutral-300 px-3 py-1.5 text-sm text-neutral-700 hover:bg-neutral-50"
            >
              {sessionsAccountId === accountId ? '收起认证会话' : '认证会话'}
            </button>
            <button
              type="button"
              onClick={() => navigate(mailAccountId === accountId
                ? '/player-support/accounts'
                : `/player-support/accounts/${accountId}/mail-deliveries`)}
              className="inline-flex items-center gap-1.5 rounded border border-neutral-300 px-3 py-1.5 text-sm text-neutral-700 hover:bg-neutral-50"
            >
              <Mail aria-hidden="true" className="h-4 w-4" />
              {mailAccountId === accountId ? '收起邮件投递' : '邮件投递'}
            </button>
            {account.status === 'PENDING_VERIFICATION' && (
              <button
                type="button"
                disabled={resendBusy === accountId}
                onClick={() => onResendVerification(accountId)}
                className="inline-flex items-center gap-1.5 rounded border border-emerald-300 px-3 py-1.5 text-sm text-emerald-700 hover:bg-emerald-50 disabled:opacity-40"
              >
                <RefreshCw aria-hidden="true" className={`h-4 w-4 ${resendBusy === accountId ? 'animate-spin' : ''}`} />
                重发验证邮件
              </button>
            )}
          </>
        )}
        {canManageFeatures && (
          <button
            type="button"
            onClick={() => navigate(featuresAccountId === accountId
              ? '/player-support/accounts'
              : `/player-support/accounts/${accountId}/features`)}
            className="rounded border border-neutral-300 px-3 py-1.5 text-sm text-neutral-700 hover:bg-neutral-50"
          >
            {featuresAccountId === accountId ? '收起功能' : '功能'}
          </button>
        )}
      </div>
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
        <h1 className="text-xl font-semibold text-neutral-950">玩家支持</h1>
        <p className="mt-1 text-sm text-neutral-500">管理 Account 状态、Authentication Session、Role 和 Feature；不提供密码、令牌或冒充能力。</p>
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
                  {(canManageSupport || canManageFeatures) && <th className="px-4 py-3">支持操作</th>}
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
                    {(canManageSupport || canManageFeatures) && <td className="px-4 py-4">{supportButton(account)}</td>}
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
                {(canManageSupport || canManageFeatures) && <div className="mt-3">{supportButton(account)}</div>}
              </article>
            ))}
          </div>

          {accounts.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">暂无账号</p>}

          {canManageSupport && sessionsAccountId && (
            <AccountSessionsPanel
              accountId={sessionsAccountId}
              label={accounts.find(account => account.accountId === sessionsAccountId)?.email ?? sessionsAccountId}
            />
          )}
          {canManageFeatures && featuresAccountId && (
            <AccountFeaturesPanel
              accountId={featuresAccountId}
              label={accounts.find(account => account.accountId === featuresAccountId)?.email ?? featuresAccountId}
            />
          )}
          {canManageSupport && mailAccountId && (
            <AccountMailPanel
              accountId={mailAccountId}
              label={accounts.find(account => account.accountId === mailAccountId)?.email ?? mailAccountId}
            />
          )}
        </>
      )}
    </section>
  )
}
