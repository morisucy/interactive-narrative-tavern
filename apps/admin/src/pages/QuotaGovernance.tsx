import { useEffect, useMemo, useState, type FormEvent } from 'react'
import {
  Archive,
  ArrowRightLeft,
  CheckCircle2,
  CirclePlay,
  GitCompareArrows,
  Plus,
  RotateCcw,
  SlidersHorizontal,
} from 'lucide-react'
import { useAdminAuth } from '../components/LoginGate'
import type { QuotaPlanRevision } from '../services/api'
import {
  useAccountsQuery,
  useCreateQuotaAssignmentMutation,
  useCreateQuotaPlanRevisionMutation,
  useQuotaAssignmentsQuery,
  useQuotaPlanRevisionsQuery,
  useScheduleQuotaMigrationMutation,
  useTransitionQuotaPlanRevisionMutation,
} from '../services/queries'

const lifecycleStyle: Record<string, string> = {
  DRAFT: 'border-neutral-300 bg-neutral-50 text-neutral-700',
  VALIDATED: 'border-sky-300 bg-sky-50 text-sky-800',
  ACTIVE: 'border-emerald-300 bg-emerald-50 text-emerald-800',
  RETIRED: 'border-amber-300 bg-amber-50 text-amber-900',
}

export default function QuotaGovernance() {
  const { hasPermission } = useAdminAuth()
  const plans = useQuotaPlanRevisionsQuery()
  const accounts = useAccountsQuery(1, 100)
  const createRevision = useCreateQuotaPlanRevisionMutation()
  const transition = useTransitionQuotaPlanRevisionMutation()
  const createAssignment = useCreateQuotaAssignmentMutation()
  const migrate = useScheduleQuotaMigrationMutation()
  const [planFilter, setPlanFilter] = useState('ALL')
  const [comparisonIds, setComparisonIds] = useState<string[]>([])
  const [reasons, setReasons] = useState<Record<string, string>>({})
  const [accountId, setAccountId] = useState('')
  const canReadAssignments = hasPermission('quota.assignment.read')
  const assignments = useQuotaAssignmentsQuery(accountId, canReadAssignments)

  const revisions = useMemo(() => plans.data ?? [], [plans.data])
  const planCodes = useMemo(
    () => [...new Set(revisions.map(revision => revision.planCode).filter(Boolean) as string[])],
    [revisions],
  )
  const visibleRevisions = planFilter === 'ALL'
    ? revisions
    : revisions.filter(revision => revision.planCode === planFilter)
  const activeRevisions = revisions.filter(revision => revision.lifecycle === 'ACTIVE')
  const selectedComparisons = comparisonIds
    .map(id => revisions.find(revision => revision.revisionId === id))
    .filter(Boolean) as QuotaPlanRevision[]

  useEffect(() => {
    if (!accountId && accounts.data?.items?.[0]?.accountId) setAccountId(accounts.data.items[0].accountId)
  }, [accountId, accounts.data?.items])

  const toggleComparison = (revisionId: string) => {
    setComparisonIds(current => current.includes(revisionId)
      ? current.filter(id => id !== revisionId)
      : [...current.slice(-1), revisionId])
  }

  const runTransition = (
    revision: QuotaPlanRevision,
    action: 'validate' | 'activate' | 'retire' | 'reactivate',
  ) => {
    const revisionId = revision.revisionId ?? ''
    const reason = reasons[revisionId]?.trim()
    if (!revisionId || !reason) return
    transition.mutate({ revisionId, action, reason }, {
      onSuccess: () => setReasons(current => ({ ...current, [revisionId]: '' })),
    })
  }

  return (
    <section className="space-y-8">
      <div className="flex items-start gap-3">
        <SlidersHorizontal className="mt-0.5 text-emerald-700" size={22} />
        <h1 className="text-xl font-semibold text-neutral-950">配额方案治理</h1>
      </div>

      {plans.isPending && <p className="text-sm text-neutral-500">正在加载方案修订...</p>}
      {plans.isError && <ErrorLine>方案修订加载失败</ErrorLine>}
      {(transition.isError || createRevision.isError) && <ErrorLine>方案操作失败，请检查状态、权限和审计原因。</ErrorLine>}

      {hasPermission('quota.plan.create') && <RevisionDraftForm pending={createRevision.isPending} onSubmit={body => createRevision.mutate(body)} />}

      <section aria-labelledby="revision-list-heading" className="space-y-4 border-t border-neutral-200 pt-6">
        <div className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <h2 id="revision-list-heading" className="text-base font-semibold text-neutral-900">修订版本</h2>
            <p className="mt-1 text-xs text-neutral-500">{visibleRevisions.length} 个版本</p>
          </div>
          <label className="text-sm text-neutral-700">
            方案
            <select value={planFilter} onChange={event => setPlanFilter(event.target.value)} className="ml-2 min-h-10 rounded border border-neutral-300 bg-white px-3">
              <option value="ALL">全部</option>
              {planCodes.map(code => <option key={code} value={code}>{code}</option>)}
            </select>
          </label>
        </div>

        <div className="hidden overflow-x-auto border-y border-neutral-200 bg-white md:block">
          <table className="min-w-[1180px] w-full text-left text-sm">
            <thead className="bg-neutral-50 text-xs text-neutral-500">
              <tr><th className="px-3 py-3">对比</th><th className="px-3 py-3">方案 / 版本</th><th className="px-3 py-3">状态</th><th className="px-3 py-3">日次数 / Token</th><th className="px-3 py-3">完整限额</th><th className="px-3 py-3">角色 / 冒险</th><th className="px-3 py-3">分配</th><th className="px-3 py-3">操作</th></tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {visibleRevisions.map(revision => (
                <tr key={revision.revisionId}>
                  <td className="px-3 py-3"><input aria-label={`对比 ${revision.revisionId}`} type="checkbox" checked={comparisonIds.includes(revision.revisionId ?? '')} onChange={() => toggleComparison(revision.revisionId ?? '')} /></td>
                  <td className="px-3 py-3"><p className="font-medium text-neutral-900">{revision.planName}</p><p className="font-mono text-xs text-neutral-500">{revision.planCode} · r{revision.revisionNo}</p></td>
                  <td className="px-3 py-3"><Lifecycle value={revision.lifecycle} /></td>
                  <td className="px-3 py-3 font-mono text-xs">{revision.dailyTurnLimit} / {revision.dailyTokenLimit}</td>
                  <td className="min-w-64 px-3 py-3"><LimitSummary revision={revision} /></td>
                  <td className="px-3 py-3 font-mono text-xs">{revision.maxCharacterCount} / {revision.maxActiveAdventureCount}</td>
                  <td className="px-3 py-3">{revision.assignmentCount ?? 0}</td>
                  <td className="min-w-72 px-3 py-3"><RevisionActions revision={revision} reason={reasons[revision.revisionId ?? ''] ?? ''} setReason={value => setReasons(current => ({ ...current, [revision.revisionId ?? '']: value }))} pending={transition.isPending} hasPermission={hasPermission} onAction={action => runTransition(revision, action)} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        <div className="space-y-3 md:hidden">
          {visibleRevisions.map(revision => (
            <article key={revision.revisionId} className="rounded-md border border-neutral-200 bg-white p-4">
              <div className="flex items-start justify-between gap-3"><div><h3 className="font-medium text-neutral-900">{revision.planName}</h3><p className="mt-1 font-mono text-xs text-neutral-500">{revision.planCode} · r{revision.revisionNo}</p></div><Lifecycle value={revision.lifecycle} /></div>
              <dl className="mt-4 grid grid-cols-2 gap-3 text-sm"><Value label="日次数" value={revision.dailyTurnLimit} /><Value label="日 Token" value={revision.dailyTokenLimit} /><Value label="角色 / 冒险" value={`${revision.maxCharacterCount} / ${revision.maxActiveAdventureCount}`} /><Value label="分配数" value={revision.assignmentCount} /></dl>
              <div className="mt-4 border-t border-neutral-100 pt-3"><p className="mb-2 text-xs font-medium text-neutral-500">完整限额</p><LimitSummary revision={revision} /></div>
              <label className="mt-4 flex min-h-8 items-center gap-2 text-sm text-neutral-700"><input aria-label={`对比 ${revision.revisionId}`} type="checkbox" checked={comparisonIds.includes(revision.revisionId ?? '')} onChange={() => toggleComparison(revision.revisionId ?? '')} />加入对比</label>
              <RevisionActions revision={revision} reason={reasons[revision.revisionId ?? ''] ?? ''} setReason={value => setReasons(current => ({ ...current, [revision.revisionId ?? '']: value }))} pending={transition.isPending} hasPermission={hasPermission} onAction={action => runTransition(revision, action)} />
            </article>
          ))}
        </div>
      </section>

      {selectedComparisons.length > 0 && <RevisionComparison revisions={selectedComparisons} />}

      {canReadAssignments && (
        <AssignmentWorkspace
          accounts={accounts.data?.items ?? []}
          accountId={accountId}
          setAccountId={setAccountId}
          assignments={assignments.data ?? []}
          revisions={activeRevisions}
          hasPermission={hasPermission}
          pending={createAssignment.isPending || migrate.isPending}
          error={createAssignment.isError || migrate.isError || assignments.isError}
          onAssign={(body) => createAssignment.mutate({ accountId, body })}
          onMigrate={(body) => migrate.mutate({ accountId, body })}
        />
      )}
    </section>
  )
}

function RevisionDraftForm({ pending, onSubmit }: { pending: boolean; onSubmit: (value: { planCode: string; body: Parameters<ReturnType<typeof useCreateQuotaPlanRevisionMutation>['mutate']>[0]['body'] }) => void }) {
  const submit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const number = (name: string) => Number(form.get(name))
    const profiles = String(form.get('profiles') ?? '').split(',').map(value => value.trim()).filter(Boolean)
    const limits = [
      { metric: 'GENERATION_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: number('generationLimit') },
      { metric: 'TOKEN_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: number('tokenLimit') },
      { metric: 'CONCURRENT_ATTEMPTS', windowUnit: 'CONCURRENT', windowSize: 1, limitAmount: number('concurrentLimit') },
    ]
    if (String(form.get('weeklyGenerationLimit') ?? '').trim()) {
      limits.push({ metric: 'GENERATION_COUNT', windowUnit: 'WEEK', windowSize: 1, limitAmount: number('weeklyGenerationLimit') })
    }
    if (String(form.get('weeklyTokenLimit') ?? '').trim()) {
      limits.push({ metric: 'TOKEN_COUNT', windowUnit: 'WEEK', windowSize: 1, limitAmount: number('weeklyTokenLimit') })
    }
    onSubmit({
      planCode: String(form.get('planCode') ?? '').trim().toUpperCase(),
      body: {
        planName: String(form.get('planName') ?? '').trim(),
        dailyTurnLimit: number('dailyTurns'),
        dailyTokenLimit: number('dailyTokens'),
        maxCharacterCount: number('characters'),
        maxActiveAdventureCount: number('adventures'),
        canUploadCustomWorld: form.get('customWorld') === 'on',
        eligibleModelProfileCodes: profiles,
        limits,
        reason: String(form.get('reason') ?? '').trim(),
      },
    })
  }
  return (
    <form onSubmit={submit} className="border-y border-neutral-200 bg-white py-5">
      <div className="mb-4 flex items-center gap-2"><Plus size={17} className="text-emerald-700" /><h2 className="text-base font-semibold text-neutral-900">创建修订草稿</h2></div>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Field name="planCode" label="方案代码" required defaultValue="FREE" />
        <Field name="planName" label="方案名称" required defaultValue="基础免费版" />
        <Field name="dailyTurns" label="日生成次数" type="number" required defaultValue="30" />
        <Field name="dailyTokens" label="日 Token" type="number" required defaultValue="120000" />
        <Field name="characters" label="最大角色数" type="number" required defaultValue="3" />
        <Field name="adventures" label="最大活跃冒险" type="number" required defaultValue="6" />
        <Field name="generationLimit" label="生成窗口上限" type="number" required defaultValue="30" />
        <Field name="tokenLimit" label="Token 窗口上限" type="number" required defaultValue="120000" />
        <Field name="concurrentLimit" label="并发上限" type="number" required defaultValue="2" />
        <Field name="weeklyGenerationLimit" label="周生成上限（可选）" type="number" />
        <Field name="weeklyTokenLimit" label="周 Token 上限（可选）" type="number" />
        <Field name="profiles" label="可用模型代码" required defaultValue="STANDARD_LOCAL" />
        <Field name="reason" label="创建原因" required />
        <label className="flex min-h-11 items-center gap-2 self-end text-sm text-neutral-700"><input name="customWorld" type="checkbox" />允许自定义世界</label>
      </div>
      <button type="submit" disabled={pending} className="mt-4 inline-flex min-h-10 items-center gap-2 rounded bg-emerald-700 px-4 text-sm font-medium text-white hover:bg-emerald-600 disabled:opacity-50"><Plus size={16} />创建 DRAFT</button>
    </form>
  )
}

function RevisionActions({ revision, reason, setReason, pending, hasPermission, onAction }: { revision: QuotaPlanRevision; reason: string; setReason: (value: string) => void; pending: boolean; hasPermission: (permission: string) => boolean; onAction: (action: 'validate' | 'activate' | 'retire' | 'reactivate') => void }) {
  const actions: { lifecycle: string; permission: string; action: 'validate' | 'activate' | 'retire' | 'reactivate'; label: string; icon: typeof CheckCircle2 }[] = [
    { lifecycle: 'DRAFT', permission: 'quota.plan.validate', action: 'validate', label: '校验', icon: CheckCircle2 },
    { lifecycle: 'VALIDATED', permission: 'quota.plan.activate', action: 'activate', label: '激活', icon: CirclePlay },
    { lifecycle: 'ACTIVE', permission: 'quota.plan.retire', action: 'retire', label: '退役', icon: Archive },
    { lifecycle: 'RETIRED', permission: 'quota.plan.reactivate', action: 'reactivate', label: '重新激活', icon: RotateCcw },
  ]
  const available = actions.filter(item => item.lifecycle === revision.lifecycle && hasPermission(item.permission))
  if (available.length === 0) return <span className="text-xs text-neutral-400">无可用操作</span>
  return <div className="mt-3 flex flex-wrap items-center gap-2 md:mt-0"><input aria-label={`${revision.revisionId} 操作原因`} value={reason} maxLength={500} onChange={event => setReason(event.target.value)} placeholder="操作原因" className="min-h-9 min-w-40 flex-1 rounded border border-neutral-300 px-2 text-xs" />{available.map(item => <button key={item.action} type="button" disabled={pending || !reason.trim()} onClick={() => onAction(item.action)} className="inline-flex min-h-9 items-center gap-1.5 rounded border border-neutral-300 px-2.5 text-xs font-medium text-neutral-800 hover:bg-neutral-50 disabled:opacity-40"><item.icon size={14} />{item.label}</button>)}</div>
}

function RevisionComparison({ revisions }: { revisions: QuotaPlanRevision[] }) {
  const limitKeys = [...new Set(revisions.flatMap(revision =>
    (revision.limits ?? []).map(limit => limitKey(limit.metric, limit.windowUnit, limit.windowSize)),
  ))].sort()
  const rows: [string, (revision: QuotaPlanRevision) => unknown][] = [
    ['状态', revision => revision.lifecycle], ['日生成次数', revision => revision.dailyTurnLimit], ['日 Token', revision => revision.dailyTokenLimit], ['最大角色数', revision => revision.maxCharacterCount], ['最大活跃冒险', revision => revision.maxActiveAdventureCount], ['自定义世界', revision => revision.canUploadCustomWorld ? '允许' : '禁止'], ['模型代码', revision => revision.eligibleModelProfileCodes?.join(', ')], ['内容哈希', revision => revision.contentHash],
    ...limitKeys.map(key => [
      `限额 · ${limitLabel(key)}`,
      (revision: QuotaPlanRevision) => revision.limits?.find(limit =>
        limitKey(limit.metric, limit.windowUnit, limit.windowSize) === key,
      )?.limitAmount ?? '-',
    ] as [string, (revision: QuotaPlanRevision) => unknown]),
  ]
  return <section aria-labelledby="comparison-heading" className="border-t border-neutral-200 pt-6"><div className="mb-3 flex items-center gap-2"><GitCompareArrows size={17} className="text-emerald-700" /><h2 id="comparison-heading" className="text-base font-semibold text-neutral-900">版本对比</h2></div><div className="overflow-x-auto border-y border-neutral-200 bg-white"><table className="min-w-[620px] w-full text-sm"><thead className="bg-neutral-50"><tr><th className="px-3 py-2 text-left text-xs text-neutral-500">字段</th>{revisions.map(revision => <th key={revision.revisionId} className="px-3 py-2 text-left">{revision.planCode} r{revision.revisionNo}</th>)}</tr></thead><tbody className="divide-y divide-neutral-100">{rows.map(([label, value]) => <tr key={label}><th className="px-3 py-2 text-left text-xs font-medium text-neutral-500">{label}</th>{revisions.map(revision => <td key={revision.revisionId} className="max-w-80 break-all px-3 py-2 text-neutral-800">{String(value(revision) ?? '-')}</td>)}</tr>)}</tbody></table></div></section>
}

function AssignmentWorkspace({ accounts, accountId, setAccountId, assignments, revisions, hasPermission, pending, error, onAssign, onMigrate }: { accounts: { accountId?: string; email?: string; nickname?: string }[]; accountId: string; setAccountId: (value: string) => void; assignments: { assignmentId?: string; planCode?: string; planName?: string; revisionNo?: number; effectiveFrom?: string; effectiveTo?: string; assignmentSource?: string }[]; revisions: QuotaPlanRevision[]; hasPermission: (permission: string) => boolean; pending: boolean; error: boolean; onAssign: (body: { quotaPlanRevisionId: string; effectiveFrom: string; effectiveTo?: string; reason: string }) => void; onMigrate: (body: { quotaPlanRevisionId: string; effectiveFrom: string; reason: string }) => void }) {
  const [revisionId, setRevisionId] = useState('')
  const [effectiveFrom, setEffectiveFrom] = useState(() => localDateTimeAfterHours(1))
  const [effectiveTo, setEffectiveTo] = useState('')
  const [reason, setReason] = useState('')
  useEffect(() => { if (!revisionId && revisions[0]?.revisionId) setRevisionId(revisions[0].revisionId) }, [revisionId, revisions])
  const normalizedFrom = effectiveFrom ? new Date(effectiveFrom).toISOString() : ''
  const submit = (mode: 'assign' | 'migrate') => {
    if (!accountId || !revisionId || !normalizedFrom || !reason.trim()) return
    if (mode === 'migrate') onMigrate({ quotaPlanRevisionId: revisionId, effectiveFrom: normalizedFrom, reason: reason.trim() })
    else onAssign({ quotaPlanRevisionId: revisionId, effectiveFrom: normalizedFrom, effectiveTo: effectiveTo ? new Date(effectiveTo).toISOString() : undefined, reason: reason.trim() })
  }
  return <section aria-labelledby="assignment-heading" className="space-y-4 border-t border-neutral-200 pt-6"><div className="flex items-center gap-2"><ArrowRightLeft size={17} className="text-emerald-700" /><h2 id="assignment-heading" className="text-base font-semibold text-neutral-900">账号分配与迁移</h2></div><label className="block max-w-xl text-sm text-neutral-700">账号<select value={accountId} onChange={event => setAccountId(event.target.value)} className="mt-1 min-h-11 w-full rounded border border-neutral-300 bg-white px-3">{accounts.map(account => <option key={account.accountId} value={account.accountId}>{account.nickname ?? account.email ?? account.accountId} ({account.email ?? account.accountId})</option>)}</select></label>{error && <ErrorLine>分配操作失败，请检查时间范围、目标状态和权限。</ErrorLine>}<div className="grid gap-3 border-y border-neutral-200 bg-white py-4 sm:grid-cols-2 lg:grid-cols-5"><label className="text-sm text-neutral-700">目标版本<select value={revisionId} onChange={event => setRevisionId(event.target.value)} className="mt-1 min-h-10 w-full rounded border border-neutral-300 px-2">{revisions.map(revision => <option key={revision.revisionId} value={revision.revisionId}>{revision.planCode} r{revision.revisionNo}</option>)}</select></label><Field label="开始时间" type="datetime-local" value={effectiveFrom} onChange={setEffectiveFrom} /><Field label="结束时间" type="datetime-local" value={effectiveTo} onChange={setEffectiveTo} /><Field label="操作原因" value={reason} onChange={setReason} /><div className="flex flex-wrap items-end gap-2">{hasPermission('quota.assignment.create') && <button type="button" disabled={pending || !reason.trim()} onClick={() => submit('assign')} className="min-h-10 rounded border border-neutral-300 px-3 text-sm hover:bg-neutral-50 disabled:opacity-40">创建分配</button>}{hasPermission('quota.assignment.migrate') && <button type="button" disabled={pending || !reason.trim()} onClick={() => submit('migrate')} className="inline-flex min-h-10 items-center gap-2 rounded bg-neutral-900 px-3 text-sm text-white hover:bg-neutral-700 disabled:opacity-40"><ArrowRightLeft size={15} />安排迁移</button>}</div></div><div className="hidden overflow-x-auto border-y border-neutral-200 md:block"><table className="w-full min-w-[680px] text-left text-sm"><thead className="bg-neutral-50 text-xs text-neutral-500"><tr><th className="px-3 py-2">方案</th><th className="px-3 py-2">来源</th><th className="px-3 py-2">开始</th><th className="px-3 py-2">结束</th></tr></thead><tbody className="divide-y divide-neutral-100">{assignments.map(item => <tr key={item.assignmentId}><td className="px-3 py-3">{item.planName}<span className="ml-2 font-mono text-xs text-neutral-500">{item.planCode} r{item.revisionNo}</span></td><td className="px-3 py-3">{item.assignmentSource}</td><td className="px-3 py-3">{formatDate(item.effectiveFrom)}</td><td className="px-3 py-3">{formatDate(item.effectiveTo)}</td></tr>)}</tbody></table></div><div className="space-y-2 md:hidden">{assignments.map(item => <article key={item.assignmentId} className="rounded-md border border-neutral-200 bg-white p-3"><div className="flex justify-between gap-2"><strong className="text-sm">{item.planName}</strong><span className="text-xs text-neutral-500">{item.assignmentSource}</span></div><p className="mt-1 font-mono text-xs text-neutral-500">{item.planCode} r{item.revisionNo}</p><p className="mt-3 text-xs text-neutral-600">{formatDate(item.effectiveFrom)} 至 {formatDate(item.effectiveTo)}</p></article>)}</div></section>
}

function Field(props: { name?: string; label: string; type?: string; required?: boolean; defaultValue?: string; value?: string; onChange?: (value: string) => void }) {
  return <label className="text-sm text-neutral-700">{props.label}<input name={props.name} type={props.type ?? 'text'} required={props.required} min={props.type === 'number' ? 0 : undefined} defaultValue={props.onChange ? undefined : props.defaultValue} value={props.onChange ? props.value : undefined} onChange={props.onChange ? event => props.onChange?.(event.target.value) : undefined} className="mt-1 min-h-10 w-full rounded border border-neutral-300 px-3" /></label>
}

function Lifecycle({ value }: { value?: string }) { return <span className={`inline-flex rounded border px-2 py-1 text-xs font-medium ${lifecycleStyle[value ?? ''] ?? lifecycleStyle.DRAFT}`}>{value ?? '-'}</span> }
function LimitSummary({ revision }: { revision: QuotaPlanRevision }) { return <ul className="space-y-1 font-mono text-xs text-neutral-700">{(revision.limits ?? []).map(limit => { const key = limitKey(limit.metric, limit.windowUnit, limit.windowSize); return <li key={key}>{limitLabel(key)}: {limit.limitAmount ?? 0}</li> })}</ul> }
function limitKey(metric?: string, windowUnit?: string, windowSize?: number) { return `${metric ?? '-'}|${windowUnit ?? '-'}|${windowSize ?? 1}` }
function limitLabel(key: string) { const [metric, unit, size] = key.split('|'); return `${metric} · ${size} ${unit}` }
function Value({ label, value }: { label: string; value: unknown }) { return <div><dt className="text-xs text-neutral-500">{label}</dt><dd className="mt-1 font-mono text-sm text-neutral-800">{String(value ?? '-')}</dd></div> }
function ErrorLine({ children }: { children: string }) { return <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">{children}</p> }
function formatDate(value?: string) { return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value)) : '持续有效' }
function localDateTimeAfterHours(hours: number) { const value = new Date(Date.now() + hours * 60 * 60 * 1000); const offset = value.getTimezoneOffset() * 60 * 1000; return new Date(value.getTime() - offset).toISOString().slice(0, 16) }
