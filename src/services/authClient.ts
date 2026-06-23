import type { AuthMeResponse, AuthResponse } from '../types';
import {
  apiRequest,
  clearStoredAuthTokens,
  persistAuthTokens,
  readStoredAuthTokens
} from './apiClient';

export async function loginWithPassword(email: string, password: string) {
  const response = await apiRequest<AuthResponse>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({
      email,
      password
    })
  });

  persistAuthTokens(response.accessToken, response.refreshToken);
  return response;
}

export async function refreshAuthSession() {
  const { refreshToken } = readStoredAuthTokens();
  if (!refreshToken) {
    return null;
  }

  const response = await apiRequest<AuthResponse>('/api/auth/refresh', {
    method: 'POST',
    body: JSON.stringify({
      refreshToken
    })
  });

  persistAuthTokens(response.accessToken, response.refreshToken);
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
