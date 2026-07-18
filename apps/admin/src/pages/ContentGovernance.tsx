import { useMemo, useState } from 'react'
import { Check, Eye, RefreshCw, ShieldAlert, ShieldCheck, X } from 'lucide-react'
import { useAdminAuth } from '../components/LoginGate'
import {
  useWorldGovernanceDetailQuery,
  useWorldGovernanceQuery,
  useWorldReviewDecisionMutation,
  useWorldSafetyMutation,
} from '../services/queries'

const reviewTone: Record<string, string> = {
  SUBMITTED: 'border-blue-300 bg-blue-50 text-blue-800',
  APPROVED: 'border-emerald-300 bg-emerald-50 text-emerald-800',
  REJECTED: 'border-red-300 bg-red-50 text-red-800',
  WITHDRAWN: 'border-neutral-300 bg-neutral-50 text-neutral-700',
}

function evidenceLines(value: string): string[] {
  return value.split('\n').map(line => line.trim()).filter(Boolean).slice(0, 20)
}

export default function ContentGovernance() {
  const { hasPermission } = useAdminAuth()
  const [status, setStatus] = useState('SUBMITTED')
  const [blockedOnly, setBlockedOnly] = useState(false)
  const [selectedId, setSelectedId] = useState('')
  const [reason, setReason] = useState('')
  const [reasonCode, setReasonCode] = useState('POLICY_VIOLATION')
  const [evidence, setEvidence] = useState('')
  const revisions = useWorldGovernanceQuery(status || undefined, blockedOnly ? true : undefined)
  const detail = useWorldGovernanceDetailQuery(selectedId)
  const reviewDecision = useWorldReviewDecisionMutation()
  const safety = useWorldSafetyMutation()
  const selected = detail.data
  const canDecide = hasPermission('world.review.manage') && selected?.reviewStatus === 'SUBMITTED'
  const canBlock = hasPermission('world.safety.block')
  const pending = reviewDecision.isPending || safety.isPending
  const evidenceValues = useMemo(() => evidenceLines(evidence), [evidence])

  const decide = (decision: 'approved' | 'rejected') => {
    if (!selected?.reviewId || selected.reviewVersion === undefined || !reason.trim()) return
    reviewDecision.mutate({
      reviewId: selected.reviewId,
      decision,
      body: { expectedVersion: selected.reviewVersion, reason: reason.trim(), evidence: evidenceValues },
    })
  }

  const changeSafety = (action: 'block' | 'clear') => {
    if (!selected?.worldRevisionId || !reason.trim() || !reasonCode.trim()) return
    safety.mutate({
      revisionId: selected.worldRevisionId,
      action,
      body: {
        expectedEventNo: selected.safetyEventNo ?? 0,
        reasonCode: reasonCode.trim().toUpperCase(),
        reason: reason.trim(),
        evidence: evidenceValues,
      },
    })
  }

  return (
    <div className="mx-auto max-w-7xl space-y-7">
      <header className="flex flex-wrap items-end justify-between gap-4 border-b border-neutral-200 pb-5">
        <div>
          <div className="flex items-center gap-2 text-emerald-700">
            <ShieldCheck size={18} />
            <span className="text-xs font-semibold uppercase">Content Governance</span>
          </div>
          <h1 className="mt-2 text-2xl font-semibold text-neutral-950">内容治理</h1>
          <p className="mt-1 text-sm text-neutral-500">发布审核与即时安全阻断</p>
        </div>
        <button
          type="button"
          title="刷新"
          aria-label="刷新治理队列"
          onClick={() => revisions.refetch()}
          className="flex h-10 w-10 items-center justify-center rounded border border-neutral-300 bg-white text-neutral-700 hover:bg-neutral-50"
        >
          <RefreshCw size={17} />
        </button>
      </header>

      <div className="flex flex-wrap items-center gap-4 border-b border-neutral-200 pb-4">
        <label className="text-sm text-neutral-700">
          审核状态
          <select
            value={status}
            onChange={event => setStatus(event.target.value)}
            className="ml-2 h-9 rounded border border-neutral-300 bg-white px-2 text-sm"
          >
            <option value="">全部</option>
            <option value="SUBMITTED">待审核</option>
            <option value="APPROVED">已批准</option>
            <option value="REJECTED">已拒绝</option>
            <option value="WITHDRAWN">已撤回</option>
          </select>
        </label>
        <label className="flex items-center gap-2 text-sm text-neutral-700">
          <input type="checkbox" checked={blockedOnly} onChange={event => setBlockedOnly(event.target.checked)} />
          仅安全阻断
        </label>
        <span className="ml-auto text-xs text-neutral-500">{revisions.data?.length ?? 0} 条</span>
      </div>

      {revisions.isError ? (
        <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-900">治理队列加载失败</p>
      ) : (
        <div className="overflow-x-auto border-y border-neutral-200 bg-white">
          <table className="w-full min-w-[900px] text-left text-sm">
            <thead className="bg-neutral-50 text-xs text-neutral-500">
              <tr>
                <th className="px-4 py-3 font-medium">世界 / Revision</th>
                <th className="px-4 py-3 font-medium">来源</th>
                <th className="px-4 py-3 font-medium">审核</th>
                <th className="px-4 py-3 font-medium">安全</th>
                <th className="px-4 py-3 font-medium">可见性</th>
                <th className="px-4 py-3 text-right font-medium">详情</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {(revisions.data ?? []).map(revision => (
                <tr key={revision.worldRevisionId} className={revision.blocked ? 'bg-red-50/40' : ''}>
                  <td className="px-4 py-3">
                    <div className="font-medium text-neutral-950">{revision.worldName}</div>
                    <div className="mt-0.5 font-mono text-xs text-neutral-500">{revision.worldCode} · r{revision.revisionNo}</div>
                  </td>
                  <td className="px-4 py-3 text-neutral-600">{revision.ownerAccountId ? '用户内容' : '官方 Git'}</td>
                  <td className="px-4 py-3">
                    <span className={`rounded border px-2 py-1 text-xs ${reviewTone[revision.reviewStatus ?? ''] ?? reviewTone.WITHDRAWN}`}>
                      {revision.reviewStatus ?? '未提交'}
                    </span>
                  </td>
                  <td className="px-4 py-3">
                    {revision.blocked ? (
                      <span className="inline-flex items-center gap-1 text-xs font-medium text-red-700"><ShieldAlert size={14} />{revision.safetyReasonCode}</span>
                    ) : (
                      <span className="text-xs text-emerald-700">{revision.safetyAssessmentStatus}</span>
                    )}
                  </td>
                  <td className="px-4 py-3 text-xs text-neutral-600">{revision.visibility}</td>
                  <td className="px-4 py-3 text-right">
                    <button
                      type="button"
                      title="查看详情"
                      aria-label={`查看 ${revision.worldName} 治理详情`}
                      onClick={() => { setSelectedId(revision.worldRevisionId ?? ''); setReason(''); setEvidence('') }}
                      className="inline-flex h-8 w-8 items-center justify-center rounded border border-neutral-300 text-neutral-700 hover:bg-neutral-50"
                    >
                      <Eye size={14} />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {selectedId && (
        <section className="border-t border-neutral-200 pt-6" aria-labelledby="governance-detail-heading">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h2 id="governance-detail-heading" className="text-lg font-semibold text-neutral-950">{selected?.worldName ?? '治理详情'}</h2>
              <p className="mt-1 font-mono text-xs text-neutral-500">{selected?.worldRevisionId}</p>
            </div>
            <button type="button" title="关闭" aria-label="关闭详情" onClick={() => setSelectedId('')} className="flex h-9 w-9 items-center justify-center rounded border border-neutral-300">
              <X size={16} />
            </button>
          </div>

          {detail.isLoading ? <p className="mt-4 text-sm text-neutral-500">正在加载...</p> : selected && (
            <div className="mt-5 grid gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
              <div>
                <h3 className="text-sm font-semibold text-neutral-900">Revision 对比</h3>
                <div className="mt-2 grid gap-4 xl:grid-cols-2">
                  <div>
                    <div className="mb-1 text-xs text-neutral-500">上一版本 {selected.previousRevisionId ?? '无'}</div>
                    <pre className="max-h-[38rem] overflow-auto border-y border-neutral-200 bg-neutral-950 p-4 text-xs leading-6 text-neutral-100">
                      {JSON.stringify(selected.previousManifest ?? {}, null, 2)}
                    </pre>
                  </div>
                  <div>
                    <div className="mb-1 text-xs font-medium text-neutral-700">当前版本 {selected.worldRevisionId}</div>
                    <pre className="max-h-[38rem] overflow-auto border-y border-neutral-200 bg-neutral-950 p-4 text-xs leading-6 text-neutral-100">
                      {JSON.stringify(selected.manifest ?? {}, null, 2)}
                    </pre>
                  </div>
                </div>
              </div>
              <div className="space-y-4 border-l-0 border-neutral-200 lg:border-l lg:pl-6">
                <div className="text-sm text-neutral-700">
                  <div>审核：<strong>{selected.reviewStatus ?? '未提交'}</strong></div>
                  <div className="mt-1">安全：<strong>{selected.blocked ? 'BLOCKED' : selected.safetyAssessmentStatus}</strong></div>
                  {selected.decisionReason && <p className="mt-2 text-xs text-neutral-500">{selected.decisionReason}</p>}
                </div>

                {(canDecide || canBlock) && (
                  <>
                    <label className="block text-xs font-medium text-neutral-700">
                      原因
                      <textarea value={reason} onChange={event => setReason(event.target.value)} rows={4} maxLength={1000} className="mt-1 w-full rounded border border-neutral-300 p-2 text-sm" />
                    </label>
                    <label className="block text-xs font-medium text-neutral-700">
                      证据（每行一项）
                      <textarea value={evidence} onChange={event => setEvidence(event.target.value)} rows={3} className="mt-1 w-full rounded border border-neutral-300 p-2 text-sm" />
                    </label>
                  </>
                )}

                {canDecide && (
                  <div className="flex gap-2">
                    <button type="button" disabled={pending || !reason.trim()} onClick={() => decide('approved')} className="inline-flex items-center gap-1.5 rounded bg-emerald-700 px-3 py-2 text-xs font-medium text-white disabled:opacity-40">
                      <Check size={14} />批准
                    </button>
                    <button type="button" disabled={pending || !reason.trim()} onClick={() => decide('rejected')} className="inline-flex items-center gap-1.5 rounded border border-red-300 px-3 py-2 text-xs font-medium text-red-800 disabled:opacity-40">
                      <X size={14} />拒绝
                    </button>
                  </div>
                )}

                {canBlock && (
                  <div className="border-t border-neutral-200 pt-4">
                    <label className="block text-xs font-medium text-neutral-700">
                      安全原因代码
                      <input value={reasonCode} onChange={event => setReasonCode(event.target.value)} className="mt-1 h-9 w-full rounded border border-neutral-300 px-2 font-mono text-xs" />
                    </label>
                    <button
                      type="button"
                      disabled={pending || !reason.trim()}
                      onClick={() => changeSafety(selected.blocked ? 'clear' : 'block')}
                      className={`mt-3 inline-flex items-center gap-1.5 rounded px-3 py-2 text-xs font-medium text-white disabled:opacity-40 ${selected.blocked ? 'bg-emerald-700' : 'bg-red-700'}`}
                    >
                      {selected.blocked ? <ShieldCheck size={14} /> : <ShieldAlert size={14} />}
                      {selected.blocked ? '解除阻断' : '立即阻断'}
                    </button>
                  </div>
                )}

                {(reviewDecision.isError || safety.isError) && (
                  <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-xs text-red-900">操作失败，状态可能已变化或需要重新认证。</p>
                )}
              </div>
            </div>
          )}
        </section>
      )}
    </div>
  )
}
