import { useNavigate, useParams } from 'react-router-dom'
import { useAdminAuth } from '../components/LoginGate'
import type { AdminAdventure, AdminAttemptDiagnostics } from '../services/api'
import {
  useAdventuresQuery,
  useAdventureQuery,
  useAdventureAttemptsQuery,
  useAdventureTurnsQuery,
  useCancelAdventureAttemptMutation,
} from '../services/queries'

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
  const { hasPermission } = useAdminAuth()
  const query = useAdventureAttemptsQuery(adventureId)
  const cancelMutation = useCancelAdventureAttemptMutation()
  const attempts = query.data ?? []

  const cancel = (commandId: string) => {
    const reason = window.prompt('请输入取消该生成尝试的原因（将记录到审计日志）')?.trim()
    if (!reason) return
    cancelMutation.mutate({ adventureId, commandId, reason })
  }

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
                  {hasPermission('account.support.manage') && <th className="px-3 py-2">操作</th>}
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
                    {hasPermission('account.support.manage') && (
                      <td className="px-3 py-2">
                        {attempt.status === 'STARTED' && (
                          <button type="button" onClick={() => cancel(attempt.commandId ?? '')} disabled={cancelMutation.isPending} className="rounded border border-red-300 px-2 py-1 text-red-700 hover:bg-red-50 disabled:opacity-50">取消</button>
                        )}
                      </td>
                    )}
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
                {hasPermission('account.support.manage') && attempt.status === 'STARTED' && (
                  <button type="button" onClick={() => cancel(attempt.commandId ?? '')} disabled={cancelMutation.isPending} className="mt-3 min-h-10 w-full rounded border border-red-300 text-red-700 hover:bg-red-50 disabled:opacity-50">取消生成尝试</button>
                )}
              </article>
            ))}
          </div>
        </>
      )}
    </div>
  )
}

function TurnDiagnosticsPanel({ adventureId }: { adventureId: string }) {
  const query = useAdventureTurnsQuery(adventureId)
  const turns = query.data ?? []

  return (
    <div>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-semibold text-neutral-800">Turn 账本</h2>
        <span className="text-xs text-neutral-400">只显示不可变版本事实，不含叙事、模型原文或规则快照</span>
      </div>
      {query.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">Turn 加载失败</p>}
      {query.isPending && <p className="text-sm text-neutral-500">正在加载 Turn...</p>}
      {query.isSuccess && turns.length === 0 && <p className="py-6 text-center text-sm text-neutral-400">该 Adventure 暂无已提交 Turn</p>}
      {query.isSuccess && turns.length > 0 && (
        <>
          <div className="hidden overflow-x-auto rounded border border-neutral-200 bg-white md:block">
            <table className="w-full min-w-[760px] text-left text-xs">
              <thead className="border-b border-neutral-200 bg-neutral-100 uppercase text-neutral-500">
                <tr><th className="px-3 py-2">Turn</th><th className="px-3 py-2">动作</th><th className="px-3 py-2">Generation Attempt</th><th className="px-3 py-2">Prompt 版本</th><th className="px-3 py-2">规则版本</th><th className="px-3 py-2">事件</th><th className="px-3 py-2">提交时间</th></tr>
              </thead>
              <tbody className="divide-y divide-neutral-100">
                {turns.map(turn => (
                  <tr key={turn.turnId}>
                    <td className="px-3 py-2 font-medium text-neutral-800">#{turn.turnNo}</td>
                    <td className="px-3 py-2 text-neutral-700">{turn.actionType ?? '-'}</td>
                    <td className="px-3 py-2 break-all font-mono text-[11px] text-neutral-500">{turn.generationAttemptId ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{turn.promptVersion ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{turn.ruleVersion ?? '-'}</td>
                    <td className="px-3 py-2 text-neutral-600">{turn.eventOccurred ? '已发生' : '无'}</td>
                    <td className="px-3 py-2 text-neutral-500">{formatDateTime(turn.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="space-y-2 md:hidden">
            {turns.map(turn => (
              <article key={turn.turnId} className="rounded border border-neutral-200 bg-white p-3 text-xs">
                <div className="flex items-center justify-between"><strong>Turn #{turn.turnNo}</strong><span>{turn.actionType ?? '-'}</span></div>
                <dl className="mt-2 space-y-1 text-neutral-600">
                  <div><dt className="text-neutral-400">Generation Attempt</dt><dd className="break-all font-mono">{turn.generationAttemptId ?? '-'}</dd></div>
                  <div className="grid grid-cols-2 gap-2"><div><dt className="text-neutral-400">Prompt 版本</dt><dd>{turn.promptVersion ?? '-'}</dd></div><div><dt className="text-neutral-400">规则版本</dt><dd>{turn.ruleVersion ?? '-'}</dd></div></div>
                  <div><dt className="text-neutral-400">事件</dt><dd>{turn.eventOccurred ? '已发生' : '无'}</dd></div>
                  <div><dt className="text-neutral-400">提交时间</dt><dd>{formatDateTime(turn.createdAt)}</dd></div>
                </dl>
              </article>
            ))}
          </div>
        </>
      )}
    </div>
  )
}

function CharacterDiagnosticsPanel({ adventure }: { adventure: AdminAdventure }) {
  return (
    <div>
      <h2 className="text-sm font-semibold text-neutral-800">Character</h2>
      <dl className="mt-3 grid gap-3 text-sm sm:grid-cols-2">
        <div><dt className="text-xs text-neutral-400">Character ID</dt><dd className="break-all font-mono text-neutral-700">{adventure.characterId ?? '-'}</dd></div>
        <div><dt className="text-xs text-neutral-400">名称</dt><dd className="text-neutral-700">{adventure.characterName ?? '-'}</dd></div>
        <div><dt className="text-xs text-neutral-400">职业</dt><dd className="text-neutral-700">{adventure.characterClass ?? '-'}</dd></div>
        <div><dt className="text-xs text-neutral-400">World Revision</dt><dd className="break-all font-mono text-neutral-700">{adventure.worldRevisionId ?? '-'}</dd></div>
      </dl>
    </div>
  )
}

function AdventureDiagnosticsPanel({ adventure, diagnostic }: { adventure: AdminAdventure; diagnostic: string }) {
  const navigate = useNavigate()
  const kind = ['character', 'turns', 'attempts'].includes(diagnostic) ? diagnostic : 'attempts'
  const select = (next: string) => navigate(`/player-support/adventures/${adventure.id}/${next}`)

  return (
    <div className="mt-3 border-y border-neutral-200 bg-neutral-50 p-4">
      <div className="mb-4 flex gap-1 rounded border border-neutral-200 bg-white p-1" role="tablist" aria-label="冒险诊断类型">
        {[['character', 'Character'], ['turns', 'Turn'], ['attempts', 'Generation Attempt']].map(([value, label]) => (
          <button key={value} type="button" role="tab" aria-selected={kind === value} onClick={() => select(value)} className={`min-h-9 flex-1 rounded px-2 text-xs ${kind === value ? 'bg-emerald-700 text-white' : 'text-neutral-600 hover:bg-neutral-100'}`}>{label}</button>
        ))}
      </div>
      {kind === 'character' && <CharacterDiagnosticsPanel adventure={adventure} />}
      {kind === 'turns' && <TurnDiagnosticsPanel adventureId={adventure.id ?? ''} />}
      {kind === 'attempts' && <AttemptDiagnosticsPanel adventureId={adventure.id ?? ''} />}
    </div>
  )
}

export default function Adventures() {
  const adventuresQuery = useAdventuresQuery()
  const adventures = adventuresQuery.data?.items ?? []
  const navigate = useNavigate()
  const { adventureId = '', diagnostic = 'attempts' } = useParams()
  const selectedId = adventureId
  const adventureQuery = useAdventureQuery(selectedId)
  const selectedInList = adventures.find(adventure => adventure.id === selectedId)
  const selectedAdventure = adventureQuery.data ?? selectedInList

  const toggle = (id: string) => navigate(selectedId === id ? '/player-support/adventures' : `/player-support/adventures/${id}/attempts`)

  return (
    <section>
      <div className="mb-5">
        <h1 className="text-xl font-semibold text-neutral-950">冒险诊断</h1>
        <p className="mt-1 text-sm text-neutral-500">区分 Adventure、Character 与 Generation Attempt；只读检查权威版本，支持人员只能取消活动 Attempt。</p>
      </div>
      {adventuresQuery.isError && <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">冒险列表加载失败</p>}
      {selectedId && adventureQuery.isError && <p role="alert" className="mb-3 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-800">指定的 Adventure 不存在或无法加载</p>}
      {adventuresQuery.isPending && <p className="text-sm text-neutral-500">正在加载...</p>}
      {adventuresQuery.isSuccess && (
        <div>
          <div className="hidden overflow-x-auto rounded-md border border-neutral-200 bg-white md:block">
            <table className="w-full min-w-[1080px] text-left text-sm">
              <thead className="border-b border-neutral-200 bg-neutral-50 text-xs uppercase text-neutral-500">
                <tr>
                  <th className="px-4 py-3">Adventure</th>
                  <th className="px-4 py-3">账号</th>
                  <th className="px-4 py-3">世界</th>
                  <th className="px-4 py-3">Character</th>
                  <th className="px-4 py-3">状态</th>
                  <th className="px-4 py-3">版本 / 模型档</th>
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
                    <td className="px-4 py-3 text-neutral-800">
                      <div>{adventure.characterName ?? '-'}</div>
                      <div className="font-mono text-xs text-neutral-400">{adventure.characterId ?? '-'}</div>
                    </td>
                    <td className="px-4 py-3 text-neutral-700">{adventure.status ?? '-'}</td>
                    <td className="px-4 py-3 text-neutral-600">
                      <div>v{adventure.version ?? 0}</div>
                      <div className="font-mono text-xs text-neutral-400">{adventure.preferredModelProfileCode ?? '-'}</div>
                    </td>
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
          <div className="space-y-3 md:hidden">
            {adventures.map(adventure => (
              <article key={adventure.id} className={`rounded-md border bg-white p-4 ${selectedId === adventure.id ? 'border-emerald-500' : 'border-neutral-200'}`}>
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h2 className="truncate font-medium text-neutral-900">{adventure.characterName ?? adventure.worldName ?? 'Adventure'}</h2>
                    <p className="break-all font-mono text-xs text-neutral-400">{adventure.id}</p>
                  </div>
                  <span className="shrink-0 rounded bg-neutral-100 px-2 py-1 text-xs text-neutral-700">{adventure.status}</span>
                </div>
                <dl className="mt-3 grid grid-cols-2 gap-2 text-xs text-neutral-600">
                  <div><dt className="text-neutral-400">Account</dt><dd className="break-all">{adventure.accountId}</dd></div>
                  <div><dt className="text-neutral-400">Character</dt><dd>{adventure.characterClass ?? '-'}</dd></div>
                  <div><dt className="text-neutral-400">World Revision</dt><dd className="break-all">{adventure.worldRevisionId ?? '-'}</dd></div>
                  <div><dt className="text-neutral-400">版本 / 回合</dt><dd>v{adventure.version ?? 0} / {adventure.turnCount ?? 0}</dd></div>
                  <div className="col-span-2"><dt className="text-neutral-400">Model Profile</dt><dd className="font-mono">{adventure.preferredModelProfileCode ?? '-'}</dd></div>
                </dl>
                <button type="button" onClick={() => toggle(adventure.id ?? '')} className="mt-3 min-h-10 w-full rounded border border-neutral-300 text-sm text-neutral-700 hover:bg-neutral-50">{selectedId === adventure.id ? '收起诊断' : '查看诊断'}</button>
              </article>
            ))}
          </div>
          {adventures.length === 0 && <p className="py-10 text-center text-sm text-neutral-400">暂无 Adventure</p>}
          {selectedAdventure && !selectedInList && (
            <div className="mt-3 border-y border-neutral-200 bg-white px-4 py-3 text-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <strong className="text-neutral-900">{selectedAdventure.characterName ?? selectedAdventure.worldName ?? 'Adventure'}</strong>
                <span className="text-xs text-neutral-500">{selectedAdventure.status ?? '-'}</span>
              </div>
              <p className="mt-1 break-all font-mono text-xs text-neutral-400">{selectedAdventure.id}</p>
            </div>
          )}
          {selectedAdventure && <AdventureDiagnosticsPanel adventure={selectedAdventure} diagnostic={diagnostic} />}
        </div>
      )}
    </section>
  )
}
