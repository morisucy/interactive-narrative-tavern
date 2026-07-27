import type { components } from '../../../../packages/api-client/src';

type PrivateWorldRevision = components['schemas']['PrivateWorldRevisionPayload'];

export type WorldPublicationBadgeTone = 'neutral' | 'pending' | 'approved' | 'rejected' | 'blocked';

export type WorldPublicationView = {
  /** Operator-facing review state badge. */
  badgeLabel: string;
  badgeTone: WorldPublicationBadgeTone;
  /** Whether "提交公开审核" should be offered for this Revision. */
  canSubmit: boolean;
  /** Non-null when submission is unavailable, explaining why. */
  submitBlockedReason: string | null;
  /** Whether "撤回审核" should be offered (requires reviewId + reviewVersion). */
  canWithdraw: boolean;
};

/**
 * Derive the publication badge and available actions for an owned World
 * Revision. Mirrors the server rules in WorldGovernanceService.submit:
 * only an ACTIVE, safety-PASSED revision without a SUBMITTED/APPROVED
 * review can be submitted, and only a SUBMITTED review can be withdrawn.
 */
export function worldPublicationView(revision: PrivateWorldRevision): WorldPublicationView {
  const lifecycle = revision.lifecycle ?? '';
  const safetyStatus = revision.safetyStatus ?? '';
  const reviewStatus = revision.reviewStatus ?? null;

  const badge = publicationBadge(reviewStatus, lifecycle, safetyStatus);
  const canWithdraw = reviewStatus === 'SUBMITTED'
    && Boolean(revision.reviewId)
    && revision.reviewVersion !== undefined
    && revision.reviewVersion !== null;

  let submitBlockedReason: string | null = null;
  if (reviewStatus === 'SUBMITTED') {
    submitBlockedReason = '该世界正在审核中。';
  } else if (reviewStatus === 'APPROVED') {
    submitBlockedReason = '该世界已通过审核并公开。';
  } else if (lifecycle !== 'ACTIVE') {
    submitBlockedReason = '只有当前生效的世界版本可以提交公开审核。';
  } else if (safetyStatus !== 'PASSED') {
    submitBlockedReason = '该版本未通过自动安全检查，暂不能申请公开。';
  }

  return {
    badgeLabel: badge.label,
    badgeTone: badge.tone,
    canSubmit: submitBlockedReason === null,
    submitBlockedReason,
    canWithdraw,
  };
}

function publicationBadge(
  reviewStatus: string | null,
  lifecycle: string,
  safetyStatus: string,
): { label: string; tone: WorldPublicationBadgeTone } {
  if (safetyStatus === 'BLOCKED') return { label: '安全封禁', tone: 'blocked' };
  if (reviewStatus === 'SUBMITTED') return { label: '审核中', tone: 'pending' };
  if (reviewStatus === 'APPROVED') return { label: '已公开', tone: 'approved' };
  if (reviewStatus === 'REJECTED') return { label: '未通过', tone: 'rejected' };
  if (reviewStatus === 'WITHDRAWN') return { label: '已撤回', tone: 'neutral' };
  if (lifecycle !== 'ACTIVE') return { label: '历史版本', tone: 'neutral' };
  if (safetyStatus !== 'PASSED') return { label: '待安全检查', tone: 'neutral' };
  return { label: '私有', tone: 'neutral' };
}

/**
 * Normalize a free-text evidence input into the review evidence list, using
 * the same one-item-per-line semantics as the Admin console (max 20 lines,
 * 500 characters each).
 */
export function publicationEvidenceLines(value: string): string[] {
  return value
    .split('\n')
    .map((line) => line.trim())
    .filter(Boolean)
    .map((line) => line.slice(0, 500))
    .slice(0, 20);
}

/**
 * Translate a submit/withdraw CONFLICT payload (WorldGovernanceService
 * conflictData) into an operator-readable reason.
 */
export function publicationConflictMessage(data: unknown): string {
  const record = typeof data === 'object' && data !== null ? data as Record<string, unknown> : {};
  if (record.safetyAction === 'BLOCK') return '该世界已被平台安全封禁，暂时无法申请公开。';
  if (record.reviewStatus === 'SUBMITTED') return '该版本已在审核队列中，请等待审核结果。';
  if (record.reviewStatus === 'APPROVED') return '该版本已通过审核，无需重复提交。';
  if (record.lifecycle && record.lifecycle !== 'ACTIVE') return '该版本已不是当前生效版本，无法提交。';
  if (record.safetyAssessmentStatus && record.safetyAssessmentStatus !== 'PASSED') {
    return '该版本未通过自动安全检查，无法提交公开审核。';
  }
  return '当前状态已发生变化，请刷新后重试。';
}
