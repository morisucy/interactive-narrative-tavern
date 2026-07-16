import {
  Archive,
  CheckCircle2,
  CirclePlay,
  Eye,
  Layers3,
  RefreshCw,
  X,
} from 'lucide-react'
import { useState } from 'react'
import { useAdminAuth } from '../components/LoginGate'
import {
  useReferenceDataQuery,
  useReferenceDataDetailQuery,
  useTransitionConfigurationMutation,
} from '../services/queries'

const kindNames: Record<string, string> = {
  WORLD_REVISION: 'World Revision',
  MODEL_PROFILE_REVISION: 'Model Profile Revision',
  GENERATION_POLICY_RELEASE: 'Generation Policy Release',
  QUOTA_PLAN_REVISION: 'Quota Plan Revision',
}

const lifecycleClasses: Record<string, string> = {
  DRAFT: 'border-neutral-300 bg-neutral-100 text-neutral-700',
  VALIDATED: 'border-sky-300 bg-sky-50 text-sky-800',
  ACTIVE: 'border-emerald-300 bg-emerald-50 text-emerald-800',
  RETIRED: 'border-amber-300 bg-amber-50 text-amber-800',
}

export default function ReferenceData() {
  const { hasPermission } = useAdminAuth()
  const revisions = useReferenceDataQuery()
  const transition = useTransitionConfigurationMutation()
  const [selection, setSelection] = useState<{ kind: string; id: string } | null>(null)
  const detail = useReferenceDataDetailQuery(selection?.kind ?? '', selection?.id ?? '')

  if (revisions.isLoading) {
    return <p className="text-sm text-neutral-500">正在加载版本化配置...</p>
  }

  return (
    <div className="mx-auto max-w-7xl space-y-8">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-neutral-200 pb-5">
        <div>
          <div className="flex items-center gap-2 text-emerald-700">
            <Layers3 size={18} />
            <span className="text-xs font-semibold uppercase">Product Configuration</span>
          </div>
          <h1 className="mt-2 text-2xl font-semibold text-neutral-950">版本化配置</h1>
          <p className="mt-1 text-sm text-neutral-500">{revisions.data?.length ?? 0} 个修订</p>
        </div>
        <button
          type="button"
          title="刷新"
          aria-label="刷新"
          onClick={() => revisions.refetch()}
          className="flex h-10 w-10 items-center justify-center rounded border border-neutral-300 bg-white text-neutral-700 hover:bg-neutral-50"
        >
          <RefreshCw size={17} />
        </button>
      </header>

      {revisions.isError ? (
        <p className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-900">配置状态加载失败</p>
      ) : (
        <div className="overflow-x-auto border-y border-neutral-200 bg-white">
          <table className="w-full min-w-[760px] text-left text-sm">
            <thead className="bg-neutral-50 text-xs text-neutral-500">
              <tr>
                <th className="px-4 py-3 font-medium">类型</th>
                <th className="px-4 py-3 font-medium">配置</th>
                <th className="px-4 py-3 font-medium">版本</th>
                <th className="px-4 py-3 font-medium">状态</th>
                <th className="px-4 py-3 font-medium">内容哈希</th>
                <th className="px-4 py-3 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-neutral-100">
              {(revisions.data ?? []).map(revision => (
                <tr key={revision.id}>
                  <td className="px-4 py-3 text-neutral-600">{kindNames[revision.kind ?? ''] ?? revision.kind}</td>
                  <td className="px-4 py-3 font-medium text-neutral-950">{revision.rootName ?? revision.rootCode}</td>
                  <td className="px-4 py-3 tabular-nums text-neutral-600">{revision.revisionNo}</td>
                  <td className="px-4 py-3">
                    <span className={`rounded border px-2 py-1 text-xs font-medium ${lifecycleClasses[revision.lifecycle ?? ''] ?? lifecycleClasses.DRAFT}`}>
                      {revision.lifecycle}
                    </span>
                  </td>
                  <td className="max-w-52 truncate px-4 py-3 font-mono text-xs text-neutral-500" title={revision.contentHash}>
                    {revision.contentHash}
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        title="查看内容"
                        aria-label={`查看 ${revision.rootName ?? revision.rootCode} 内容`}
                        onClick={() => setSelection({ kind: revision.kind ?? '', id: revision.id ?? '' })}
                        className="flex h-8 w-8 items-center justify-center rounded border border-neutral-300 text-neutral-700 hover:bg-neutral-50"
                      >
                        <Eye size={14} />
                      </button>
                      {revision.lifecycle === 'DRAFT' && hasPermission('reference.config.validate') && (
                        <button
                          type="button"
                          onClick={() => transition.mutate({ kind: revision.kind ?? '', id: revision.id ?? '', action: 'validate' })}
                          className="inline-flex items-center gap-1.5 rounded border border-neutral-300 px-2.5 py-1.5 text-xs font-medium text-neutral-700 hover:bg-neutral-50"
                        >
                          <CheckCircle2 size={14} />校验
                        </button>
                      )}
                      {(revision.lifecycle === 'VALIDATED' || revision.lifecycle === 'RETIRED') && hasPermission('reference.config.activate') && (
                        <button
                          type="button"
                          onClick={() => transition.mutate({ kind: revision.kind ?? '', id: revision.id ?? '', action: 'activate' })}
                          className="inline-flex items-center gap-1.5 rounded border border-emerald-300 bg-emerald-50 px-2.5 py-1.5 text-xs font-medium text-emerald-800 hover:bg-emerald-100"
                        >
                          <CirclePlay size={14} />激活
                        </button>
                      )}
                      {revision.lifecycle === 'ACTIVE' && hasPermission('reference.config.retire') && (
                        <button
                          type="button"
                          onClick={() => transition.mutate({ kind: revision.kind ?? '', id: revision.id ?? '', action: 'retire' })}
                          className="inline-flex items-center gap-1.5 rounded border border-amber-300 bg-amber-50 px-2.5 py-1.5 text-xs font-medium text-amber-900 hover:bg-amber-100"
                        >
                          <Archive size={14} />退役
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {selection && (
        <section aria-labelledby="revision-detail-heading" className="border-t border-neutral-200 pt-6">
          <div className="flex items-start justify-between gap-4">
            <div>
              <h2 id="revision-detail-heading" className="text-lg font-semibold text-neutral-950">
                {detail.data?.revision?.rootName ?? detail.data?.revision?.rootCode ?? '配置内容'}
              </h2>
              <p className="mt-1 text-xs text-neutral-500">{detail.data?.revision?.contentHash}</p>
            </div>
            <button
              type="button"
              title="关闭"
              aria-label="关闭配置内容"
              onClick={() => setSelection(null)}
              className="flex h-9 w-9 items-center justify-center rounded border border-neutral-300 text-neutral-700 hover:bg-neutral-50"
            >
              <X size={16} />
            </button>
          </div>
          {detail.isLoading ? (
            <p className="mt-4 text-sm text-neutral-500">正在加载配置内容...</p>
          ) : detail.isError ? (
            <p role="alert" className="mt-4 border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-900">配置内容加载失败</p>
          ) : (
            <pre className="mt-4 max-h-[36rem] overflow-auto border-y border-neutral-200 bg-neutral-950 p-4 text-xs leading-6 text-neutral-100">
              {JSON.stringify(detail.data?.content ?? {}, null, 2)}
            </pre>
          )}
        </section>
      )}
      {transition.isError && (
        <p role="alert" className="border-l-4 border-red-500 bg-red-50 p-3 text-sm text-red-900">
          配置操作失败，请重新认证后重试。
        </p>
      )}
    </div>
  )
}
