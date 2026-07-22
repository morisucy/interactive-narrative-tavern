import { ApiError } from './apiClient';

type VerificationLocation = Pick<Location, 'pathname' | 'search' | 'hash'>;
type VerificationHistory = Pick<History, 'state' | 'replaceState'>;

let capturedToken: string | null = null;

export function captureEmailVerificationToken(
  location: VerificationLocation,
  history: VerificationHistory,
): string | null {
  const fragment = location.hash.startsWith('#') ? location.hash.slice(1) : location.hash;
  const token = new URLSearchParams(fragment).get('token')?.trim() || null;

  if (location.hash) {
    history.replaceState(history.state, '', `${location.pathname}${location.search}`);
  }

  return token;
}

export function initializeEmailVerificationToken(
  location: VerificationLocation,
  history: VerificationHistory,
): void {
  capturedToken = captureEmailVerificationToken(location, history);
}

export function readCapturedEmailVerificationToken(): string | null {
  return capturedToken;
}

export function clearCapturedEmailVerificationToken(): void {
  capturedToken = null;
}

export function emailVerificationErrorMessage(error: unknown): string {
  if (error instanceof ApiError && error.code === 'VERIFICATION_TOKEN_INVALID') {
    return '验证链接无效、已过期或已经使用，请重新获取验证邮件。';
  }
  return '暂时无法完成邮箱验证，请稍后重试。';
}
