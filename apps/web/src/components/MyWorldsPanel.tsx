import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  listPrivateWorldRevisions,
  manifestToCustomWorldConfig,
  submitPrivateWorldPublicationReview,
  withdrawPrivateWorldPublicationReview,
} from '../services/worldClient';
import { ApiError } from '../services/apiClient';
import {
  publicationConflictMessage,
  publicationEvidenceLines,
  worldPublicationView,
  type WorldPublicationBadgeTone,
} from '../services/worldPublication';
import type { components } from '../../../../packages/api-client/src';

type PrivateWorldRevision = components['schemas']['PrivateWorldRevisionPayload'];

const myWorldsQueryKey = ['player', 'private-worlds'] as const;

const badgeToneClasses: Record<WorldPublicationBadgeTone, string> = {
  neutral: 'border-white/15 bg-white/5 text-gray-300',
  pending: 'border-sky-300/30 bg-sky-400/10 text-sky-200',
  approved: 'border-emerald-300/30 bg-emerald-400/10 text-emerald-200',
  rejected: 'border-rose-300/30 bg-rose-400/10 text-rose-200',
  blocked: 'border-rose-400/40 bg-rose-500/15 text-rose-200',
};

function actionErrorMessage(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.code === 'CONFLICT') {
      const envelope = error.details as { data?: unknown } | undefined;
      return publicationConflictMessage(envelope?.data);
    }
    return `操作失败：${error.message}`;
  }
  return '操作失败，请稍后重试。';
}

/**
 * The creator's own World Revisions with their publication state. Submitting
 * for public review and withdrawing a pending review live here; approval is
 * an Admin decision and this panel only reflects the outcome.
 */
export function MyWorldsPanel() {
  const queryClient = useQueryClient();
  const worldsQuery = useQuery({ queryKey: myWorldsQueryKey, queryFn: listPrivateWorldRevisions });
  const [submitTarget, setSubmitTarget] = useState<PrivateWorldRevision | null>(null);
  const [evidenceText, setEvidenceText] = useState('');
  const [notice, setNotice] = useState<{ tone: 'ok' | 'error'; text: string } | null>(null);

  const refresh = () => queryClient.invalidateQueries({ queryKey: myWorldsQueryKey });

  const submitReview = useMutation({
    mutationFn: (input: { revisionId: string; evidence: string[] }) =>
      submitPrivateWorldPublicationReview(input.revisionId, input.evidence),
    onSuccess: () => {
      setNotice({ tone: 'ok', text: '已提交公开审核，审核通过后将出现在社区广场。' });
      setSubmitTarget(null);
      setEvidenceText('');
      void refresh();
    },
    onError: (error) => {
      setNotice({ tone: 'error', text: actionErrorMessage(error) });
      setSubmitTarget(null);
      void refresh();
    },
  });

  const withdrawReview = useMutation({
    mutationFn: (input: { reviewId: string; expectedVersion: number }) =>
      withdrawPrivateWorldPublicationReview(input.reviewId, input.expectedVersion),
    onSuccess: () => {
      setNotice({ tone: 'ok', text: '已撤回审核申请，之后可以随时重新提交。' });
      void refresh();
    },
    onError: (error) => {
      setNotice({ tone: 'error', text: actionErrorMessage(error) });
      void refresh();
    },
  });

  const playRevision = (revision: PrivateWorldRevision) => {
    window.dispatchEvent(new CustomEvent('customWorldReady', {
      detail: {
        parsedWorld: manifestToCustomWorldConfig(revision.manifest),
        worldRevision: revision,
      },
    }));
  };

  const revisions = worldsQuery.data ?? [];
  const pending = submitReview.isPending || withdrawReview.isPending;

  return (
    <section className="mt-6">
      <div className="mb-3 flex items-baseline justify-between gap-3">
        <h2 className="text-sm font-semibold text-white">我的世界</h2>
        <span className="text-xs text-gray-500">审核通过的世界会出现在所有玩家的社区广场</span>
      </div>

      {notice && (
        <p
          role="alert"
          className={`mb-3 rounded-lg border px-3 py-2 text-sm ${
            notice.tone === 'ok'
              ? 'border-emerald-300/25 bg-emerald-400/10 text-emerald-100'
              : 'border-rose-300/25 bg-rose-400/10 text-rose-100'
          }`}
        >
          {notice.text}
        </p>
      )}

      {worldsQuery.isPending && <p className="text-sm text-gray-400">正在加载我的世界...</p>}
      {worldsQuery.isError && <p role="alert" className="text-sm text-rose-200">我的世界加载失败，请稍后重试。</p>}
      {worldsQuery.isSuccess && revisions.length === 0 && (
        <p className="text-sm text-gray-500">还没有创建过世界。用上方的文字描述或文件生成第一个吧。</p>
      )}

      <ul className="space-y-2">
        {revisions.map((revision) => {
          const view = worldPublicationView(revision);
          return (
            <li
              key={revision.worldRevisionId}
              className="rounded-lg border border-white/10 bg-white/5 p-3"
            >
              <div className="flex min-w-0 flex-wrap items-center gap-2">
                <span className="truncate text-sm font-medium text-white">{revision.worldName}</span>
                <span className="text-xs text-gray-500">v{revision.revisionNo}</span>
                <span className={`rounded-full border px-2 py-0.5 text-xs ${badgeToneClasses[view.badgeTone]}`}>
                  {view.badgeLabel}
                </span>
              </div>
              <div className="mt-3 flex flex-wrap gap-2">
                {revision.lifecycle === 'ACTIVE' && revision.safetyStatus === 'PASSED' && (
                  <button
                    type="button"
                    onClick={() => playRevision(revision)}
                    className="min-h-9 rounded-lg bg-cyan-300/15 px-3 py-1.5 text-xs font-medium text-cyan-100 transition hover:bg-cyan-300/25"
                  >
                    用它开始冒险
                  </button>
                )}
                {view.canSubmit && (
                  <button
                    type="button"
                    disabled={pending}
                    onClick={() => {
                      setNotice(null);
                      setEvidenceText('');
                      setSubmitTarget(revision);
                    }}
                    className="min-h-9 rounded-lg bg-emerald-300/15 px-3 py-1.5 text-xs font-medium text-emerald-100 transition hover:bg-emerald-300/25 disabled:opacity-50"
                  >
                    提交公开审核
                  </button>
                )}
                {view.canWithdraw && (
                  <button
                    type="button"
                    disabled={pending}
                    onClick={() => {
                      setNotice(null);
                      withdrawReview.mutate({
                        reviewId: revision.reviewId as string,
                        expectedVersion: revision.reviewVersion as number,
                      });
                    }}
                    className="min-h-9 rounded-lg border border-white/15 px-3 py-1.5 text-xs text-gray-200 transition hover:bg-white/10 disabled:opacity-50"
                  >
                    撤回审核
                  </button>
                )}
                {!view.canSubmit && !view.canWithdraw && view.submitBlockedReason && (
                  <span className="self-center text-xs text-gray-500">{view.submitBlockedReason}</span>
                )}
              </div>

              {submitTarget?.worldRevisionId === revision.worldRevisionId && (
                <div className="mt-3 border-t border-white/10 pt-3">
                  <label className="block text-xs text-gray-400">
                    补充说明（可选，每行一条，供审核参考）
                    <textarea
                      value={evidenceText}
                      onChange={(event) => setEvidenceText(event.target.value)}
                      rows={3}
                      className="mt-1.5 w-full resize-y rounded-lg bg-gray-800/60 px-3 py-2 text-sm text-white placeholder-gray-500 focus:bg-gray-800/90 focus:outline-none"
                      placeholder="例如：内容原创，无引用第三方受版权保护素材"
                    />
                  </label>
                  <div className="mt-2 flex gap-2">
                    <button
                      type="button"
                      disabled={pending}
                      onClick={() => submitReview.mutate({
                        revisionId: revision.worldRevisionId as string,
                        evidence: publicationEvidenceLines(evidenceText),
                      })}
                      className="min-h-9 rounded-lg bg-emerald-400/20 px-4 py-1.5 text-xs font-semibold text-emerald-100 transition hover:bg-emerald-400/30 disabled:opacity-50"
                    >
                      {submitReview.isPending ? '提交中...' : '确认提交'}
                    </button>
                    <button
                      type="button"
                      disabled={pending}
                      onClick={() => setSubmitTarget(null)}
                      className="min-h-9 rounded-lg border border-white/15 px-4 py-1.5 text-xs text-gray-300 transition hover:bg-white/10 disabled:opacity-50"
                    >
                      取消
                    </button>
                  </div>
                </div>
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}
