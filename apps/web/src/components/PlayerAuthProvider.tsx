import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, useContext, useMemo, type ReactNode } from 'react';
import type { AuthMeResponse } from '../types';
import { useGameStore } from '../store/useGameStore';
import {
  clearPlayerAuthentication,
  confirmPlayerPasswordReset,
  loginPlayer,
  logoutPlayer,
  playerAuthQueryKey,
  registerPlayer,
  requestPlayerPasswordReset,
  resendPlayerVerificationEmail,
  restorePlayerAuthentication,
  resetPlayerAccountQueries,
  setPlayerAuthentication,
  verifyPlayerEmail,
} from '../services/playerQueries';

type RegistrationOutcome = 'authenticated' | 'verification-required' | 'failed';

type PlayerAuthContextValue = {
  authentication: AuthMeResponse | null;
  isReady: boolean;
  isLoading: boolean;
  error: string | null;
  loginWithPassword: (email: string, password: string) => Promise<boolean>;
  registerUser: (email: string, password: string, nickname: string) => Promise<RegistrationOutcome>;
  verifyEmail: (token: string) => Promise<void>;
  resendVerificationEmail: () => Promise<void>;
  requestPasswordReset: (email: string) => Promise<boolean>;
  confirmPasswordReset: (token: string, newPassword: string) => Promise<void>;
  clearCredentialError: () => void;
  logout: () => Promise<void>;
};

const PlayerAuthContext = createContext<PlayerAuthContextValue | null>(null);

export function PlayerAuthProvider({
  children,
  restoreEnabled = true,
}: {
  children: ReactNode;
  restoreEnabled?: boolean;
}) {
  const queryClient = useQueryClient();
  const resetForLogout = useGameStore(state => state.resetForLogout);
  const authenticationQuery = useQuery({
    queryKey: playerAuthQueryKey,
    queryFn: restorePlayerAuthentication,
    enabled: restoreEnabled,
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
  const verificationMutation = useMutation({
    mutationFn: verifyPlayerEmail,
    onSuccess: async authentication => {
      await resetPlayerAccountQueries(queryClient);
      resetForLogout();
      setPlayerAuthentication(queryClient, authentication);
    },
  });
  const resendVerificationMutation = useMutation({
    mutationFn: resendPlayerVerificationEmail,
  });
  const passwordResetRequestMutation = useMutation({
    mutationFn: requestPlayerPasswordReset,
  });
  const passwordResetConfirmationMutation = useMutation({
    mutationFn: ({ token, newPassword }: { token: string; newPassword: string }) =>
      confirmPlayerPasswordReset(token, newPassword),
    onSuccess: async () => {
      await resetPlayerAccountQueries(queryClient);
      resetForLogout();
    },
  });
  const logoutMutation = useMutation({
    mutationFn: logoutPlayer,
  });

  const value = useMemo<PlayerAuthContextValue>(() => ({
    authentication: authenticationQuery.data ?? null,
    isReady: !restoreEnabled || !authenticationQuery.isPending,
    isLoading: loginMutation.isPending || registrationMutation.isPending || verificationMutation.isPending
      || resendVerificationMutation.isPending || passwordResetRequestMutation.isPending
      || passwordResetConfirmationMutation.isPending || logoutMutation.isPending,
    error: errorMessage(loginMutation.error ?? registrationMutation.error),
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
    verifyEmail: async (token) => {
      await verificationMutation.mutateAsync(token);
    },
    resendVerificationEmail: async () => {
      await resendVerificationMutation.mutateAsync();
    },
    requestPasswordReset: async (email) => {
      try {
        await passwordResetRequestMutation.mutateAsync(email);
        return true;
      } catch {
        return false;
      }
    },
    confirmPasswordReset: async (token, newPassword) => {
      await passwordResetConfirmationMutation.mutateAsync({ token, newPassword });
    },
    clearCredentialError: () => {
      loginMutation.reset();
      registrationMutation.reset();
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
    passwordResetConfirmationMutation,
    passwordResetRequestMutation,
    queryClient,
    registrationMutation,
    resendVerificationMutation,
    restoreEnabled,
    resetForLogout,
    verificationMutation,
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
