import { describe, expect, it } from 'vitest';
import {
  publicationConflictMessage,
  publicationEvidenceLines,
  worldPublicationView,
} from './worldPublication';

function revision(overrides: Record<string, unknown> = {}) {
  return {
    worldId: 'world-1',
    worldRevisionId: 'revision-1',
    worldCode: 'CUSTOM_ONE',
    worldName: '测试世界',
    revisionNo: 1,
    lifecycle: 'ACTIVE',
    safetyStatus: 'PASSED',
    safetyReasonCodes: [],
    visibility: 'PRIVATE',
    ...overrides,
  };
}

describe('worldPublicationView', () => {
  it('offers submission for an active passed private revision', () => {
    const view = worldPublicationView(revision());

    expect(view.badgeLabel).toBe('私有');
    expect(view.canSubmit).toBe(true);
    expect(view.submitBlockedReason).toBeNull();
    expect(view.canWithdraw).toBe(false);
  });

  it('offers withdrawal while the review is submitted', () => {
    const view = worldPublicationView(revision({
      reviewId: 'review-1',
      reviewStatus: 'SUBMITTED',
      reviewAttemptNo: 1,
      reviewVersion: 0,
    }));

    expect(view.badgeLabel).toBe('审核中');
    expect(view.badgeTone).toBe('pending');
    expect(view.canSubmit).toBe(false);
    expect(view.canWithdraw).toBe(true);
  });

  it('locks an approved revision as published', () => {
    const view = worldPublicationView(revision({
      visibility: 'PUBLIC',
      reviewId: 'review-1',
      reviewStatus: 'APPROVED',
      reviewVersion: 1,
    }));

    expect(view.badgeLabel).toBe('已公开');
    expect(view.canSubmit).toBe(false);
    expect(view.canWithdraw).toBe(false);
  });

  it('allows resubmission after rejection or withdrawal', () => {
    for (const reviewStatus of ['REJECTED', 'WITHDRAWN']) {
      const view = worldPublicationView(revision({ reviewId: 'review-1', reviewStatus, reviewVersion: 1 }));
      expect(view.canSubmit).toBe(true);
      expect(view.canWithdraw).toBe(false);
    }
  });

  it('blocks submission for retired or unsafe revisions with a reason', () => {
    expect(worldPublicationView(revision({ lifecycle: 'RETIRED' })).submitBlockedReason)
      .toContain('当前生效');
    expect(worldPublicationView(revision({ safetyStatus: 'PENDING' })).submitBlockedReason)
      .toContain('安全检查');
    expect(worldPublicationView(revision({ safetyStatus: 'BLOCKED' })).badgeTone).toBe('blocked');
  });
});

describe('publicationEvidenceLines', () => {
  it('splits lines, trims, truncates and caps like the admin console', () => {
    const lines = publicationEvidenceLines(`  第一条  \n\n第二条\n${'长'.repeat(600)}`);

    expect(lines[0]).toBe('第一条');
    expect(lines[1]).toBe('第二条');
    expect(lines[2]).toHaveLength(500);
    expect(publicationEvidenceLines(Array.from({ length: 30 }, (_, i) => `L${i}`).join('\n')))
      .toHaveLength(20);
  });
});

describe('publicationConflictMessage', () => {
  it('prioritizes safety blocks and explains review states', () => {
    expect(publicationConflictMessage({ safetyAction: 'BLOCK' })).toContain('安全封禁');
    expect(publicationConflictMessage({ reviewStatus: 'SUBMITTED' })).toContain('审核队列');
    expect(publicationConflictMessage({ reviewStatus: 'APPROVED' })).toContain('无需重复提交');
    expect(publicationConflictMessage({ lifecycle: 'RETIRED' })).toContain('生效版本');
    expect(publicationConflictMessage(undefined)).toContain('刷新');
  });
});
