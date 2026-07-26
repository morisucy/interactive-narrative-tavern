import { describe, expect, it } from 'vitest'
import { AdminApiError } from './api'
import { reconciliationErrorFeedback } from './mailReconciliationFeedback'

describe('reconciliationErrorFeedback', () => {
  it('keeps the dialog open and explains an expired password step-up', () => {
    const feedback = reconciliationErrorFeedback(
      new AdminApiError('STEP_UP_REQUIRED', 'step up required', 403),
    )

    expect(feedback.closeDialog).toBe(false)
    expect(feedback.message).toContain('重新登录')
  })

  it('closes the dialog on CONFLICT but keeps a page-level message', () => {
    const feedback = reconciliationErrorFeedback(
      new AdminApiError('CONFLICT', 'already reconciled', 409),
    )

    expect(feedback.closeDialog).toBe(true)
    expect(feedback.message).toContain('已被其他操作裁决')
    expect(feedback.message).toContain('列表已刷新')
  })

  it('reports other API errors inline with their message', () => {
    const feedback = reconciliationErrorFeedback(
      new AdminApiError('VALIDATION_FAILED', 'evidenceReference is required', 400),
    )

    expect(feedback.closeDialog).toBe(false)
    expect(feedback.message).toBe('裁决失败：evidenceReference is required')
  })

  it('falls back to a generic retry message for unknown failures', () => {
    const feedback = reconciliationErrorFeedback(new TypeError('fetch failed'))

    expect(feedback.closeDialog).toBe(false)
    expect(feedback.message).toBe('裁决失败，请稍后重试。')
  })
})
