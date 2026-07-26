import { useEffect, useRef, useState, type FormEvent } from 'react'
import { ArrowLeft, ShieldCheck, X } from 'lucide-react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useAdminAuth } from '../components/LoginGate'
import {
  type AccountMailDelivery,
  type MailDeliveryReconciliationRequest,
} from '../services/api'
import { reconciliationErrorFeedback } from '../services/mailReconciliationFeedback'
import {
  useAccountMailDeliveriesQuery,
  useReconcileAccountMailDeliveryMutation,
} from '../services/queries'

type ReconciliationForm = Omit<MailDeliveryReconciliationRequest, 'decision'> & {
  decision: MailDeliveryReconciliationRequest['decision'] | null
}

const evidenceSources: Array<{
  value: MailDeliveryReconciliationRequest['evidenceSource']
  label: string
}> = [
  { value: 'PROVIDER_CONSOLE', label: '邮件服务商控制台' },
  { value: 'PROVIDER_SUPPORT', label: '邮件服务商支持' },
  { value: 'MAIL_LOG', label: '邮件日志' },
  { value: 'RECIPIENT_CONFIRMATION', label: '收件人确认' },
  { value: 'OTHER', label: '其他证据' },
]

const initialReconciliationForm: ReconciliationForm = {
  decision: null,
  evidenceSource: 'PROVIDER_CONSOLE',
  evidenceReference: '',
  reason: '',
}

function formatDateTime(value?: string): string {
  return value
    ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value))
    : '-'
}

function mailPurposeLabel(purpose?: string): string {
  if (purpose === 'EMAIL_VERIFICATION') return '邮箱验证'
  if (purpose === 'PASSWORD_RESET') return '密码重置'
  return purpose ?? '-'
}

function AccountMailPanel({
  accountId,
  canReconcile,
  highlightedDeliveryId,
}: {
  accountId: string
  canReconcile: boolean
  highlightedDeliveryId?: string
}) {
  const query = useAccountMailDeliveriesQuery(accountId)
  const reconciliation = useReconcileAccountMailDeliveryMutation()
  const submissionInFlight = useRef(false)
  const [selected, setSelected] = useState<AccountMailDelivery | null>(null)
  const [form, setForm] = useState<ReconciliationForm>(initialReconciliationForm)
  const [conflictNotice, setConflictNotice] = useState<string | null>(null)
  const [purposeFilter, setPurposeFilter] = useState<'ALL' | 'EMAIL_VERIFICATION' | 'PASSWORD_RESET'>('ALL')
  const deliveries = query.data ?? []
  const visibleDeliveries = purposeFilter === 'ALL'
    ? deliveries
    : deliveries.filter(delivery => delivery.purpose === purposeFilter)

  useEffect(() => {
    if (!highlightedDeliveryId || query.isPending) return
    const frame = window.requestAnimationFrame(() => {
      document.getElementById(`mail-delivery-${highlightedDeliveryId}`)?.scrollIntoView({
        block: 'center',
        behavior: 'smooth',
      })
    })
    return () => window.cancelAnimationFrame(frame)
  }, [highlightedDeliveryId, query.isPending])

  const closeReconciliation = () => {
    reconciliation.reset()
    setSelected(null)
    setForm(initialReconciliationForm)
  }

  const submitReconciliation = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (!selected?.deliveryId || !form.decision || submissionInFlight.current) return
    submissionInFlight.current = true
    reconciliation.mutate(
      {
        accountId,
        deliveryId: selected.deliveryId,
        body: {
          decision: form.decision,
          evidenceSource: form.evidenceSource,
          evidenceReference: form.evidenceReference.trim(),
          reason: form.reason.trim(),
        },
      },
      {
        onSuccess: () => {
          setConflictNotice(null)
          closeReconciliation()
        },
        onError: error => {
          const feedback = reconciliationErrorFeedback(error)
          if (feedback.closeDialog) {
            // The delivery already reached a different terminal result; the
            // refreshed list is authoritative, so surface the outcome at page
            // level instead of inside the closing dialog.
            setConflictNotice(feedback.message)
            setSelected(null)
            setForm(initialReconciliationForm)
          }
        },
        onSettled: () => {
          submissionInFlight.current = false
        },
      },
    )
  }

  const reconciliationError = reconciliation.isError
    ? reconciliationErrorFeedback(reconciliation.error).message
    : '裁决失败，请稍后重试。'

  return (
    <>
      {conflictNotice && (
        <p role="alert" className="mt-4 border-l-4 border-amber-500 bg-amber-50 p-3 text-sm text-amber-900">
          {conflictNotice}
        </p>
      )}
      <div className="mt-4 rounded-md border border-neutral-200 bg-white">
        <div className="border-b border-neutral-200 px-4 py-3">
          <h2 className="text-sm font-semibold text-neutral-800">邮件投递</h2>
          <p className="mt-1 text-xs text-neutral-400">展示账号邮件的安全诊断字段，不包含收件地址、令牌、正文或加密载荷。</p>
        </div>
        <div className="p-4">
          {query.isError && <p role="alert" className="text-sm text-red-700">邮件投递记录加载失败</p>}
          {query.isPending && <p className="text-sm text-neutral-500">正在加载邮件投递记录...</p>}
          {query.isSuccess && deliveries.length === 0 && <p className="text-sm text-neutral-400">该账号暂无邮件投递记录</p>}
          {query.isSuccess && deliveries.length > 0 && (
            <>
              <div className="mb-3 inline-grid max-w-full grid-cols-3 rounded-md border border-neutral-300 p-1">
                {([
                  ['ALL', '全部'],
                  ['EMAIL_VERIFICATION', '邮箱验证'],
                  ['PASSWORD_RESET', '密码重置'],
                ] as const).map(([filter, text]) => (
                  <button
                    key={filter}
                    type="button"
                    aria-pressed={purposeFilter === filter}
                    onClick={() => setPurposeFilter(filter)}
                    className={`min-h-9 rounded px-3 py-1.5 text-xs font-medium ${
                      purposeFilter === filter
                        ? 'bg-neutral-900 text-white'
                        : 'text-neutral-600 hover:bg-neutral-100'
                    }`}
                  >
                    {text}
                  </button>
                ))}
              </div>
              {visibleDeliveries.length === 0 ? (
                <p className="py-5 text-center text-sm text-neutral-400">该类型暂无邮件投递记录</p>
              ) : (
                <ul className="space-y-2">
                  {visibleDeliveries.map(delivery => {
                    const requiresReconciliation = delivery.status === 'DELIVERY_INDETERMINATE'
                      && delivery.jobStatus === 'RECONCILIATION_REQUIRED'
                    const highlighted = delivery.deliveryId === highlightedDeliveryId
                    return (
                      <li
                        id={`mail-delivery-${delivery.deliveryId}`}
                        key={delivery.deliveryId}
                        className={`rounded border p-3 ${
                          highlighted
                            ? 'border-amber-400 bg-amber-50 ring-2 ring-amber-200'
                            : 'border-neutral-200'
                        }`}
                      >
                        <div className="flex min-w-0 flex-wrap items-center gap-2">
                          <span className="rounded bg-neutral-900 px-2 py-0.5 text-xs font-medium text-white">
                            {mailPurposeLabel(delivery.purpose)}
                          </span>
                          <span className={`rounded px-2 py-0.5 text-xs font-medium ${
                            requiresReconciliation
                              ? 'bg-amber-100 text-amber-800'
                              : 'bg-neutral-100 text-neutral-700'
                          }`}>
                            {delivery.status ?? '-'}
                          </span>
                          <span className="min-w-0 break-all font-mono text-xs text-neutral-400">
                            {delivery.deliveryId}
                          </span>
                        </div>
                        <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-3 text-xs sm:grid-cols-3 lg:grid-cols-4">
                          <div className="min-w-0">
                            <dt className="text-neutral-400">Job 状态</dt>
                            <dd className="mt-0.5 break-all font-medium text-neutral-700">{delivery.jobStatus ?? '-'}</dd>
                          </div>
                          <div className="min-w-0">
                            <dt className="text-neutral-400">失败分类</dt>
                            <dd className="mt-0.5 break-all font-medium text-neutral-700">{delivery.failureClass ?? '-'}</dd>
                          </div>
                          <div className="min-w-0">
                            <dt className="text-neutral-400">错误代码</dt>
                            <dd className="mt-0.5 break-all font-mono text-neutral-700">{delivery.lastErrorCode ?? '-'}</dd>
                          </div>
                          <div>
                            <dt className="text-neutral-400">Token 状态</dt>
                            <dd className="mt-0.5 font-medium text-neutral-700">{delivery.tokenState ?? '-'}</dd>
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
                          <div>
                            <dt className="text-neutral-400">裁决结果</dt>
                            <dd className="mt-0.5 break-all text-neutral-700">
                              {delivery.reconciliationDecision ?? '尚未裁决'}
                            </dd>
                          </div>
                          <div>
                            <dt className="text-neutral-400">处理动作</dt>
                            <dd className="mt-0.5 break-all text-neutral-700">{delivery.resolutionAction ?? '-'}</dd>
                          </div>
                        </dl>
                        {delivery.successorDeliveryId && (
                          <p className="mt-3 break-all border-t border-neutral-100 pt-3 font-mono text-xs text-emerald-700">
                            后继投递：{delivery.successorDeliveryId}
                          </p>
                        )}
                        {requiresReconciliation && (
                          <div className="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-neutral-100 pt-3">
                            <p className="text-xs text-amber-800">SMTP 结果未知，旧投递不会自动重发。</p>
                            {canReconcile && (
                              <button
                                type="button"
                                onClick={() => {
                                  reconciliation.reset()
                                  setConflictNotice(null)
                                  setSelected(delivery)
                                  setForm(initialReconciliationForm)
                                }}
                                className="inline-flex items-center gap-1.5 rounded bg-neutral-900 px-3 py-1.5 text-sm font-medium text-white hover:bg-neutral-700"
                              >
                                <ShieldCheck aria-hidden="true" className="h-4 w-4" />
                                人工裁决
                              </button>
                            )}
                          </div>
                        )}
                      </li>
                    )
                  })}
                </ul>
              )}
            </>
          )}
        </div>
      </div>

      {selected && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-3 sm:p-6">
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="mail-reconciliation-title"
            className="max-h-[calc(100vh-1.5rem)] w-full max-w-xl overflow-y-auto rounded-md border border-neutral-200 bg-white shadow-2xl"
          >
            <div className="flex items-start justify-between gap-4 border-b border-neutral-200 px-4 py-3 sm:px-5">
              <div className="min-w-0">
                <h3 id="mail-reconciliation-title" className="text-base font-semibold text-neutral-950">裁决未知邮件投递</h3>
                <p className="mt-1 break-all font-mono text-xs text-neutral-400">{selected.deliveryId}</p>
              </div>
              <button
                type="button"
                title="关闭"
                aria-label="关闭裁决窗口"
                onClick={closeReconciliation}
                disabled={reconciliation.isPending}
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded text-neutral-500 hover:bg-neutral-100 disabled:opacity-40"
              >
                <X aria-hidden="true" className="h-4 w-4" />
              </button>
            </div>

            <form onSubmit={submitReconciliation} className="space-y-5 p-4 sm:p-5">
              <div>
                <span className="block text-sm font-medium text-neutral-800">裁决结论</span>
                <p id="mail-reconciliation-decision-help" className="mt-1 text-xs text-neutral-500">
                  此操作不可撤销，请根据外部证据明确选择一项。
                </p>
                <div
                  role="group"
                  aria-describedby="mail-reconciliation-decision-help"
                  className="mt-2 grid grid-cols-2 rounded-md border border-neutral-300 p-1"
                >
                  {([
                    ['CONFIRMED_SENT', '确认已发送'],
                    ['CONFIRMED_NOT_SENT', '确认未发送'],
                  ] as const).map(([decision, text]) => (
                    <button
                      key={decision}
                      type="button"
                      aria-pressed={form.decision === decision}
                      onClick={() => setForm(current => ({ ...current, decision }))}
                      className={`min-h-10 rounded px-3 py-2 text-sm font-medium ${
                        form.decision === decision
                          ? 'bg-neutral-900 text-white'
                          : 'text-neutral-600 hover:bg-neutral-100'
                      }`}
                    >
                      {text}
                    </button>
                  ))}
                </div>
              </div>

              <div className={`border-l-4 p-3 text-sm ${
                form.decision ? 'border-amber-400 bg-amber-50 text-amber-950' : 'border-neutral-300 bg-neutral-50 text-neutral-600'
              }`}>
                {form.decision === 'CONFIRMED_SENT'
                  ? '确认后旧投递标记为已发送，不会生成新邮件。'
                  : form.decision === 'CONFIRMED_NOT_SENT'
                    ? selected.purpose === 'EMAIL_VERIFICATION'
                      ? '确认后旧投递永久关闭，并为仍待验证的账号创建全新的验证邮件。'
                      : '确认后旧密码重置投递永久关闭并作废原 Token；用户必须重新发起密码重置。'
                    : '尚未选择裁决结论。'}
              </div>

              <label className="block">
                <span className="text-sm font-medium text-neutral-800">证据来源</span>
                <select
                  required
                  value={form.evidenceSource}
                  onChange={event => setForm(current => ({
                    ...current,
                    evidenceSource: event.target.value as MailDeliveryReconciliationRequest['evidenceSource'],
                  }))}
                  className="mt-1.5 w-full rounded border border-neutral-300 bg-white px-3 py-2.5 text-sm outline-none focus:border-emerald-600"
                >
                  {evidenceSources.map(source => (
                    <option key={source.value} value={source.value}>{source.label}</option>
                  ))}
                </select>
              </label>

              <label className="block">
                <span className="text-sm font-medium text-neutral-800">证据引用</span>
                <input
                  required
                  maxLength={500}
                  value={form.evidenceReference}
                  onChange={event => setForm(current => ({ ...current, evidenceReference: event.target.value }))}
                  placeholder="工单号、日志查询条件或服务商记录编号"
                  className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-sm outline-none focus:border-emerald-600"
                />
              </label>

              <label className="block">
                <span className="text-sm font-medium text-neutral-800">裁决原因</span>
                <textarea
                  required
                  maxLength={500}
                  rows={4}
                  value={form.reason}
                  onChange={event => setForm(current => ({ ...current, reason: event.target.value }))}
                  className="mt-1.5 w-full resize-y rounded border border-neutral-300 px-3 py-2.5 text-sm outline-none focus:border-emerald-600"
                />
              </label>

              {reconciliation.isError && (
                <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">
                  {reconciliationError}
                </p>
              )}

              <div className="flex flex-wrap justify-end gap-2 border-t border-neutral-200 pt-4">
                <button
                  type="button"
                  onClick={closeReconciliation}
                  disabled={reconciliation.isPending}
                  className="rounded border border-neutral-300 px-4 py-2 text-sm text-neutral-700 hover:bg-neutral-50 disabled:opacity-40"
                >
                  取消
                </button>
                <button
                  type="submit"
                  disabled={
                    reconciliation.isPending
                    || !form.decision
                    || !form.evidenceReference.trim()
                    || !form.reason.trim()
                  }
                  className="rounded bg-neutral-900 px-4 py-2 text-sm font-medium text-white hover:bg-neutral-700 disabled:opacity-40"
                >
                  {reconciliation.isPending ? '提交中...' : '确认并记录裁决'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </>
  )
}

export default function AccountMailDeliveries() {
  const { accountId = '' } = useParams()
  const [searchParams] = useSearchParams()
  const { hasPermission } = useAdminAuth()

  return (
    <section>
      <header className="border-b border-neutral-200 pb-4">
        <Link
          to="/player-support/accounts"
          className="inline-flex items-center gap-1.5 text-sm text-neutral-600 hover:text-neutral-950"
        >
          <ArrowLeft aria-hidden="true" className="h-4 w-4" />
          返回玩家支持
        </Link>
        <h1 className="mt-3 text-xl font-semibold text-neutral-950">账号邮件投递</h1>
        <p className="mt-1 break-all font-mono text-xs text-neutral-500">{accountId}</p>
      </header>

      <AccountMailPanel
        key={accountId}
        accountId={accountId}
        canReconcile={hasPermission('account.mail.reconciliation.manage')}
        highlightedDeliveryId={searchParams.get('deliveryId') ?? undefined}
      />
    </section>
  )
}
