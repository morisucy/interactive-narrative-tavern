import { describe, expect, it, vi } from 'vitest';
import { ApiError } from './apiClient';
import {
  capturePasswordResetToken,
  clearCapturedPasswordResetToken,
  initializePasswordResetToken,
  passwordResetFailure,
  readCapturedPasswordResetToken,
} from './passwordReset';

describe('password reset link', () => {
  it('captures the fragment token and removes it from browser history immediately', () => {
    const replaceState = vi.fn();

    const token = capturePasswordResetToken(
      { pathname: '/reset-password', search: '?source=mail', hash: '#token=secret%2Bvalue' },
      { state: { navigation: 'mail' }, replaceState },
    );

    expect(token).toBe('secret+value');
    expect(replaceState).toHaveBeenCalledWith(
      { navigation: 'mail' },
      '',
      '/reset-password?source=mail',
    );
  });

  it('clears malformed fragments and drops the captured token after leaving', () => {
    const replaceState = vi.fn();
    initializePasswordResetToken(
      { pathname: '/reset-password', search: '', hash: '#unexpected=value' },
      { state: null, replaceState },
    );

    expect(readCapturedPasswordResetToken()).toBeNull();
    expect(replaceState).toHaveBeenCalledWith(null, '', '/reset-password');

    initializePasswordResetToken(
      { pathname: '/reset-password', search: '', hash: '#token=one-shot-secret' },
      { state: null, replaceState },
    );
    expect(readCapturedPasswordResetToken()).toBe('one-shot-secret');
    clearCapturedPasswordResetToken();
    expect(readCapturedPasswordResetToken()).toBeNull();
  });

  it('never accepts a reset token from the query string', () => {
    const replaceState = vi.fn();

    expect(capturePasswordResetToken(
      { pathname: '/reset-password', search: '?token=query-secret', hash: '' },
      { state: null, replaceState },
    )).toBeNull();
    expect(replaceState).not.toHaveBeenCalled();
  });

  it('classifies invalid tokens as terminal while keeping transient failures retryable', () => {
    const invalid = new ApiError({
      code: 'PASSWORD_RESET_TOKEN_INVALID',
      message: 'provider detail must not escape',
      status: 400,
    });

    expect(passwordResetFailure(invalid)).toEqual({
      state: 'invalid',
      message: '重置链接无效、已过期或已经使用，请重新申请。',
    });
    expect(passwordResetFailure(new Error('offline'))).toEqual({
      state: 'failed',
      message: '暂时无法重置密码，请稍后重试。',
    });
  });
});
