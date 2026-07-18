import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, useContext, useMemo, type ReactNode } from 'react';
import type { AuthMeResponse } from '../types';
import { useGameStore } from '../store/useGameStore';
import {
  clearPlayerAuthentication,
  loginPlayer,
  logoutPlayer,
  playerAuthQueryKey,
  registerPlayer,
  restorePlayerAuthentication,
  setPlayerAuthentication,
} from '../services/playerQueries';

type RegistrationOutcome = 'authenticated' | 'verification-required' | 'failed';

type PlayerAuthContextValue = {
  authentication: AuthMeResponse | null;
  isReady: boolean;
  isLoading: boolean;
  error: string | null;
  loginWithPassword: (email: string, password: string) => Promise<boolean>;
  registerUser: (email: string, password: string, nickname: string) => Promise<RegistrationOutcome>;
  logout: () => Promise<void>;
};

const PlayerAuthContext = createContext<PlayerAuthContextValue | null>(null);

export function PlayerAuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const resetForLogout = useGameStore(state => state.resetForLogout);
  const authenticationQuery = useQuery({
    queryKey: playerAuthQueryKey,
    queryFn: restorePlayerAuthentication,
  });
  const loginMutation = useMutation({
    mutationFn: ({ email, password }: { email: string; password: string }) => loginPlayer(email, password),
    onSuccess: authentication => setPlayerAuthentication(queryClient, authentication),
  });
  const registrationMutation = useMutation({
    mutationFn: ({ email, password, nickname }: { email: string; password: string; nickname: string }) =>
      registerPlayer(email, password, nickname),
    onSuccess: result => {
      if (result.authentication) {
        setPlayerAuthentication(queryClient, result.authentication);
      } else {
        clearPlayerAuthentication(queryClient);
      }
    },
  });
  const logoutMutation = useMutation({
    mutationFn: logoutPlayer,
  });

  const value = useMemo<PlayerAuthContextValue>(() => ({
    authentication: authenticationQuery.data ?? null,
    isReady: !authenticationQuery.isPending,
    isLoading: loginMutation.isPending || registrationMutation.isPending || logoutMutation.isPending,
    error: errorMessage(loginMutation.error ?? registrationMutation.error ?? logoutMutation.error),
    loginWithPassword: async (email, password) => {
      try {
        await loginMutation.mutateAsync({ email, password });
        return true;
      } catch {
        return false;
      }
    },
    registerUser: async (email, password, nickname) => {
      try {
        const result = await registrationMutation.mutateAsync({ email, password, nickname });
        return result.authentication ? 'authenticated' : 'verification-required';
      } catch {
        return 'failed';
      }
    },
    logout: async () => {
      try {
        await logoutMutation.mutateAsync();
      } finally {
        clearPlayerAuthentication(queryClient);
        resetForLogout();
      }
    },
  }), [
    authenticationQuery.data,
    authenticationQuery.isPending,
    loginMutation,
    logoutMutation,
    queryClient,
    registrationMutation,
    resetForLogout,
  ]);

  return <PlayerAuthContext.Provider value={value}>{children}</PlayerAuthContext.Provider>;
}

export function usePlayerAuth(): PlayerAuthContextValue {
  const context = useContext(PlayerAuthContext);
  if (!context) {
    throw new Error('usePlayerAuth must be used inside PlayerAuthProvider');
  }
  return context;
}

function errorMessage(error: Error | null): string | null {
  return error?.message ?? null;
}
