import { useState, type FormEvent } from 'react'
import type { AdminAuditLog } from '../services/api'
import { useAuditLogsQuery } from '../services/queries'

const PAGE_SIZE = 20

type FilterForm = {
  actor: string
  action: string
  target: string
  from: string
  to: string
}

const EMPTY_FILTERS: FilterForm = { actor: '', action: '', target: '', from: '', to: '' }

function formatDateTime(value?: string): string {
  if (!value) return '-'
  return new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(value))
}

// datetime-local yields a zone-less local string; normalise to an ISO instant
// so the Java endpoint receives the same format its parser expects.
function toInstant(localValue: string): string | undefined {
  if (!localValue) return undefined
  const parsed = new Date(localValue)
  return Number.isNaN(parsed.getTime()) ? undefined : parsed.toISOString()
}

export default function AuditLogs() {
  const [draft, setDraft] = useState<FilterForm>(EMPTY_FILTERS)
  const [applied, setApplied] = useState<FilterForm>(EMPTY_FILTERS)
  const [page, setPage] = useState(1)

  const query = useAuditLogsQuery({
    actor: applied.actor.trim() || undefined,
    action: applied.action.trim() || undefined,
    target: applied.target.trim() || undefined,
    from: toInstant(applied.from),
    to: toInstant(applied.to),
    page,
    limit: PAGE_SIZE,
  })

  const entries = query.data?.items ?? []
  const total = query.data?.total ?? 0
  const lastPage = Math.max(1, Math.ceil(total / PAGE_SIZE))
  const error = query.isError
    ? '审计日志加载失败，请检查筛选条件（时间需为有效范围）。'
    : ''

  const submit = (event: FormEvent) => {
    event.preventDefault()
    setPage(1)
    setApplied(draft)
  }

  const reset = () => {
    setDraft(EMPTY_FILTERS)
    setApplied(EMPTY_FILTERS)
    setPage(1)
  }

  const update = (key: keyof FilterForm) => (event: { target: { value: string } }) =>
    setDraft(current => ({ ...current, [key]: event.target.value }))

  const target = (entry: AdminAuditLog) =>
    entry.targetId ? `${entry.targetType ?? 'ACCOUNT'} · ${entry.targetId}` : (entry.targetType ?? '-')

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">审计日志</h1>
        <p className="mt-1 text-sm text-neutral-500">
          按操作者、对象、动作和时间范围查询敏感操作记录。记录只读且仅含操作元数据，不含 LLM 原始内容。
        </p>
      </div>

      <form onSubmit={submit} className="mb-5 grid grid-cols-1 gap-3 rounded-md border border-neutral-200 bg-white p-4 sm:grid-cols-2 lg:grid-cols-5">
        <label className="flex flex-col text-xs font-medium text-neutral-600">
          操作者账号
          <input
            value={draft.actor}
            onChange={update('actor')}
            placeholder="actor account id"
            className="mt-1 rounded border border-neutral-300 px-2 py-1.5 text-sm outline-none focus:border-emerald-600"
          />
        </label>
        <label className="flex flex-col text-xs font-medium text-neutral-600">
          对象账号
          <input
            value={draft.target}
            onChange={update('target')}
            placeholder="target account id"
            className="mt-1 rounded border border-neutral-300 px-2 py-1.5 text-sm outline-none focus:border-emerald-600"
          />
        </label>
        <label className="flex flex-col text-xs font-medium text-neutral-600">
          动作
          <input
            value={draft.action}
            onChange={update('action')}
            placeholder="ACCOUNT_ROLE_ASSIGNED"
            className="mt-1 rounded border border-neutral-300 px-2 py-1.5 text-sm outline-none focus:border-emerald-600"
          />
        </label>
        <label className="flex flex-col text-xs font-medium text-neutral-600">
          起始时间
          <input
            type="datetime-local"
            value={draft.from}
            onChange={update('from')}
            className="mt-1 rounded border border-neutral-300 px-2 py-1.5 text-sm outline-none focus:border-emerald-600"
          />
        </label>
        <label className="flex flex-col text-xs font-medium text-neutral-600">
          截止时间
          <input
            type="datetime-local"
            value={draft.to}
            onChange={update('to')}
            className="mt-1 rounded border border-neutral-300 px-2 py-1.5 text-sm outline-none focus:border-emerald-600"
          />
        </label>
        <div className="flex items-end gap-2 sm:col-span-2 lg:col-span-5">
          <button
            type="submit"
            className="rounded bg-neutral-900 px-4 py-1.5 text-sm text-white hover:bg-neutral-700"
          >
            查询
          </button>
          <button
            type="button"
            onClick={reset}
            className="rounded border border-neutral-300 px-4 py-1.5 text-sm text-neutral-700 hover:bg-neutral-50"
          >
            重置
          </button>
        </div>
      </form>

      {error && <p role="alert" className="mb-4 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">{error}</p>}
      {query.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}

      {query.isSuccess && (
        <>
          <div className="hidden overflow-x-auto rounded-md border border-neutral-200 bg-white lg:block">
            <table className="w-full text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
                <tr>
                  <th className="px-4 py-3">时间</th>
                  <th className="px-4 py-3">操作者</th>
                  <th className="px-4 py-3">动作</th>
                  <th className="px-4 py-3">对象</th>
                  <th className="px-4 py-3">TraceId</th>
                  <th className="px-4 py-3">详情</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {entries.map(entry => (
                  <tr key={entry.id} className="align-top">
                    <td className="whitespace-nowrap px-4 py-3 text-neutral-500">{formatDateTime(entry.createdAt)}</td>
                    <td className="px-4 py-3 font-mono text-xs text-neutral-700">{entry.actorAccountId ?? '-'}</td>
                    <td className="px-4 py-3 font-medium text-neutral-900">{entry.action ?? '-'}</td>
                    <td className="px-4 py-3 font-mono text-xs text-neutral-700">{target(entry)}</td>
                    <td className="px-4 py-3 font-mono text-xs text-neutral-400">{entry.traceId ?? '-'}</td>
                    <td className="px-4 py-3 text-xs text-neutral-600">
                      <code className="break-all">{entry.detail ?? '-'}</code>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="space-y-3 lg:hidden">
            {entries.map(entry => (
              <article key={entry.id} className="rounded-md border border-neutral-200 bg-white p-4">
                <div className="flex items-start justify-between gap-3">
                  <h2 className="font-medium text-neutral-900">{entry.action ?? '-'}</h2>
                  <span className="whitespace-nowrap text-xs text-neutral-500">{formatDateTime(entry.createdAt)}</span>
                </div>
                <dl className="mt-3 space-y-1 text-xs text-neutral-600">
                  <div className="flex gap-2"><dt className="w-16 shrink-0 text-neutral-400">操作者</dt><dd className="break-all font-mono">{entry.actorAccountId ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-16 shrink-0 text-neutral-400">对象</dt><dd className="break-all font-mono">{target(entry)}</dd></div>
                  <div className="flex gap-2"><dt className="w-16 shrink-0 text-neutral-400">Trace</dt><dd className="break-all font-mono text-neutral-400">{entry.traceId ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-16 shrink-0 text-neutral-400">详情</dt><dd className="break-all"><code>{entry.detail ?? '-'}</code></dd></div>
                </dl>
              </article>
            ))}
          </div>

          {entries.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">没有匹配的审计记录</p>}

          <div className="mt-4 flex items-center justify-between text-sm text-neutral-600">
            <span>共 {total} 条 · 第 {page}/{lastPage} 页</span>
            <div className="flex gap-2">
              <button
                type="button"
                onClick={() => setPage(current => Math.max(1, current - 1))}
                disabled={page <= 1}
                className="rounded border border-neutral-300 px-3 py-1.5 hover:bg-neutral-50 disabled:opacity-40"
              >
                上一页
              </button>
              <button
                type="button"
                onClick={() => setPage(current => Math.min(lastPage, current + 1))}
                disabled={page >= lastPage}
                className="rounded border border-neutral-300 px-3 py-1.5 hover:bg-neutral-50 disabled:opacity-40"
              >
                下一页
              </button>
            </div>
          </div>
        </>
      )}
    </section>
  )
}
