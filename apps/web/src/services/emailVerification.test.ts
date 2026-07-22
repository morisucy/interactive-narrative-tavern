import { describe, expect, it, vi } from 'vitest';
import { ApiError } from './apiClient';
import {
  captureEmailVerificationToken,
  clearCapturedEmailVerificationToken,
  emailVerificationErrorMessage,
  initializeEmailVerificationToken,
  readCapturedEmailVerificationToken,
} from './emailVerification';

describe('email verification link', () => {
  it('captures the fragment token and removes it from browser history immediately', () => {
    const replaceState = vi.fn();

    const token = captureEmailVerificationToken(
      { pathname: '/verify-email', search: '?source=mail', hash: '#token=secret%2Bvalue' },
      { state: { navigation: 'mail' }, replaceState },
    );

    expect(token).toBe('secret+value');
    expect(replaceState).toHaveBeenCalledWith(
      { navigation: 'mail' },
      '',
      '/verify-email?source=mail',
    );
  });

  it('clears a malformed fragment without treating it as a token', () => {
    const replaceState = vi.fn();

    const token = captureEmailVerificationToken(
      { pathname: '/verify-email', search: '', hash: '#unexpected=value' },
      { state: null, replaceState },
    );

    expect(token).toBeNull();
    expect(replaceState).toHaveBeenCalledWith(null, '', '/verify-email');
  });

  it('drops the captured token from memory after the verification route is left', () => {
    const replaceState = vi.fn();
    initializeEmailVerificationToken(
      { pathname: '/verify-email', search: '', hash: '#token=one-shot-secret' },
      { state: null, replaceState },
    );

    expect(readCapturedEmailVerificationToken()).toBe('one-shot-secret');
    clearCapturedEmailVerificationToken();
    expect(readCapturedEmailVerificationToken()).toBeNull();
  });

  it('explains that an invalid token may already have been used', () => {
    const error = new ApiError({
      code: 'VERIFICATION_TOKEN_INVALID',
      message: '邮箱验证链接无效或已过期',
      status: 400,
    });

    expect(emailVerificationErrorMessage(error)).toBe(
      '验证链接无效、已过期或已经使用，请重新获取验证邮件。',
    );
    expect(emailVerificationErrorMessage(new Error('offline'))).toBe(
      '暂时无法完成邮箱验证，请稍后重试。',
    );
  });
});
