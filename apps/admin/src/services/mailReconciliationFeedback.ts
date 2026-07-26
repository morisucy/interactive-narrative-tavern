import { AdminApiError } from './api'

export type ReconciliationErrorFeedback = {
  /** Operator-facing explanation of the failed reconciliation submission. */
  message: string
  /**
   * CONFLICT means the delivery already reached a different terminal result,
   * so the stale dialog must close; the message must then survive as a
   * page-level alert instead of disappearing with the dialog.
   */
  closeDialog: boolean
}

export function reconciliationErrorFeedback(error: unknown): ReconciliationErrorFeedback {
  if (error instanceof AdminApiError) {
    if (error.code === 'STEP_UP_REQUIRED') {
      return {
        message: '当前密码认证已超过十分钟，请重新登录后再提交裁决。',
        closeDialog: false,
      }
    }
    if (error.code === 'CONFLICT') {
      return {
        message: '该投递已被其他操作裁决，或当前状态已不允许裁决；列表已刷新为最新结果。',
        closeDialog: true,
      }
    }
    return { message: `裁决失败：${error.message}`, closeDialog: false }
  }
  return { message: '裁决失败，请稍后重试。', closeDialog: false }
}
