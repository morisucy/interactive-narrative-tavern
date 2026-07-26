import {
  Activity,
  CircleAlert,
  Clock3,
  ExternalLink,
  RefreshCw,
  ServerCog,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAdminAuth } from '../components/LoginGate'
import {
  useAccountMailJobDiagnosticsQuery,
  useReconciliationRequiredMailDeliveriesQuery,
} from '../services/queries'

type MetricTone = 'neutral' | 'warning' | 'danger' | 'success'

type Metric = {
  label: string
  value: number | undefined
  tone: MetricTone
}

const metricClasses: Record<MetricTone, string> = {
  neutral: 'border-neutral-200 bg-white text-neutral-950',
  warning: 'border-amber-300 bg-amber-50 text-amber-950',
  danger: 'border-red-300 bg-red-50 text-red-950',
  success: 'border-emerald-300 bg-emerald-50 text-emerald-950',
}

function formatDateTime(value?: string | null): string {
  if (!value) return '暂无'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return new Intl.DateTimeFormat('zh-CN', {
    dateStyle: 'medium',
    timeStyle: 'medium',
  }).format(date)
}

function formatCount(value?: number): string {
  return value === undefined ? '-' : value.toLocaleString('zh-CN')
}

function formatFlag(value: boolean | undefined, enabledLabel: string, disabledLabel: string): string {
  if (value === undefined) return '-'
  return value ? enabledLabel : disabledLabel
}

export default function Operations() {
  const { hasPermission } = useAdminAuth()
  const diagnostics = useAccountMailJobDiagnosticsQuery()
  const pendingReconciliation = useReconciliationRequiredMailDeliveriesQuery(50)
  const data = diagnostics.data
  const pendingDeliveries = pendingReconciliation.data ?? []
  const canInspectAccountMail = hasPermission('account.read') && hasPermission('account.support.manage')
  const isRefreshing = diagnostics.isFetching || pendingReconciliation.isFetching

  const metrics: Metric[] = [
    { label: '全部 Job', value: data?.totalCount, tone: 'neutral' },
    { label: '待处理', value: data?.backlogCount, tone: 'neutral' },
    { label: '当前到期', value: data?.dueCount, tone: data?.dueCount ? 'warning' : 'neutral' },
    { label: '计划重试', value: data?.scheduledRetryCount, tone: 'neutral' },
    { label: '执行中', value: data?.runningCount, tone: 'neutral' },
    { label: '租约已过期', value: data?.expiredLeaseCount, tone: data?.expiredLeaseCount ? 'warning' : 'neutral' },
    { label: '死信', value: data?.deadLetterCount, tone: data?.deadLetterCount ? 'danger' : 'neutral' },
    {
      label: '待人工核对',
      value: data?.reconciliationRequiredCount,
      tone: data?.reconciliationRequiredCount ? 'danger' : 'neutral',
    },
    { label: '已完成', value: data?.completedCount, tone: 'success' },
  ]

  return (
    <section className="mx-auto max-w-7xl space-y-6">
      <header className="flex flex-wrap items-start justify-between gap-4 border-b border-neutral-200 pb-5">
        <div>
          <div className="flex items-center gap-2 text-emerald-700">
            <Activity size={18} />
            <span className="text-xs font-semibold uppercase">Operations</span>
          </div>
          <h1 className="mt-2 text-2xl font-semibold text-neutral-950">邮件 Job 诊断</h1>
          <p className="mt-1 text-sm text-neutral-500">
            最后观测：{formatDateTime(data?.observedAt)}
          </p>
        </div>
        <div className="flex items-center gap-3">
          <span className="text-xs text-neutral-500">
            {isRefreshing ? '正在刷新' : '每 8 秒刷新'}
          </span>
          <button
            type="button"
            title="刷新诊断"
            aria-label="刷新诊断"
            onClick={() => void Promise.all([diagnostics.refetch(), pendingReconciliation.refetch()])}
            disabled={isRefreshing}
            className="flex h-10 w-10 items-center justify-center rounded border border-neutral-300 bg-white text-neutral-700 hover:bg-neutral-50 disabled:cursor-wait disabled:opacity-50"
          >
            <RefreshCw className={isRefreshing ? 'animate-spin' : ''} size={17} />
          </button>
        </div>
      </header>

      {diagnostics.isError && (
        <div role="alert" className="flex items-start gap-3 border-l-4 border-red-500 bg-red-50 p-4 text-sm text-red-900">
          <CircleAlert className="mt-0.5 shrink-0" size={18} />
          <div>
            <p className="font-medium">邮件 Job 诊断加载失败</p>
            <p className="mt-1 text-red-800">请检查当前账号权限与服务连接后重试。</p>
          </div>
        </div>
      )}

      {pendingReconciliation.isError && (
        <div role="alert" className="flex items-start gap-3 border-l-4 border-red-500 bg-red-50 p-4 text-sm text-red-900">
          <CircleAlert className="mt-0.5 shrink-0" size={18} />
          <div>
            <p className="font-medium">待人工核对列表加载失败</p>
            <p className="mt-1 text-red-800">队列指标仍可使用，请稍后单独刷新列表。</p>
          </div>
        </div>
      )}

      {diagnostics.isPending ? (
        <div className="space-y-4" aria-label="正在加载邮件 Job 诊断">
          <div className="h-32 animate-pulse border-y border-neutral-200 bg-white" />
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-5">
            {Array.from({ length: 9 }, (_, index) => (
              <div key={index} className="h-28 animate-pulse rounded-md border border-neutral-200 bg-white" />
            ))}
          </div>
        </div>
      ) : data ? (
        <>
          <section aria-labelledby="runner-status-heading" className="border-y border-neutral-200 bg-white">
            <div className="grid divide-y divide-neutral-200 sm:grid-cols-2 sm:divide-x sm:divide-y-0 lg:grid-cols-4">
              <div className="min-w-0 p-4">
                <div className="flex items-center gap-2 text-xs font-medium text-neutral-500">
                  <ServerCog size={15} />
                  <h2 id="runner-status-heading">运行角色</h2>
                </div>
                <p className="mt-2 truncate font-mono text-lg font-semibold text-neutral-950">
                  {data.runtimeRole ?? '-'}
                </p>
              </div>
              <div className="p-4">
                <p className="text-xs font-medium text-neutral-500">Runner 配置</p>
                <p className="mt-2 text-lg font-semibold text-neutral-950">
                  {formatFlag(data.runnerConfiguredEnabled, '已启用', '已关闭')}
                </p>
              </div>
              <div className="p-4">
                <p className="text-xs font-medium text-neutral-500">角色消费权限</p>
                <p className="mt-2 text-lg font-semibold text-neutral-950">
                  {formatFlag(data.roleAllowsConsumption, '允许消费', '不消费')}
                </p>
              </div>
              <div className="p-4">
                <p className="text-xs font-medium text-neutral-500">Runner 预期状态</p>
                <p className={`mt-2 text-lg font-semibold ${data.runnerExpectedActive ? 'text-emerald-700' : 'text-neutral-700'}`}>
                  {formatFlag(data.runnerExpectedActive, '应处于活跃状态', '预期不活跃')}
                </p>
              </div>
            </div>
          </section>

          <section aria-labelledby="mail-job-metrics-heading">
            <div className="mb-3 flex items-center justify-between gap-3">
              <h2 id="mail-job-metrics-heading" className="text-base font-semibold text-neutral-950">
                队列指标
              </h2>
              <div className="flex items-center gap-1.5 text-xs text-neutral-500">
                <Clock3 size={14} />
                下次处理：{formatDateTime(data.nextAttemptAt)}
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-5">
              {metrics.map(metric => (
                <article
                  key={metric.label}
                  className={`flex min-h-28 flex-col justify-between rounded-md border p-4 ${metricClasses[metric.tone]}`}
                >
                  <p className="text-xs font-medium opacity-70">{metric.label}</p>
                  <p className="break-all text-2xl font-semibold tabular-nums">{formatCount(metric.value)}</p>
                </article>
              ))}
            </div>
          </section>

          <section aria-labelledby="reconciliation-required-heading">
            <div className="mb-3 flex flex-wrap items-end justify-between gap-3">
              <div>
                <h2 id="reconciliation-required-heading" className="text-base font-semibold text-neutral-950">
                  待人工核对
                </h2>
                <p className="mt-1 text-xs text-neutral-500">只读显示前 50 条未知投递结果。</p>
              </div>
              <span className="text-xs text-neutral-500">
                当前显示 {pendingDeliveries.length.toLocaleString('zh-CN')} 条
              </span>
            </div>

            {pendingReconciliation.isPending ? (
              <div className="h-28 animate-pulse border-y border-neutral-200 bg-white" />
            ) : pendingDeliveries.length === 0 ? (
              <p className="border-y border-neutral-200 bg-white px-4 py-8 text-center text-sm text-neutral-500">
                当前没有需要人工核对的邮件投递
              </p>
            ) : (
              <>
                <div className="hidden overflow-x-auto border-y border-neutral-200 bg-white md:block">
                  <table className="w-full text-left text-sm">
                    <thead className="border-b border-neutral-200 bg-neutral-50 text-xs text-neutral-500">
                      <tr>
                        <th className="px-4 py-3 font-medium">用途</th>
                        <th className="px-4 py-3 font-medium">账号</th>
                        <th className="px-4 py-3 font-medium">投递</th>
                        <th className="px-4 py-3 font-medium">错误代码</th>
                        <th className="px-4 py-3 font-medium">更新时间</th>
                        {canInspectAccountMail && <th className="px-4 py-3 font-medium">查看</th>}
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-neutral-100">
                      {pendingDeliveries.map(delivery => (
                        <tr key={delivery.deliveryId}>
                          <td className="px-4 py-3 text-neutral-800">
                            {delivery.purpose === 'EMAIL_VERIFICATION' ? '邮箱验证' : '密码重置'}
                          </td>
                          <td className="max-w-52 break-all px-4 py-3 font-mono text-xs text-neutral-500">
                            {delivery.accountId}
                          </td>
                          <td className="max-w-52 break-all px-4 py-3 font-mono text-xs text-neutral-500">
                            {delivery.deliveryId}
                          </td>
                          <td className="max-w-52 break-all px-4 py-3 font-mono text-xs text-amber-800">
                            {delivery.lastErrorCode ?? '-'}
                          </td>
                          <td className="px-4 py-3 text-xs text-neutral-500">
                            {formatDateTime(delivery.updatedAt)}
                          </td>
                          {canInspectAccountMail && (
                            <td className="px-4 py-3">
                              <Link
                                to={`/player-support/accounts/${delivery.accountId}/mail-deliveries?deliveryId=${delivery.deliveryId}`}
                                className="inline-flex items-center gap-1 text-sm font-medium text-emerald-700 hover:text-emerald-600"
                              >
                                查看账号邮件
                                <ExternalLink aria-hidden="true" size={14} />
                              </Link>
                            </td>
                          )}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>

                <ul className="space-y-2 md:hidden">
                  {pendingDeliveries.map(delivery => (
                    <li key={delivery.deliveryId} className="rounded-md border border-neutral-200 bg-white p-4">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="text-sm font-medium text-neutral-900">
                          {delivery.purpose === 'EMAIL_VERIFICATION' ? '邮箱验证' : '密码重置'}
                        </span>
                        <span className="text-xs text-neutral-500">{formatDateTime(delivery.updatedAt)}</span>
                      </div>
                      <p className="mt-2 break-all font-mono text-xs text-neutral-500">{delivery.accountId}</p>
                      <p className="mt-1 break-all font-mono text-xs text-neutral-400">{delivery.deliveryId}</p>
                      <p className="mt-2 break-all font-mono text-xs text-amber-800">{delivery.lastErrorCode ?? '-'}</p>
                      {canInspectAccountMail && (
                        <Link
                          to={`/player-support/accounts/${delivery.accountId}/mail-deliveries?deliveryId=${delivery.deliveryId}`}
                          className="mt-3 inline-flex items-center gap-1 text-sm font-medium text-emerald-700"
                        >
                          查看账号邮件
                          <ExternalLink aria-hidden="true" size={14} />
                        </Link>
                      )}
                    </li>
                  ))}
                </ul>
              </>
            )}
          </section>
        </>
      ) : null}
    </section>
  )
}
