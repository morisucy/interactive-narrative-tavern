import { useEffect, useMemo, useState } from 'react'
import { Gauge, Plus } from 'lucide-react'
import { useAdminAuth } from '../components/LoginGate'
import {
  useAccountQuotaQuery,
  useAccountsQuery,
  useAppendQuotaAdjustmentMutation,
} from '../services/queries'

const metricLabels: Record<string, string> = {
  GENERATION_COUNT: '生成次数',
  TOKEN_COUNT: 'Token',
  CONCURRENT_ATTEMPTS: '并发生成',
}

export default function Quota() {
  const { hasPermission } = useAdminAuth()
  const accountsQuery = useAccountsQuery(1, 100)
  const accounts = useMemo(() => accountsQuery.data?.items ?? [], [accountsQuery.data?.items])
  const [accountId, setAccountId] = useState('')
  const quotaQuery = useAccountQuotaQuery(accountId)
  const adjustment = useAppendQuotaAdjustmentMutation()
  const [metric, setMetric] = useState('GENERATION_COUNT')
  const [amount, setAmount] = useState('')
  const [reason, setReason] = useState('')
  const [effectiveTo, setEffectiveTo] = useState(() => localDateTimeAfterHours(24))
  const [permanent, setPermanent] = useState(false)
  const adjustmentEnd = effectiveTo ? new Date(effectiveTo) : null
  const validPeriod = permanent || (
    adjustmentEnd !== null
    && !Number.isNaN(adjustmentEnd.getTime())
    && adjustmentEnd.getTime() > Date.now()
  )

  useEffect(() => {
    if (!accountId && accounts[0]?.accountId) setAccountId(accounts[0].accountId)
  }, [accountId, accounts])

  const submit = () => {
    const parsed = Number(amount)
    if (!accountId || !Number.isSafeInteger(parsed) || parsed === 0 || !reason.trim() || !validPeriod) return
    adjustment.mutate({
      accountId,
      body: {
        metric,
        amount: parsed,
        reason: reason.trim(),
        effectiveFrom: new Date().toISOString(),
        effectiveTo: permanent ? undefined : adjustmentEnd?.toISOString(),
      },
    }, {
      onSuccess: () => {
        setAmount('')
        setReason('')
        setEffectiveTo(localDateTimeAfterHours(24))
        setPermanent(false)
      },
    })
  }

  return (
    <section>
      <div className="mb-5 flex items-start gap-3">
        <Gauge className="mt-0.5 text-emerald-700" size={22} />
        <div>
          <h1 className="text-xl font-semibold text-neutral-950">配额与用量</h1>
        </div>
      </div>

      <label className="block max-w-xl text-sm font-medium text-neutral-700">
        账号
        <select
          value={accountId}
          onChange={event => setAccountId(event.target.value)}
          className="mt-2 min-h-11 w-full rounded border border-neutral-300 bg-white px-3 text-sm outline-none focus:border-emerald-600"
        >
          {accounts.map(account => (
            <option key={account.accountId} value={account.accountId}>
              {account.nickname ?? account.email ?? account.accountId} ({account.email ?? account.accountId})
            </option>
          ))}
        </select>
      </label>

      {quotaQuery.isPending && accountId && <p className="mt-6 text-sm text-neutral-500">正在加载配额...</p>}
      {quotaQuery.isError && <p role="alert" className="mt-6 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">配额加载失败</p>}

      {quotaQuery.data && (
        <>
          <div className="mt-6 border-y border-neutral-200 bg-white">
            <div className="grid grid-cols-2 gap-4 border-b border-neutral-200 px-4 py-4 sm:grid-cols-4">
              <div><p className="text-xs text-neutral-500">方案</p><p className="mt-1 text-sm font-medium">{quotaQuery.data.planName}</p></div>
              <div><p className="text-xs text-neutral-500">Revision</p><p className="mt-1 break-all text-sm">{quotaQuery.data.quotaPlanRevisionId}</p></div>
              <div><p className="text-xs text-neutral-500">生效时间</p><p className="mt-1 text-sm">{formatDate(quotaQuery.data.effectiveFrom)}</p></div>
              <div><p className="text-xs text-neutral-500">结束时间</p><p className="mt-1 text-sm">{formatDate(quotaQuery.data.effectiveTo)}</p></div>
            </div>
            <div className="divide-y divide-neutral-100">
              {(quotaQuery.data.meters ?? []).map(meter => (
                <div key={`${meter.metric}-${meter.windowUnit}-${meter.windowSize}`} className="grid grid-cols-2 gap-3 px-4 py-4 sm:grid-cols-[1.4fr_repeat(4,1fr)_1.6fr] sm:items-center">
                  <div className="col-span-2 sm:col-span-1"><p className="text-sm font-medium text-neutral-900">{metricLabels[meter.metric ?? ''] ?? meter.metric}</p><p className="text-xs text-neutral-500">{meter.windowUnit === 'CONCURRENT' ? '实时' : `${meter.windowSize ?? 1} ${meter.windowUnit}`}</p></div>
                  <MeterValue label="上限" value={meter.limit} />
                  <MeterValue label="已用" value={meter.consumed} />
                  <MeterValue label="预占" value={meter.reserved} />
                  <MeterValue label="剩余" value={meter.remaining} emphasis />
                  <div className="col-span-2 sm:col-span-1"><p className="text-xs text-neutral-500">重置时间</p><p className="mt-1 text-sm text-neutral-700">{formatDate(meter.resetAt)}</p></div>
                </div>
              ))}
            </div>
          </div>

          {hasPermission('quota.adjustment.create') && (
            <div className="mt-8 max-w-3xl border-t border-neutral-300 pt-6">
              <h2 className="text-base font-semibold text-neutral-900">追加修正</h2>
              <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-[1fr_9rem_2fr_1.4fr_auto] lg:items-end">
                <label className="text-sm text-neutral-700">指标<select value={metric} onChange={event => setMetric(event.target.value)} className="mt-1 min-h-11 w-full rounded border border-neutral-300 bg-white px-3"><option value="GENERATION_COUNT">生成次数</option><option value="TOKEN_COUNT">Token</option><option value="CONCURRENT_ATTEMPTS">并发生成</option></select></label>
                <label className="text-sm text-neutral-700">增减量<input type="number" value={amount} onChange={event => setAmount(event.target.value)} className="mt-1 min-h-11 w-full rounded border border-neutral-300 px-3" /></label>
                <label className="text-sm text-neutral-700">原因<input value={reason} maxLength={500} onChange={event => setReason(event.target.value)} className="mt-1 min-h-11 w-full rounded border border-neutral-300 px-3" /></label>
                <div>
                  <label className="text-sm text-neutral-700">结束时间<input type="datetime-local" value={effectiveTo} disabled={permanent} onChange={event => setEffectiveTo(event.target.value)} className="mt-1 min-h-11 w-full rounded border border-neutral-300 px-3 disabled:bg-neutral-100 disabled:text-neutral-400" /></label>
                  <label className="mt-2 flex min-h-6 items-center gap-2 text-sm text-neutral-700"><input type="checkbox" checked={permanent} onChange={event => setPermanent(event.target.checked)} />永久调整</label>
                </div>
                <button type="button" onClick={submit} disabled={adjustment.isPending || !amount || !reason.trim() || !validPeriod} className="inline-flex min-h-11 items-center justify-center gap-2 rounded bg-neutral-900 px-4 text-sm text-white hover:bg-neutral-700 disabled:opacity-40"><Plus size={16} />追加</button>
              </div>
              {!validPeriod && <p className="mt-3 text-sm text-red-700">结束时间必须晚于当前时间，或明确选择永久调整。</p>}
              {adjustment.isError && <p role="alert" className="mt-3 text-sm text-red-700">修正追加失败，请检查额度与有效期。</p>}
            </div>
          )}
        </>
      )}
    </section>
  )
}

function MeterValue({ label, value, emphasis = false }: { label: string; value?: number; emphasis?: boolean }) {
  return <div><p className="text-xs text-neutral-500">{label}</p><p className={`mt-1 font-mono text-sm ${emphasis ? 'font-semibold text-emerald-700' : 'text-neutral-800'}`}>{value ?? 0}</p></div>
}

function formatDate(value?: string): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value)) : '-'
}

function localDateTimeAfterHours(hours: number): string {
  const value = new Date(Date.now() + hours * 60 * 60 * 1000)
  const offset = value.getTimezoneOffset() * 60 * 1000
  return new Date(value.getTime() - offset).toISOString().slice(0, 16)
}
