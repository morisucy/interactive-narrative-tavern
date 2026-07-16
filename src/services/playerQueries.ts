import { QueryClient } from '@tanstack/react-query';
import type { AuthMeResponse, AuthResponse, UserCapabilities } from '../types';
import {
  fetchAuthMe,
  loginWithPassword,
  logoutCurrentSession,
  refreshAuthSession,
  registerUser,
} from './authClient';
import { clearStoredAuthTokens, readStoredAuthTokens } from './apiClient';

export const playerAuthQueryKey = ['player', 'authentication'] as const;

export const playerQueryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: false,
      staleTime: 15_000,
      refetchOnWindowFocus: false,
    },
  },
});

export type PlayerMenuItem = {
  code: string;
  label: string;
  path: string;
};

export function setPlayerAuthentication(
  queryClient: QueryClient,
  authentication: AuthMeResponse,
): void {
  queryClient.setQueryData(playerAuthQueryKey, authentication);
}

export function clearPlayerAuthentication(queryClient: QueryClient): void {
  queryClient.setQueryData(playerAuthQueryKey, null);
}

export function getCachedPlayerAccountId(): string | null {
  return playerQueryClient.getQueryData<AuthMeResponse | null>(playerAuthQueryKey)?.user.userId ?? null;
}

export function projectPlayerMenus(capabilities: UserCapabilities): PlayerMenuItem[] {
  return capabilities.menus
    .filter(menu => menu.clientApplicationCode === 'PLAYER_WEB' && menu.menuType === 'PAGE')
    .filter(menu => Boolean(menu.code && menu.path))
    .sort((left, right) => left.sortNo - right.sortNo)
    .map(menu => ({ code: menu.code, label: menu.name, path: menu.path ?? '/' }));
}

export async function restorePlayerAuthentication(): Promise<AuthMeResponse | null> {
  try {
    if (!readStoredAuthTokens().accessToken) {
      await refreshAuthSession();
    }
    return await fetchAuthMe().catch(async () => {
      await refreshAuthSession();
      return fetchAuthMe();
    });
  } catch {
    clearStoredAuthTokens();
    return null;
  }
}

export async function loginPlayer(email: string, password: string): Promise<AuthMeResponse> {
  return asAuthentication(await loginWithPassword(email, password));
}

export async function registerPlayer(email: string, password: string, nickname: string) {
  const result = await registerUser(email, password, nickname);
  return {
    authentication: result.authentication ? asAuthentication(result.authentication) : null,
    verificationRequired: result.verificationRequired,
  };
}

export async function logoutPlayer(): Promise<void> {
  await logoutCurrentSession();
}

function asAuthentication(response: AuthResponse): AuthMeResponse {
  return {
    authenticated: true,
    session: response.session,
    user: response.user,
    capabilities: response.capabilities,
  };
}
