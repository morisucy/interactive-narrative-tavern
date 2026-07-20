import { useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { Activity, Archive, CheckCircle2, Plus, RefreshCw, RotateCcw, Send } from 'lucide-react'
import {
  useCreateGenerationPolicyReleaseMutation,
  useCreateModelProfileRevisionMutation,
  useGenerationAttemptDiagnosticsQuery,
  useGenerationGovernanceWorkspaceQuery,
  useTransitionGenerationPolicyReleaseMutation,
  useTransitionModelProfileRevisionMutation,
} from '../services/queries'
import type {
  CreateGenerationPolicyRequest,
  GenerationAttemptDiagnostics,
  GenerationPolicyRelease,
  ModelProfileRevision,
  ProviderRouteHealth,
} from '../services/api'
import { useAdminAuth } from '../components/LoginGate'

type Tab = 'profiles' | 'policies' | 'routes' | 'attempts'
type Action = 'validate' | 'activate' | 'retire' | 'reactivate'

const tabs: Array<{ id: Tab; label: string }> = [
  { id: 'profiles', label: '模型档位' },
  { id: 'policies', label: '生成策略' },
  { id: 'routes', label: '路由健康' },
  { id: 'attempts', label: '尝试诊断' },
]

export default function GenerationGovernance() {
  const { hasPermission } = useAdminAuth()
  const canReadConfig = hasPermission('generation.config.read')
  const canReadAttempts = hasPermission('generation.attempt.diagnostics.read')
  const canReadRoutes = hasPermission('provider-route.read')
  const [tab, setTab] = useState<Tab>(canReadConfig ? 'profiles' : canReadRoutes ? 'routes' : 'attempts')
  const workspace = useGenerationGovernanceWorkspaceQuery()
  const attempts = useGenerationAttemptDiagnosticsQuery(50, canReadAttempts)
  const [comparison, setComparison] = useState<string[]>([])
  const profiles = workspace.data?.modelProfileRevisions ?? []
  const policies = workspace.data?.generationPolicyReleases ?? []

  function selectTab(next: Tab) {
    setTab(next)
    setComparison([])
  }

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-3 border-b border-neutral-200 pb-4">
        <div>
          <p className="text-xs font-semibold uppercase text-emerald-700">Generation</p>
          <h1 className="mt-1 text-2xl font-semibold text-neutral-950">生成治理</h1>
        </div>
        <button type="button" onClick={() => { workspace.refetch(); if (canReadAttempts) attempts.refetch() }} title="刷新" className="inline-flex h-10 items-center gap-2 rounded border border-neutral-300 px-3 text-sm hover:bg-neutral-50">
          <RefreshCw size={16} /> 刷新
        </button>
      </header>

      <div role="tablist" aria-label="生成治理视图" className="flex max-w-full gap-1 overflow-x-auto border-b border-neutral-200">
        {tabs.filter(item => (item.id === 'profiles' || item.id === 'policies' ? canReadConfig : item.id === 'routes' ? canReadRoutes : canReadAttempts)).map(item => (
          <button key={item.id} type="button" role="tab" aria-selected={tab === item.id} onClick={() => selectTab(item.id)} className={`min-h-10 whitespace-nowrap border-b-2 px-4 text-sm font-medium ${tab === item.id ? 'border-emerald-600 text-emerald-700' : 'border-transparent text-neutral-600 hover:text-neutral-950'}`}>
            {item.label}
          </button>
        ))}
      </div>

      {workspace.isLoading && <p className="text-sm text-neutral-500">正在加载...</p>}
      {workspace.isError && <ErrorLine>生成治理工作区加载失败</ErrorLine>}
      {tab === 'profiles' && canReadConfig && <Profiles revisions={profiles} routes={canReadRoutes ? workspace.data?.providerRoutes ?? [] : []} comparison={comparison} onCompare={setComparison} hasPermission={hasPermission} />}
      {tab === 'policies' && canReadConfig && <Policies releases={policies} comparison={comparison} onCompare={setComparison} hasPermission={hasPermission} />}
      {tab === 'routes' && <Routes routes={canReadRoutes ? workspace.data?.providerRoutes ?? [] : []} />}
      {tab === 'attempts' && canReadAttempts && <Attempts attempts={attempts.data ?? []} loading={attempts.isLoading} error={attempts.isError} />}
    </div>
  )
}

function Profiles({ revisions, routes, comparison, onCompare, hasPermission }: {
  revisions: ModelProfileRevision[]
  routes: ProviderRouteHealth[]
  comparison: string[]
  onCompare: (ids: string[]) => void
  hasPermission: (permission: string) => boolean
}) {
  const create = useCreateModelProfileRevisionMutation()
  const transition = useTransitionModelProfileRevisionMutation()
  const [reason, setReason] = useState<Record<string, string>>({})
  const [form, setForm] = useState({ code: '', name: '', tier: 'STANDARD', output: 'narrative-json-v1', maxTokens: 4096, routes: [] as string[], reason: '' })
  const compared = comparison.map(id => revisions.find(item => item.revisionId === id)).filter(Boolean) as ModelProfileRevision[]

  async function submit(event: FormEvent) {
    event.preventDefault()
    await create.mutateAsync({
      profileCode: form.code,
      body: { profileName: form.name, capabilityTier: form.tier, outputContract: form.output, maxTokensPerAttempt: form.maxTokens, providerRouteCodes: form.routes, reason: form.reason },
    })
    setForm({ code: '', name: '', tier: 'STANDARD', output: 'narrative-json-v1', maxTokens: 4096, routes: [], reason: '' })
  }

  function toggle(id: string) {
    onCompare(comparison.includes(id) ? comparison.filter(value => value !== id) : [...comparison.slice(-1), id])
  }

  return <div className="space-y-6">
    {hasPermission('model-profile.create') && <form onSubmit={submit} className="border-b border-neutral-200 pb-6">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="档位代码" value={form.code} onChange={value => setForm({ ...form, code: value.toUpperCase() })} required />
        <Field label="档位名称" value={form.name} onChange={value => setForm({ ...form, name: value })} required />
        <Field label="能力层级" value={form.tier} onChange={value => setForm({ ...form, tier: value.toUpperCase() })} required />
        <NumberField label="单次 Token 上限" value={form.maxTokens} onChange={value => setForm({ ...form, maxTokens: value })} />
        <Field label="输出契约" value={form.output} onChange={value => setForm({ ...form, output: value })} required />
        <Field label="创建原因" value={form.reason} onChange={value => setForm({ ...form, reason: value })} required />
        <fieldset className="sm:col-span-2">
          <legend className="text-xs font-medium text-neutral-600">部署路由</legend>
          <div className="mt-2 flex flex-wrap gap-3">
            {routes.map(route => <label key={route.routeCode} className="inline-flex items-center gap-2 text-sm"><input type="checkbox" checked={form.routes.includes(route.routeCode ?? '')} onChange={() => { const code = route.routeCode ?? ''; setForm({ ...form, routes: form.routes.includes(code) ? form.routes.filter(item => item !== code) : [...form.routes, code] }) }} />{route.routeCode}</label>)}
          </div>
        </fieldset>
      </div>
      {create.isError && <ErrorLine>模型档位草稿创建失败</ErrorLine>}
      <button disabled={create.isPending || form.routes.length === 0} className="mt-4 inline-flex min-h-10 items-center gap-2 rounded bg-neutral-950 px-4 text-sm font-medium text-white disabled:opacity-50"><Plus size={16} />创建修订草稿</button>
    </form>}

    {compared.length === 2 && <Comparison title="档位版本对比" left={profileFacts(compared[0])} right={profileFacts(compared[1])} />}
    <RevisionTable headers={['版本', '能力与契约', '路由', '状态', '操作']} rows={revisions.map(revision => ({
      id: revision.revisionId ?? '',
      cells: [<IdBlock key="id" title={`${revision.profileCode} · R${revision.revisionNo}`} id={revision.revisionId} />, <span key="cap" className="font-mono text-xs">{revision.capabilityTier}<br />{revision.outputContract}<br />{revision.maxTokensPerAttempt} tokens</span>, <span key="routes" className="font-mono text-xs">{revision.providerRouteCodes?.join(' → ') || '-'}</span>, <Lifecycle key="state" value={revision.lifecycle} />],
      mobile: profileFacts(revision),
      actions: <ActionArea id={revision.revisionId ?? ''} lifecycle={revision.lifecycle} reason={reason[revision.revisionId ?? ''] ?? ''} setReason={value => setReason({ ...reason, [revision.revisionId ?? '']: value })} pending={transition.isPending} onAction={action => transition.mutate({ revisionId: revision.revisionId ?? '', action, reason: reason[revision.revisionId ?? ''] ?? '' })} permissions={{ validate: hasPermission('model-profile.validate'), activate: hasPermission('model-profile.activate'), retire: hasPermission('model-profile.retire'), reactivate: hasPermission('model-profile.reactivate') }} compare={comparison.includes(revision.revisionId ?? '')} onCompare={() => toggle(revision.revisionId ?? '')} />,
    }))} />
  </div>
}

function Policies({ releases, comparison, onCompare, hasPermission }: { releases: GenerationPolicyRelease[]; comparison: string[]; onCompare: (ids: string[]) => void; hasPermission: (permission: string) => boolean }) {
  const create = useCreateGenerationPolicyReleaseMutation()
  const transition = useTransitionGenerationPolicyReleaseMutation()
  const [reason, setReason] = useState<Record<string, string>>({})
  const [form, setForm] = useState({ code: '', name: '', schema: 'intavern.world.v1', output: 'narrative-json-v1', maxRequests: 2, structured: true, reason: '' })
  const compared = comparison.map(id => releases.find(item => item.releaseId === id)).filter(Boolean) as GenerationPolicyRelease[]

  async function submit(event: FormEvent) {
    event.preventDefault()
    const rules: CreateGenerationPolicyRequest['rules'] = { maxProviderRequests: form.maxRequests, requiresStructuredOutput: form.structured }
    await create.mutateAsync({ policyCode: form.code, body: { policyName: form.name, worldSchemaVersion: form.schema, outputContract: form.output, rules, reason: form.reason } })
    setForm({ code: '', name: '', schema: 'intavern.world.v1', output: 'narrative-json-v1', maxRequests: 2, structured: true, reason: '' })
  }

  function toggle(id: string) { onCompare(comparison.includes(id) ? comparison.filter(value => value !== id) : [...comparison.slice(-1), id]) }

  return <div className="space-y-6">
    {hasPermission('generation-policy.create') && <form onSubmit={submit} className="border-b border-neutral-200 pb-6">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Field label="策略代码" value={form.code} onChange={value => setForm({ ...form, code: value.toUpperCase() })} required />
        <Field label="策略名称" value={form.name} onChange={value => setForm({ ...form, name: value })} required />
        <Field label="World Schema" value={form.schema} onChange={value => setForm({ ...form, schema: value })} required />
        <Field label="输出契约" value={form.output} onChange={value => setForm({ ...form, output: value })} required />
        <NumberField label="Provider 请求上限" value={form.maxRequests} min={1} max={2} onChange={value => setForm({ ...form, maxRequests: value })} />
        <Field label="创建原因" value={form.reason} onChange={value => setForm({ ...form, reason: value })} required />
        <label className="flex items-center gap-2 self-end pb-2 text-sm"><input type="checkbox" checked={form.structured} onChange={event => setForm({ ...form, structured: event.target.checked })} />强制结构化输出</label>
      </div>
      {create.isError && <ErrorLine>生成策略草稿创建失败</ErrorLine>}
      <button disabled={create.isPending} className="mt-4 inline-flex min-h-10 items-center gap-2 rounded bg-neutral-950 px-4 text-sm font-medium text-white disabled:opacity-50"><Plus size={16} />创建发布草稿</button>
    </form>}

    {compared.length === 2 && <Comparison title="策略版本对比" left={policyFacts(compared[0])} right={policyFacts(compared[1])} />}
    <RevisionTable headers={['版本', '兼容契约', '规则', '状态', '操作']} rows={releases.map(release => ({
      id: release.releaseId ?? '',
      cells: [<IdBlock key="id" title={`${release.policyCode} · R${release.releaseNo}`} id={release.releaseId} />, <span key="compat" className="font-mono text-xs">{release.worldSchemaVersion}<br />{release.outputContract}</span>, <pre key="rules" className="max-w-56 whitespace-pre-wrap text-xs">{JSON.stringify(release.rules)}</pre>, <Lifecycle key="state" value={release.lifecycle} />],
      mobile: policyFacts(release),
      actions: <ActionArea id={release.releaseId ?? ''} lifecycle={release.lifecycle} reason={reason[release.releaseId ?? ''] ?? ''} setReason={value => setReason({ ...reason, [release.releaseId ?? '']: value })} pending={transition.isPending} onAction={action => transition.mutate({ releaseId: release.releaseId ?? '', action, reason: reason[release.releaseId ?? ''] ?? '' })} permissions={{ validate: hasPermission('generation-policy.validate'), activate: hasPermission('generation-policy.activate'), retire: hasPermission('generation-policy.retire'), reactivate: hasPermission('generation-policy.reactivate') }} compare={comparison.includes(release.releaseId ?? '')} onCompare={() => toggle(release.releaseId ?? '')} />,
    }))} />
  </div>
}

function Routes({ routes }: { routes: ProviderRouteHealth[] }) {
  return <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-3">{routes.map(route => <article key={route.routeCode} className="rounded border border-neutral-200 p-4">
    <div className="flex items-center justify-between gap-3"><h2 className="font-mono text-sm font-semibold">{route.routeCode}</h2><Health value={route.health} /></div>
    <dl className="mt-4 grid grid-cols-3 gap-3"><Value label="24h 请求" value={route.recentRequestCount} /><Value label="成功" value={route.successCount} /><Value label="失败" value={route.failureCount} /><Value label="最近状态" value={route.lastStatus} /><Value label="模型" value={route.lastProviderModel} /><Value label="最近使用" value={formatDate(route.lastUsedAt)} /></dl>
  </article>)}</div>
}

function Attempts({ attempts, loading, error }: { attempts: GenerationAttemptDiagnostics[]; loading: boolean; error: boolean }) {
  const [status, setStatus] = useState('ALL')
  const filtered = useMemo(() => status === 'ALL' ? attempts : attempts.filter(item => item.status === status), [attempts, status])
  if (loading) return <p className="text-sm text-neutral-500">正在加载...</p>
  if (error) return <ErrorLine>生成尝试诊断加载失败</ErrorLine>
  return <div className="space-y-4">
    <label className="block max-w-xs text-xs font-medium text-neutral-600">状态<select value={status} onChange={event => setStatus(event.target.value)} className="mt-1 min-h-10 w-full rounded border border-neutral-300 px-3"><option>ALL</option>{['STARTED', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'INVALID_OUTPUT', 'CANCELLED'].map(value => <option key={value}>{value}</option>)}</select></label>
    {filtered.map(attempt => <details key={attempt.attemptId} className="rounded border border-neutral-200 p-4">
      <summary className="cursor-pointer list-none"><div className="flex flex-wrap items-center justify-between gap-3"><IdBlock title={attempt.commandId ?? attempt.attemptId ?? '-'} id={attempt.attemptId} /><div className="flex items-center gap-3"><Lifecycle value={attempt.status} /><span className="font-mono text-xs text-neutral-500">{attempt.durationMs ?? '-'} ms</span></div></div></summary>
      <dl className="mt-4 grid gap-3 border-t border-neutral-100 pt-4 sm:grid-cols-2 lg:grid-cols-4"><Value label="Adventure" value={attempt.adventureId} /><Value label="Account" value={attempt.accountId} /><Value label="Model Profile" value={attempt.modelProfileRevisionId} /><Value label="Policy" value={attempt.generationPolicyReleaseId} /><Value label="Job" value={`${attempt.job?.status ?? '-'} · delivery ${attempt.job?.deliveryCount ?? 0}`} /><Value label="Quota" value={`${attempt.quota?.reservationStatus ?? '-'} · ${attempt.quota?.settledTokens ?? 0} tokens`} /><Value label="取消请求" value={formatDate(attempt.cancellationRequestedAt)} /><Value label="Trace" value={attempt.requestTraceId} /></dl>
      <div className="mt-4 overflow-x-auto"><table className="min-w-[720px] w-full text-left text-xs"><thead className="border-b text-neutral-500"><tr><th className="p-2">Request</th><th className="p-2">Route</th><th className="p-2">状态</th><th className="p-2">模型</th><th className="p-2">Tokens</th><th className="p-2">耗时</th><th className="p-2">失败分类</th></tr></thead><tbody>{attempt.providerRequests?.map(request => <tr key={request.requestNo} className="border-b border-neutral-100"><td className="p-2">#{request.requestNo}</td><td className="p-2 font-mono">{request.providerRouteCode}</td><td className="p-2">{request.status}</td><td className="p-2">{request.providerModel ?? '-'}</td><td className="p-2">{(request.promptTokens ?? 0) + (request.completionTokens ?? 0)}</td><td className="p-2">{request.durationMs ?? '-'} ms</td><td className="p-2">{request.failureCode ?? '-'}</td></tr>)}</tbody></table></div>
    </details>)}
  </div>
}

function RevisionTable({ headers, rows }: { headers: string[]; rows: Array<{ id: string; cells: ReactNode[]; mobile: Array<[string, unknown]>; actions: ReactNode }> }) {
  return <>
    <div className="hidden overflow-x-auto md:block"><table className="min-w-[980px] w-full text-left text-sm"><thead className="border-b border-neutral-300 text-xs text-neutral-500"><tr>{headers.map(header => <th key={header} className="p-3">{header}</th>)}</tr></thead><tbody>{rows.map(row => <tr key={row.id} className="border-b border-neutral-100 align-top">{row.cells.map((cell, index) => <td key={index} className="p-3">{cell}</td>)}<td className="p-3">{row.actions}</td></tr>)}</tbody></table></div>
    <div className="space-y-3 md:hidden">{rows.map(row => <article key={row.id} className="rounded border border-neutral-200 p-4"><dl className="grid grid-cols-2 gap-3">{row.mobile.map(([label, value]) => <Value key={label} label={label} value={value} />)}</dl><div className="mt-4 border-t border-neutral-100 pt-4">{row.actions}</div></article>)}</div>
  </>
}

function ActionArea({ id, lifecycle, reason, setReason, pending, onAction, permissions, compare, onCompare }: { id: string; lifecycle?: string; reason: string; setReason: (value: string) => void; pending: boolean; onAction: (action: Action) => void; permissions: Record<Action, boolean>; compare: boolean; onCompare: () => void }) {
  const actions: Array<{ action: Action; label: string; icon: ReactNode }> = lifecycle === 'DRAFT' ? [{ action: 'validate', label: '校验', icon: <CheckCircle2 size={14} /> }] : lifecycle === 'VALIDATED' ? [{ action: 'activate', label: '激活', icon: <Send size={14} /> }] : lifecycle === 'ACTIVE' ? [{ action: 'retire', label: '退役', icon: <Archive size={14} /> }] : lifecycle === 'RETIRED' ? [{ action: 'reactivate', label: '重新激活', icon: <RotateCcw size={14} /> }] : []
  const availableActions = actions.filter(item => permissions[item.action])
  return <div className="min-w-52 space-y-2"><label className="flex items-center gap-2 text-xs"><input aria-label={`对比 ${id}`} type="checkbox" checked={compare} onChange={onCompare} />加入对比</label>{availableActions.length > 0 && <><input aria-label={`${id} 操作原因`} value={reason} onChange={event => setReason(event.target.value)} placeholder="操作原因" className="min-h-9 w-full rounded border border-neutral-300 px-2 text-xs" />{availableActions.map(item => <button key={item.action} type="button" disabled={pending || !reason.trim()} onClick={() => onAction(item.action)} className="inline-flex min-h-9 items-center gap-1.5 rounded border border-neutral-300 px-3 text-xs font-medium hover:bg-neutral-50 disabled:opacity-50">{item.icon}{item.label}</button>)}</>}{availableActions.length === 0 && <span className="text-xs text-neutral-500">无可用操作</span>}</div>
}

function Comparison({ title, left, right }: { title: string; left: Array<[string, unknown]>; right: Array<[string, unknown]> }) {
  const labels = Array.from(new Set([...left.map(([label]) => label), ...right.map(([label]) => label)]))
  const leftMap = new Map(left); const rightMap = new Map(right)
  return <section className="border-y border-neutral-200 py-5"><h2 className="text-base font-semibold">{title}</h2><div className="mt-3 overflow-x-auto"><table className="min-w-[640px] w-full text-sm"><tbody>{labels.map(label => <tr key={label} className="border-b border-neutral-100"><th className="w-48 p-2 text-left text-xs text-neutral-500">{label}</th><td className="p-2 font-mono text-xs">{String(leftMap.get(label) ?? '-')}</td><td className="p-2 font-mono text-xs">{String(rightMap.get(label) ?? '-')}</td></tr>)}</tbody></table></div></section>
}

function profileFacts(value: ModelProfileRevision): Array<[string, unknown]> { return [['版本', `${value.profileCode} · R${value.revisionNo}`], ['Revision ID', value.revisionId], ['状态', value.lifecycle], ['能力层级', value.capabilityTier], ['输出契约', value.outputContract], ['路由', value.providerRouteCodes?.join(' → ')], ['Token 上限', value.maxTokensPerAttempt], ['内容哈希', value.contentHash]] }
function policyFacts(value: GenerationPolicyRelease): Array<[string, unknown]> { return [['版本', `${value.policyCode} · R${value.releaseNo}`], ['Release ID', value.releaseId], ['状态', value.lifecycle], ['World Schema', value.worldSchemaVersion], ['输出契约', value.outputContract], ['规则', JSON.stringify(value.rules)], ['内容哈希', value.contentHash]] }
function Field({ label, value, onChange, required = false }: { label: string; value: string; onChange: (value: string) => void; required?: boolean }) { return <label className="block text-xs font-medium text-neutral-600">{label}<input required={required} value={value} onChange={event => onChange(event.target.value)} className="mt-1 min-h-10 w-full rounded border border-neutral-300 px-3 text-sm" /></label> }
function NumberField({ label, value, onChange, min = 1, max }: { label: string; value: number; onChange: (value: number) => void; min?: number; max?: number }) { return <label className="block text-xs font-medium text-neutral-600">{label}<input type="number" min={min} max={max} value={value} onChange={event => onChange(Number(event.target.value))} className="mt-1 min-h-10 w-full rounded border border-neutral-300 px-3 text-sm" /></label> }
function IdBlock({ title, id }: { title: string; id?: string }) { return <div><div className="font-medium text-neutral-900">{title}</div><div className="mt-1 break-all font-mono text-xs text-neutral-500">{id}</div></div> }
function Value({ label, value }: { label: string; value: unknown }) { return <div><dt className="text-xs text-neutral-500">{label}</dt><dd className="mt-1 break-words font-mono text-xs text-neutral-800">{String(value ?? '-')}</dd></div> }
function Lifecycle({ value }: { value?: string }) { const active = ['ACTIVE', 'SUCCEEDED', 'ACCEPTED'].includes(value ?? ''); return <span className={`inline-flex rounded border px-2 py-1 text-xs font-medium ${active ? 'border-emerald-300 bg-emerald-50 text-emerald-800' : value === 'RETIRED' || value === 'CANCELLED' ? 'border-neutral-300 bg-neutral-100 text-neutral-700' : 'border-amber-300 bg-amber-50 text-amber-800'}`}>{value ?? '-'}</span> }
function Health({ value }: { value?: string }) { return <span className={`inline-flex items-center gap-1.5 text-xs font-medium ${value === 'HEALTHY' ? 'text-emerald-700' : value === 'UNKNOWN' ? 'text-neutral-500' : 'text-red-700'}`}><Activity size={14} />{value ?? 'UNKNOWN'}</span> }
function ErrorLine({ children }: { children: string }) { return <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">{children}</p> }
function formatDate(value?: string) { return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value)) : '-' }
