import type { AuthMeResponse, AuthResponse } from '../types';
import {
  apiRequest,
  clearStoredAuthTokens,
  persistAuthTokens
} from './apiClient';

/**
 * 尝试使用 refresh token 刷新会话。
 * refresh token 存储在 httpOnly cookie 中，自动随请求携带。
 * 直接使用 fetch 调用 /api/auth/refresh，不经过 apiRequest，避免递归触发 401 拦截。
 * @returns true 刷新成功，false 刷新失败
 */
export async function attemptTokenRefresh(): Promise<boolean> {
  try {
    const res = await fetch('/api/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      credentials: 'include',
    });

    if (!res.ok) {
      clearStoredAuthTokens();
      return false;
    }

    const data = (await res.json()) as AuthResponse;
    persistAuthTokens(data.accessToken);
    return true;
  } catch {
    clearStoredAuthTokens();
    return false;
  }
}

export async function loginWithPassword(email: string, password: string) {
  const response = await apiRequest<AuthResponse>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({
      email,
      password
    })
  });

  persistAuthTokens(response.accessToken);
  return response;
}

export async function registerUser(email: string, password: string, nickname: string, gender?: string) {
  const response = await apiRequest<AuthResponse>('/api/auth/register', {
    method: 'POST',
    body: JSON.stringify({
      email,
      password,
      nickname,
      gender
    })
  });

  persistAuthTokens(response.accessToken);
  return response;
}

export async function refreshAuthSession() {
  const response = await apiRequest<AuthResponse>('/api/auth/refresh', {
    method: 'POST'
  });

  persistAuthTokens(response.accessToken);
  return response;
}

export async function fetchAuthMe() {
  return apiRequest<AuthMeResponse>('/api/auth/me');
}

export async function logoutCurrentSession() {
  try {
    await apiRequest<{ ok: boolean }>('/api/auth/logout', {
      method: 'POST'
    });
  } finally {
    clearStoredAuthTokens();
  }
}
