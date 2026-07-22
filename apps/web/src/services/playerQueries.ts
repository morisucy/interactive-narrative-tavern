import { QueryClient, queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { AdventureRecord, AuthMeResponse, AuthResponse, UserCapabilities } from '../types';
import {
  fetchAuthMe,
  confirmPasswordResetToken,
  loginWithPassword,
  logoutCurrentSession,
  refreshAuthSession,
  registerUser,
  requestPasswordResetEmail,
  resendOwnVerificationEmail,
  verifyEmailToken,
} from './authClient';
import { ApiError, clearStoredAuthTokens, readStoredAuthTokens } from './apiClient';
import {
  getActiveAttempt,
  getAdventure,
  changeAdventureModelProfile,
  listAdventureOptions,
  listAdventures,
  mapAdventureToRecord,
  type PlayerAdventure,
} from './adventureClient';
import { playerQuotaQueryKey } from './quotaClient';

export const playerAuthQueryKey = ['player', 'authentication'] as const;
export const playerAdventureOptionsQueryKey = ['player', 'adventures', 'options'] as const;
export const playerAdventuresQueryKey = ['player', 'adventures'] as const;
export const playerAdventureQueryKey = (adventureId: string) =>
  ['player', 'adventures', adventureId] as const;
export const playerActiveAttemptQueryKey = (adventureId: string) =>
  ['player', 'adventures', adventureId, 'attempts', 'active'] as const;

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

export const PLAYER_ROUTE_PATHS = {
  adventures: '/',
  account: '/account',
} as const;

export type PlayerRoute = keyof typeof PLAYER_ROUTE_PATHS;

export function resolvePlayerRoute(path: string): PlayerRoute {
  return path === PLAYER_ROUTE_PATHS.account ? 'account' : 'adventures';
}

export function setPlayerAuthentication(
  queryClient: QueryClient,
  authentication: AuthMeResponse,
): void {
  queryClient.setQueryData(playerAuthQueryKey, authentication);
}

export function clearPlayerAuthentication(queryClient: QueryClient): void {
  queryClient.setQueryData(playerAuthQueryKey, null);
}

export async function resetPlayerAccountQueries(queryClient: QueryClient): Promise<void> {
  await queryClient.cancelQueries({ queryKey: ['player'] });
  queryClient.removeQueries({ queryKey: ['player'] });
}

export function getCachedPlayerAccountId(): string | null {
  return playerQueryClient.getQueryData<AuthMeResponse | null>(playerAuthQueryKey)?.user.userId ?? null;
}

export function playerAdventureOptionsQueryOptions() {
  return queryOptions({
    queryKey: playerAdventureOptionsQueryKey,
    queryFn: listAdventureOptions,
  });
}

export function playerAdventuresQueryOptions() {
  return queryOptions({
    queryKey: playerAdventuresQueryKey,
    queryFn: async () => (await listAdventures()).map(mapAdventureToRecord),
  });
}

export function playerAdventureQueryOptions(adventureId: string) {
  return queryOptions({
    queryKey: playerAdventureQueryKey(adventureId),
    queryFn: () => getAdventure(adventureId),
    enabled: Boolean(adventureId),
  });
}

export function playerActiveAttemptQueryOptions(adventureId: string) {
  return queryOptions({
    queryKey: playerActiveAttemptQueryKey(adventureId),
    queryFn: async () => {
      try {
        return await getActiveAttempt(adventureId);
      } catch (error) {
        if (error instanceof ApiError && error.status === 404) {
          return null;
        }
        throw error;
      }
    },
    enabled: Boolean(adventureId),
    retry: false,
  });
}

export function usePlayerAdventures() {
  return useQuery(playerAdventuresQueryOptions());
}

export function usePlayerAdventureOptions() {
  return useQuery(playerAdventureOptionsQueryOptions());
}

export function usePlayerAdventure(adventureId: string | null) {
  return useQuery(playerAdventureQueryOptions(adventureId ?? ''));
}

export function usePlayerActiveAttempt(adventureId: string | null) {
  return useQuery(playerActiveAttemptQueryOptions(adventureId ?? ''));
}

export function useChangePlayerAdventureModelProfile() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ adventureId, modelProfileCode, expectedVersion }: {
      adventureId: string;
      modelProfileCode: string;
      expectedVersion: number;
    }) => changeAdventureModelProfile(adventureId, modelProfileCode, expectedVersion),
    onSuccess: (adventure) => {
      cachePlayerAdventure(queryClient, adventure);
      void invalidatePlayerAdventureQueries(queryClient, adventure.adventureId);
    },
  });
}

export function cachePlayerAdventure(queryClient: QueryClient, adventure: PlayerAdventure): void {
  queryClient.setQueryData(playerAdventureQueryKey(adventure.adventureId), adventure);
  queryClient.setQueryData(playerAdventuresQueryKey, (current: AdventureRecord[] | undefined) => {
    const record = mapAdventureToRecord(adventure);
    if (!current) return [record];
    const index = current.findIndex((item) => item.id === record.id);
    if (index < 0) return [record, ...current];
    const next = [...current];
    next[index] = record;
    return next;
  });
}

export function invalidatePlayerAdventureQueries(
  queryClient: QueryClient,
  adventureId?: string,
): Promise<void[]> {
  const invalidations = [
    queryClient.invalidateQueries({ queryKey: playerAdventuresQueryKey }),
    queryClient.invalidateQueries({ queryKey: playerAdventureOptionsQueryKey }),
    queryClient.invalidateQueries({ queryKey: playerQuotaQueryKey }),
  ];
  if (adventureId) {
    invalidations.push(queryClient.invalidateQueries({ queryKey: playerAdventureQueryKey(adventureId) }));
    invalidations.push(queryClient.invalidateQueries({ queryKey: playerActiveAttemptQueryKey(adventureId) }));
  }
  return Promise.all(invalidations);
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

export async function verifyPlayerEmail(token: string): Promise<AuthMeResponse> {
  return asAuthentication(await verifyEmailToken(token));
}

export async function resendPlayerVerificationEmail(): Promise<void> {
  await resendOwnVerificationEmail();
}

export async function requestPlayerPasswordReset(email: string): Promise<void> {
  await requestPasswordResetEmail(email);
}

export async function confirmPlayerPasswordReset(token: string, newPassword: string): Promise<void> {
  await confirmPasswordResetToken(token, newPassword);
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
