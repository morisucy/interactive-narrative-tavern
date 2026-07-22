import { useMemo, useState, type FormEvent } from 'react'
import {
  Activity,
  CirclePlay,
  Database,
  FlaskConical,
  PlugZap,
  RefreshCw,
  Square,
  Trash2,
} from 'lucide-react'
import {
  generateBrowserNarrative,
  probeBrowserModel,
  type BrowserModelProbe,
  type BrowserModelScenario,
} from '../services/browserModels'
import {
  attachExpectedEphemeralProviderRevision,
  DEFAULT_EPHEMERAL_PROVIDER_PRESET_ID,
  DEFAULT_EPHEMERAL_PROVIDER_SCOPE,
  EPHEMERAL_PROVIDER_PRESETS,
  resolveEphemeralProviderDraft,
  type EphemeralProviderDraft,
  type EphemeralProviderPresetId,
} from '../services/ephemeralProviderPresets'
import type { TestScenarioActivation, TestScenarioDefinition } from '../services/api'
import {
  useActivateTestScenarioMutation,
  useApplyTestFixtureMutation,
  useConfigureEphemeralProviderMutation,
  useDeactivateTestScenarioMutation,
  useDisableEphemeralProviderMutation,
  useProbeEphemeralProviderMutation,
  useTestConsoleQuery,
} from '../services/queries'

const scenarioNames: Record<string, string> = {
  EMAIL_VERIFICATION_BYPASS: '邮箱验证绕过',
  CLOCK_FIXED: '受控业务时钟',
  FAKE_LLM_SUCCESS: 'Fake LLM 成功',
  FAKE_LLM_MALFORMED: 'Fake LLM 格式错误',
  FAKE_LLM_EMPTY: 'Fake LLM 空响应',
  FAKE_LLM_FAILURE: 'Fake LLM 调用失败',
  FAKE_LLM_TIMEOUT: 'Fake LLM 超时',
  FAKE_LLM_SLOW: 'Fake LLM 慢响应',
  GENERATION_CANCEL_PENDING: '生成取消竞争',
  MAIL_TRANSIENT_FAILURE: '邮件临时故障',
  MAIL_PERMANENT_FAILURE: '邮件永久失败',
  MAIL_INDETERMINATE: '邮件投递结果不确定',
  BROWSER_OLLAMA: '浏览器 Ollama',
  BROWSER_LM_STUDIO: '浏览器 LM Studio',
}

const fixtureNames: Record<string, string> = {
  M1_CLEAN: 'M1 干净场景',
}

type BrowserModelCheck = BrowserModelProbe & { sample: string }

function formatDate(value?: string) {
  if (!value) return '-'
  return new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).format(new Date(value))
}

function defaultParameter(code: string, parameter: string) {
  if (parameter === 'instant') return new Date().toISOString()
  if (parameter === 'delayMs') return '1500'
  if (parameter === 'baseUrl' && code === 'BROWSER_OLLAMA') return 'http://127.0.0.1:11434'
  if (parameter === 'baseUrl' && code === 'BROWSER_LM_STUDIO') return 'http://127.0.0.1:1234/v1'
  if (parameter === 'model') return ''
  return ''
}

function ScenarioCard({
  definition,
  active,
}: {
  definition: TestScenarioDefinition
  active?: TestScenarioActivation
}) {
  const code = definition.code ?? ''
  const [scope, setScope] = useState('global')
  const [ttlSeconds, setTtlSeconds] = useState(900)
  const [parameters, setParameters] = useState<Record<string, string>>(() =>
    Object.fromEntries((definition.parameters ?? []).map(parameter => [parameter, defaultParameter(code, parameter)])),
  )
  const activate = useActivateTestScenarioMutation()

  const handleSubmit = (event: FormEvent) => {
    event.preventDefault()
    activate.mutate({ code, body: { scope, ttlSeconds, parameters } })
  }

  return (
    <form onSubmit={handleSubmit} className="flex min-h-56 flex-col rounded-md border border-neutral-200 bg-white p-4 shadow-sm">
      <div className="flex min-w-0 items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-xs font-medium text-neutral-500">{definition.category}</p>
          <h3 className="mt-1 break-words text-sm font-semibold text-neutral-950">{scenarioNames[code] ?? code}</h3>
        </div>
        <span className={`shrink-0 rounded border px-2 py-1 text-xs font-medium ${active ? 'border-emerald-300 bg-emerald-50 text-emerald-800' : 'border-neutral-200 bg-neutral-50 text-neutral-500'}`}>
          {active ? '已启用' : '关闭'}
        </span>
      </div>

      <div className="mt-4 grid grid-cols-2 gap-3">
        <label className="min-w-0 text-xs text-neutral-600">
          Scope
          <input
            value={scope}
            onChange={event => setScope(event.target.value)}
            className="mt-1.5 w-full rounded border border-neutral-300 px-2.5 py-2 text-sm text-neutral-950 outline-none focus:border-emerald-600"
            required
          />
        </label>
        <label className="min-w-0 text-xs text-neutral-600">
          TTL（秒）
          <input
            type="number"
            min={1}
            max={3600}
            value={ttlSeconds}
            onChange={event => setTtlSeconds(Number(event.target.value))}
            className="mt-1.5 w-full rounded border border-neutral-300 px-2.5 py-2 text-sm text-neutral-950 outline-none focus:border-emerald-600"
            required
          />
        </label>
      </div>

      {(definition.parameters ?? []).map(parameter => (
        <label key={parameter} className="mt-3 text-xs text-neutral-600">
          {parameter}
          <input
            value={parameters[parameter] ?? ''}
            onChange={event => setParameters(current => ({ ...current, [parameter]: event.target.value }))}
            className="mt-1.5 w-full rounded border border-neutral-300 px-2.5 py-2 text-sm text-neutral-950 outline-none focus:border-emerald-600"
            required
          />
        </label>
      ))}

      <div className="mt-auto pt-4">
        <button
          type="submit"
          disabled={!code || activate.isPending}
          className="inline-flex min-h-9 items-center gap-2 rounded bg-neutral-950 px-3 py-2 text-sm font-medium text-white hover:bg-neutral-800 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <CirclePlay size={16} />
          {activate.isPending ? '启用中' : '启用'}
        </button>
        {activate.isError && <p role="alert" className="mt-2 text-xs text-red-700">场景启用失败</p>}
      </div>
    </form>
  )
}

export default function TestConsole() {
  const status = useTestConsoleQuery()
  const deactivate = useDeactivateTestScenarioMutation()
  const applyFixture = useApplyTestFixtureMutation()
  const configureProvider = useConfigureEphemeralProviderMutation()
  const disableProvider = useDisableEphemeralProviderMutation()
  const probeProvider = useProbeEphemeralProviderMutation()
  const [providerPreset, setProviderPreset] = useState<EphemeralProviderPresetId>(DEFAULT_EPHEMERAL_PROVIDER_PRESET_ID)
  const [customProvider, setCustomProvider] = useState<EphemeralProviderDraft>({ baseUrl: '', model: '' })
  const [providerScope, setProviderScope] = useState(DEFAULT_EPHEMERAL_PROVIDER_SCOPE)
  const [providerKey, setProviderKey] = useState('')
  const [providerTtl, setProviderTtl] = useState(900)
  const [browserProbes, setBrowserProbes] = useState<Record<string, BrowserModelCheck | 'pending' | 'error'>>({})
  const providerDraft = resolveEphemeralProviderDraft(providerPreset, customProvider)

  const activeByCode = useMemo(
    () => new Map((status.data?.activeScenarios ?? []).map(active => [active.code, active])),
    [status.data?.activeScenarios],
  )

  const handleProviderSubmit = (event: FormEvent) => {
    event.preventDefault()
    const request = attachExpectedEphemeralProviderRevision(
      {
        scope: providerScope,
        baseUrl: providerDraft.baseUrl,
        model: providerDraft.model,
        apiKey: providerKey,
        ttlSeconds: providerTtl,
      },
      status.data?.ephemeralProviders ?? [],
    )
    setProviderKey('')
    configureProvider.mutate(
      request,
      {
        onSettled: () => configureProvider.reset(),
      },
    )
  }

  const handleProviderPresetChange = (value: string) => {
    setProviderPreset(value as EphemeralProviderPresetId)
    setProviderKey('')
  }

  const handleBrowserProbe = async (active: TestScenarioActivation) => {
    const code = active.code as BrowserModelScenario
    const baseUrl = active.parameters?.baseUrl
    const model = active.parameters?.model
    const key = `${code}:${active.scope}`
    if (!baseUrl || !model) return
    setBrowserProbes(current => ({ ...current, [key]: 'pending' }))
    try {
      const result = await probeBrowserModel(code, baseUrl)
      const sample = await generateBrowserNarrative(
        code,
        baseUrl,
        model,
        'Return a short JSON object with one narrative field confirming the local model is ready.',
      )
      setBrowserProbes(current => ({ ...current, [key]: { ...result, sample } }))
    } catch {
      setBrowserProbes(current => ({ ...current, [key]: 'error' }))
    }
  }

  if (status.isLoading) {
    return <p className="text-sm text-neutral-500">正在加载测试控制台...</p>
  }

  if (status.isError) {
    return (
      <div className="border-l-4 border-red-500 bg-red-50 p-4 text-sm text-red-900">
        Test Console 当前不可用。
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-7xl space-y-10">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-neutral-200 pb-5">
        <div>
          <div className="flex items-center gap-2 text-emerald-700">
            <FlaskConical size={18} />
            <span className="text-xs font-semibold uppercase">Local / Test</span>
          </div>
          <h1 className="mt-2 text-2xl font-semibold text-neutral-950">测试控制台</h1>
        </div>
        <button
          type="button"
          title="刷新"
          aria-label="刷新"
          onClick={() => status.refetch()}
          className="flex h-10 w-10 items-center justify-center rounded border border-neutral-300 bg-white text-neutral-700 hover:bg-neutral-50"
        >
          <RefreshCw size={17} />
        </button>
      </header>

      <section aria-labelledby="active-heading">
        <div className="mb-4 flex items-end justify-between gap-4">
          <div>
            <h2 id="active-heading" className="text-lg font-semibold text-neutral-950">活动场景</h2>
            <p className="mt-1 text-sm text-neutral-500">{status.data?.activeScenarios?.length ?? 0} 个启用项</p>
          </div>
        </div>
        {(status.data?.activeScenarios?.length ?? 0) === 0 ? (
          <p className="border-y border-neutral-200 py-5 text-sm text-neutral-500">当前没有活动场景</p>
        ) : (
          <div className="divide-y divide-neutral-200 border-y border-neutral-200 bg-white">
            {(status.data?.activeScenarios ?? []).map(active => (
              <div key={`${active.code}:${active.scope}`} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
                <div className="min-w-0">
                  <p className="break-words text-sm font-medium text-neutral-950">{scenarioNames[active.code ?? ''] ?? active.code}</p>
                  <p className="mt-1 text-xs text-neutral-500">{active.scope} · {formatDate(active.expiresAt)}</p>
                  {(() => {
                    const probe = browserProbes[`${active.code}:${active.scope}`]
                    if (probe === 'error') return <p role="alert" className="mt-1 text-xs text-red-700">本地模型连接失败</p>
                    if (probe && probe !== 'pending') return (
                      <div className="mt-1 text-xs text-emerald-700">
                        <p>{probe.modelCount} 个模型可用</p>
                        <p className="mt-1 max-w-2xl break-words text-neutral-600">{probe.sample}</p>
                      </div>
                    )
                    return null
                  })()}
                </div>
                <div className="flex flex-wrap gap-2">
                  {(active.code === 'BROWSER_OLLAMA' || active.code === 'BROWSER_LM_STUDIO') && (
                    <button
                      type="button"
                      disabled={browserProbes[`${active.code}:${active.scope}`] === 'pending'}
                      onClick={() => handleBrowserProbe(active)}
                      className="inline-flex min-h-9 items-center gap-2 rounded border border-emerald-300 bg-emerald-50 px-3 py-2 text-sm font-medium text-emerald-800 hover:bg-emerald-100 disabled:opacity-50"
                    >
                      <Activity size={14} />
                      {browserProbes[`${active.code}:${active.scope}`] === 'pending' ? '生成中' : '测试生成'}
                    </button>
                  )}
                  <button
                    type="button"
                    disabled={deactivate.isPending}
                    onClick={() => deactivate.mutate({ code: active.code ?? '', scope: active.scope ?? '' })}
                    className="inline-flex min-h-9 items-center gap-2 rounded border border-neutral-300 px-3 py-2 text-sm font-medium text-neutral-700 hover:bg-neutral-50 disabled:opacity-50"
                  >
                    <Square size={14} />停用
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section aria-labelledby="scenario-heading">
        <h2 id="scenario-heading" className="text-lg font-semibold text-neutral-950">场景目录</h2>
        <div className="mt-4 grid grid-cols-1 gap-4 lg:grid-cols-2 xl:grid-cols-3">
          {(status.data?.catalog ?? []).map(definition => (
            <ScenarioCard
              key={definition.code}
              definition={definition}
              active={activeByCode.get(definition.code)}
            />
          ))}
        </div>
      </section>

      <section aria-labelledby="fixture-heading" className="border-t border-neutral-200 pt-8">
        <h2 id="fixture-heading" className="text-lg font-semibold text-neutral-950">Fixtures</h2>
        <div className="mt-4 divide-y divide-neutral-200 border-y border-neutral-200 bg-white">
          {(status.data?.fixtureCatalog ?? []).map(code => (
            <div key={code} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
              <p className="text-sm font-medium text-neutral-950">{fixtureNames[code] ?? code}</p>
              <button
                type="button"
                disabled={applyFixture.isPending}
                onClick={() => applyFixture.mutate(code)}
                className="inline-flex min-h-9 items-center gap-2 rounded bg-neutral-950 px-3 py-2 text-sm font-medium text-white hover:bg-neutral-800 disabled:opacity-50"
              >
                <Database size={15} />{applyFixture.isPending ? '应用中' : '应用'}
              </button>
            </div>
          ))}
        </div>
        {applyFixture.isSuccess && (
          <p className="mt-3 text-sm text-emerald-700">
            已创建 {applyFixture.data.createdAccounts} 个账号，恢复 {applyFixture.data.restoredAccounts} 个账号。
          </p>
        )}
        {applyFixture.isError && <p role="alert" className="mt-3 text-sm text-red-700">Fixture 应用失败</p>}
      </section>

      <section aria-labelledby="provider-heading" className="border-t border-neutral-200 pt-8">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <h2 id="provider-heading" className="text-lg font-semibold text-neutral-950">临时在线 Provider</h2>
            <p className="mt-1 text-sm text-neutral-500">
              {status.data?.ephemeralProviders?.length ?? 0} 个已配置作用域
            </p>
          </div>
        </div>

        {(status.data?.ephemeralProviders?.length ?? 0) > 0 && (
          <div className="mt-4 divide-y divide-neutral-200 border-y border-neutral-200 bg-white">
            {(status.data?.ephemeralProviders ?? []).map(provider => (
              <div key={provider.scope} className="flex flex-wrap items-center justify-between gap-3 px-4 py-3">
                <div className="min-w-0">
                  <p className="break-words text-sm font-medium text-neutral-950">{provider.model}</p>
                  <p className="mt-1 text-xs text-neutral-500">{provider.scope} · {formatDate(provider.expiresAt)}</p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => probeProvider.mutate(provider.scope ?? '')}
                    disabled={probeProvider.isPending}
                    className="inline-flex min-h-9 items-center gap-2 rounded border border-neutral-300 px-3 py-2 text-sm font-medium text-neutral-700 hover:bg-neutral-50 disabled:opacity-50"
                  >
                    <Activity size={15} />探测
                  </button>
                  <button
                    type="button"
                    onClick={() => disableProvider.mutate({
                      scope: provider.scope ?? '',
                      revisionId: provider.revisionId ?? '',
                    })}
                    disabled={disableProvider.isPending || !provider.scope || !provider.revisionId}
                    className="inline-flex min-h-9 items-center gap-2 rounded border border-red-300 bg-red-50 px-3 py-2 text-sm font-medium text-red-800 hover:bg-red-100 disabled:opacity-50"
                  >
                    <Trash2 size={15} />清除
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}

        <form onSubmit={handleProviderSubmit} className="mt-5 grid grid-cols-1 gap-4 border-y border-neutral-200 bg-white py-5 md:grid-cols-2 xl:grid-cols-4">
          <label className="text-xs text-neutral-600">
            Provider
            <select
              value={providerPreset}
              onChange={event => handleProviderPresetChange(event.target.value)}
              className="mt-1.5 w-full rounded border border-neutral-300 bg-white px-3 py-2.5 text-base text-neutral-950 outline-none focus:border-emerald-600"
            >
              {EPHEMERAL_PROVIDER_PRESETS.map(preset => (
                <option key={preset.id} value={preset.id}>{preset.label}</option>
              ))}
            </select>
          </label>
          <label className="text-xs text-neutral-600">
            Scope
            <input
              value={providerScope}
              onChange={event => setProviderScope(event.target.value)}
              className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-base text-neutral-950 outline-none focus:border-emerald-600"
              required
            />
          </label>
          <label className="text-xs text-neutral-600 xl:col-span-2">
            HTTPS Base URL
            <input
              type="url"
              value={providerDraft.baseUrl}
              onChange={event => setCustomProvider(current => ({ ...current, baseUrl: event.target.value }))}
              readOnly={providerPreset !== 'custom'}
              className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-base text-neutral-950 outline-none read-only:bg-neutral-50 read-only:text-neutral-600 focus:border-emerald-600"
              required
            />
          </label>
          <label className="text-xs text-neutral-600">
            Model
            <input
              value={providerDraft.model}
              onChange={event => setCustomProvider(current => ({ ...current, model: event.target.value }))}
              readOnly={providerPreset !== 'custom'}
              className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-base text-neutral-950 outline-none read-only:bg-neutral-50 read-only:text-neutral-600 focus:border-emerald-600"
              required
            />
          </label>
          <label className="text-xs text-neutral-600">
            TTL（秒）
            <input
              type="number"
              min={1}
              max={3600}
              value={providerTtl}
              onChange={event => setProviderTtl(Number(event.target.value))}
              className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-base text-neutral-950 outline-none focus:border-emerald-600"
              required
            />
          </label>
          <label className="text-xs text-neutral-600 xl:col-span-2">
            API Key
            <input
              type="password"
              name="ephemeral-provider-api-key"
              autoComplete="new-password"
              spellCheck={false}
              value={providerKey}
              onChange={event => setProviderKey(event.target.value)}
              className="mt-1.5 w-full rounded border border-neutral-300 px-3 py-2.5 text-base text-neutral-950 outline-none focus:border-emerald-600"
              required
            />
          </label>
          <div className="flex items-end">
            <button
              type="submit"
              disabled={configureProvider.isPending}
              className="inline-flex min-h-11 w-full items-center justify-center gap-2 rounded bg-neutral-950 px-4 py-2.5 text-sm font-medium text-white hover:bg-neutral-800 disabled:opacity-50"
            >
              <PlugZap size={16} />{configureProvider.isPending ? '配置中' : '配置'}
            </button>
          </div>
        </form>
        {probeProvider.data && (
          <p className="mt-3 text-sm text-neutral-700">
            HTTP {probeProvider.data.providerStatus} · {probeProvider.data.latencyMs} ms
          </p>
        )}
        {(configureProvider.isError || probeProvider.isError) && (
          <p role="alert" className="mt-3 text-sm text-red-700">Provider 操作失败</p>
        )}
      </section>
    </div>
  )
}
