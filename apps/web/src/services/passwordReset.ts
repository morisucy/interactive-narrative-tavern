import { ApiError } from './apiClient';

type PasswordResetLocation = Pick<Location, 'pathname' | 'search' | 'hash'>;
type PasswordResetHistory = Pick<History, 'state' | 'replaceState'>;

let capturedToken: string | null = null;

export function capturePasswordResetToken(
  location: PasswordResetLocation,
  history: PasswordResetHistory,
): string | null {
  const fragment = location.hash.startsWith('#') ? location.hash.slice(1) : location.hash;
  const token = new URLSearchParams(fragment).get('token')?.trim() || null;

  if (location.hash) {
    history.replaceState(history.state, '', `${location.pathname}${location.search}`);
  }

  return token;
}

export function initializePasswordResetToken(
  location: PasswordResetLocation,
  history: PasswordResetHistory,
): void {
  capturedToken = capturePasswordResetToken(location, history);
}

export function readCapturedPasswordResetToken(): string | null {
  return capturedToken;
}

export function clearCapturedPasswordResetToken(): void {
  capturedToken = null;
}

export type PasswordResetFailure = {
  state: 'invalid' | 'failed';
  message: string;
};

export function passwordResetFailure(error: unknown): PasswordResetFailure {
  if (error instanceof ApiError && error.code === 'PASSWORD_RESET_TOKEN_INVALID') {
    return {
      state: 'invalid',
      message: '重置链接无效、已过期或已经使用，请重新申请。',
    };
  }
  return {
    state: 'failed',
    message: '暂时无法重置密码，请稍后重试。',
  };
}
