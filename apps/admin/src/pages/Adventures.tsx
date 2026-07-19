import { useState } from 'react'
import type { AdminAttemptDiagnostics } from '../services/api'
import { useAdventuresQuery, useAdventureAttemptsQuery } from '../services/queries'

function formatDateTime(value?: string): string {
  return value ? new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'medium' }).format(new Date(value)) : '-'
}

function tokens(attempt: AdminAttemptDiagnostics): string {
  const prompt = attempt.promptTokens ?? null
  const completion = attempt.completionTokens ?? null
  if (prompt == null && completion == null) return '-'
  return `${prompt ?? 0} / ${completion ?? 0}`
}

function AttemptDiagnosticsPanel({ adventureId }: { adventureId: string }) {
  const query = useAdventureAttemptsQuery(adventureId)
  const attempts = query.data ?? []

  return (
    <div className="border-t border-neutral-200 bg-neutral-50 p-4">
      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-sm font-semibold text-neutral-800">生成尝试诊断</h2>
        <span className="text-xs text-neutral-400">不含 LLM 原始内容（Prompt/失败原文已脱敏）</span>
      </div>

      {query.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">诊断加载失败</p>}
      {query.isPending && <p className="text-sm text-neutral-500">正在加载诊断...</p>}

      {query.isSuccess && attempts.length === 0 && (
        <p className="py-6 text-center text-sm text-neutral-400">该 Adventure 暂无生成尝试</p>
      )}

      {query.isSuccess && attempts.length > 0 && (
        <>
          <div className="hidden overflow-x-auto rounded border border-neutral-200 bg-white lg:block">
            <table className="w-full min-w-[900px] text-left text-xs">
              <thead className="border-b border-neutral-200 bg-neutral-100 uppercase text-neutral-500">
                <tr>
                  <th className="px-3 py-2">类型</th>
                  <th className="px-3 py-2">状态</th>
                  <th className="px-3 py-2">版本</th>
                  <th className="px-3 py-2">模型档 / 生成策略</th>
                  <th className="px-3 py-2">Provider 模型</th>
                  <th className="px-3 py-2">Tokens(P/C)</th>
                  <th className="px-3 py-2">配额</th>
                  <th className="px-3 py-2">失败码</th>
                  <th className="px-3 py-2">Provider 次数</th>
                  <th className="px-3 py-2">耗时(ms)</th>
                  <th className="px-3 py-2">创建时间</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {attempts.map(attempt => (
                  <tr key={attempt.attemptId}>
                    <td className="px-3 py-2 font-medium text-neutral-800">{attempt.kind ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-700">{attempt.status ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{attempt.expectedVersion ?? '-'}</td>
                    <td className="px-3 py-2 font-mono text-[11px] text-neutral-600">
                      <div>{attempt.modelProfileRevisionId ?? '-'}</div>
                      <div className="text-neutral-400">{attempt.generationPolicyReleaseId ?? '-'}</div>
                    </td>
                    <td className="px-3 py-2 text-neutral-600">{attempt.providerModel ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{tokens(attempt)}</td>
                    <td className="px-3 py-2 text-neutral-600">
                      {attempt.reservationStatus ?? '-'}
                      {attempt.reservedTokens != null && <span className="text-neutral-400"> · {attempt.reservedTokens}</span>}
                    </td>
                    <td className="px-3 py-2 text-neutral-700">{attempt.failureCode ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{attempt.providerRequestCount ?? 0}</td>
                    <td className="px-3 py-2 text-neutral-600">{attempt.durationMs ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-500">{formatDateTime(attempt.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="space-y-2 lg:hidden">
            {attempts.map(attempt => (
              <article key={attempt.attemptId} className="rounded border border-neutral-200 bg-white p-3 text-xs">
                <div className="flex items-center justify-between">
                  <span className="font-medium text-neutral-800">{attempt.kind ?? '-'}</span>
                  <span className="text-neutral-600">{attempt.status ?? '-'}</span>
                </div>
                <dl className="mt-2 space-y-1 text-neutral-600">
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">版本</dt><dd>{attempt.expectedVersion ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">模型档</dt><dd className="break-all font-mono">{attempt.modelProfileRevisionId ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">生成策略</dt><dd className="break-all font-mono">{attempt.generationPolicyReleaseId ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">Tokens</dt><dd>{tokens(attempt)}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">配额</dt><dd>{attempt.reservationStatus ?? '-'}{attempt.reservedTokens != null ? ` · ${attempt.reservedTokens}` : ''}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">失败码</dt><dd>{attempt.failureCode ?? '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">耗时</dt><dd>{attempt.durationMs != null ? `${attempt.durationMs} ms` : '-'}</dd></div>
                  <div className="flex gap-2"><dt className="w-20 shrink-0 text-neutral-400">创建</dt><dd>{formatDateTime(attempt.createdAt)}</dd></div>
                </dl>
              </article>
            ))}
          </div>
        </>
      )}
    </div>
  )
}

export default function Adventures() {
  const adventuresQuery = useAdventuresQuery()
  const adventures = adventuresQuery.data?.items ?? []
  const [selectedId, setSelectedId] = useState('')

  const toggle = (id: string) => setSelectedId(current => (current === id ? '' : id))

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">冒险观察</h1>
        <p className="mt-1 text-sm text-neutral-500">只读查看当前 Adventure 运行状态，并可展开其生成尝试诊断。</p>
      </div>
      {adventuresQuery.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">冒险列表加载失败</p>}
      {adventuresQuery.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}
      {adventuresQuery.isSuccess && (
        <div className="overflow-hidden rounded-md border border-neutral-200 bg-white">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[820px] text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
                <tr>
                  <th className="px-4 py-3">Adventure</th>
                  <th className="px-4 py-3">账号</th>
                  <th className="px-4 py-3">世界</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">回合</th>
                  <th className="px-4 py-3">更新时间</th>
                  <th className="px-4 py-3">诊断</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {adventures.map(adventure => (
                  <tr key={adventure.id} className={selectedId === adventure.id ? 'bg-emerald-50' : ''}>
                    <td className="px-4 py-3 font-mono text-xs text-neutral-600">{adventure.id}</td>
                    <td className="px-4 py-3 text-neutral-600">{adventure.accountId}</td>
                    <td className="px-4 py-3 text-neutral-800">{adventure.worldName ?? '-'}</td>
                    <td className="px-4 py-3 text-neutral-700">{adventure.status ?? '-'}</td>
                    <td className="px-4 py-3 text-neutral-700">{adventure.turnCount ?? 0}</td>
                    <td className="px-4 py-3 text-neutral-500">{formatDateTime(adventure.updatedAt)}</td>
                    <td className="px-4 py-3">
                      <button
                        type="button"
                        onClick={() => toggle(adventure.id ?? '')}
                        className="rounded border border-neutral-300 px-3 py-1.5 text-xs text-neutral-700 hover:bg-neutral-50"
                      >
                        {selectedId === adventure.id ? '收起' : '诊断'}
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {adventures.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">暂无 Adventure</p>}
          {selectedId && <AttemptDiagnosticsPanel adventureId={selectedId} />}
        </div>
      )}
    </section>
  )
}
