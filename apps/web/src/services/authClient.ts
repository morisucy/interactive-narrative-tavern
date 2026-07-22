import {
  createJavaApiClient,
  type components,
} from '../../../../packages/api-client/src';
import type {
  AuthMeResponse,
  AuthResponse,
  CapabilityMenu,
  PersistedUser,
  UserCapabilities,
} from '../types';
import {
  ApiError,
  accessTokenStore,
  clearStoredAuthTokens,
  persistAuthTokens,
} from './apiClient';

const javaApi = createJavaApiClient('', accessTokenStore);

type ApiEnvelope<T> = {
  code?: string;
  data?: T;
  message?: string;
  traceId?: string;
};

function unwrap<T>(result: { data?: ApiEnvelope<T>; error?: unknown; response: Response }): T {
  const envelope = result.data;
  if (!envelope?.data) {
    const errorEnvelope = result.error as ApiEnvelope<never> | undefined;
    throw new ApiError({
      code: errorEnvelope?.code ?? 'HTTP_ERROR',
      message: errorEnvelope?.message ?? `API request failed: ${result.response.status}`,
      status: result.response.status,
      details: result.error,
      traceId: errorEnvelope?.traceId,
    });
  }
  return envelope.data;
}

function account(account: components['schemas']['AccountPayload'] | undefined): PersistedUser {
  if (!account?.accountId || !account.nickname) {
    throw new Error('Account response is incomplete.');
  }
  return {
    userId: account.accountId,
    email: account.email,
    nickname: account.nickname,
    status: account.status,
    profile: account.profile ?? null,
  };
}

function capabilities(payload: components['schemas']['CapabilitiesPayload'] | undefined): UserCapabilities {
  const menus: CapabilityMenu[] = (payload?.menus ?? []).map((menu) => {
    const menuType: CapabilityMenu['menuType'] =
      menu.menuType === 'GROUP' || menu.menuType === 'ACTION' ? menu.menuType : 'PAGE';
    return {
      clientApplicationCode: menu.clientApplicationCode ?? 'PLAYER_WEB',
      code: menu.code ?? '',
      name: menu.name ?? '',
      path: menu.path,
      icon: menu.icon,
      parentId: menu.parentId,
      menuType,
      sortNo: menu.sortNo ?? 0,
    };
  });
  const quota = payload?.currentQuota;
  return {
    roles: payload?.roles ?? [],
    permissionCodes: payload?.permissionCodes ?? [],
    featureFlags: payload?.featureFlags ?? {},
    enabledFeatures: payload?.enabledFeatures ?? [],
    currentQuota: quota?.planCode && quota.planName && quota.effectiveFrom
      ? {
          planCode: quota.planCode,
          planName: quota.planName,
          quotaPlanRevisionId: quota.quotaPlanRevisionId,
          dailyTurnLimit: quota.dailyTurnLimit ?? 0,
          dailyTokenLimit: quota.dailyTokenLimit ?? 0,
          maxCharacterCount: quota.maxCharacterCount ?? 0,
          maxActiveSessionCount: quota.maxActiveSessionCount ?? 0,
          canUploadCustomWorld: quota.canUploadCustomWorld ?? false,
          canUsePremiumModels: quota.canUsePremiumModels ?? false,
          effectiveFrom: quota.effectiveFrom,
          effectiveTo: quota.effectiveTo,
          meters: (quota.meters ?? []).map(meter => ({
            metric: meter.metric ?? '',
            windowUnit: meter.windowUnit ?? '',
            windowSize: meter.windowSize ?? 1,
            limit: meter.limit ?? 0,
            consumed: meter.consumed ?? 0,
            reserved: meter.reserved ?? 0,
            adjustment: meter.adjustment ?? 0,
            remaining: meter.remaining ?? 0,
            windowStart: meter.windowStart,
            resetAt: meter.resetAt,
          })),
        }
      : null,
    menus,
  };
}

function authentication(payload: components['schemas']['AuthResponse']): AuthResponse {
  if (!payload.accessToken || !payload.session?.sessionId || !payload.session.expiresAt) {
    throw new Error('Authentication response is incomplete.');
  }
  return {
    accessToken: payload.accessToken,
    session: {
      sessionId: payload.session.sessionId,
      expiresAt: payload.session.expiresAt,
      lastActiveAt: payload.session.lastActiveAt,
    },
    user: account(payload.account),
    capabilities: capabilities(payload.capabilities),
  };
}

export async function attemptTokenRefresh(): Promise<boolean> {
  try {
    await refreshAuthSession();
    return true;
  } catch {
    clearStoredAuthTokens();
    return false;
  }
}

export async function loginWithPassword(email: string, password: string) {
  const response = authentication(unwrap(await javaApi.POST('/api/v1/auth/login', {
    body: { email, password },
  })));
  persistAuthTokens(response.accessToken);
  return response;
}

export async function registerUser(email: string, password: string, nickname: string) {
  const registration = unwrap(await javaApi.POST('/api/v1/auth/register', {
    body: { email, password, nickname },
  }));
  const response = registration.authentication ? authentication(registration.authentication) : null;
  if (response) {
    persistAuthTokens(response.accessToken);
  }
  return {
    authentication: response,
    verificationRequired: registration.verificationRequired ?? !response,
  };
}

export async function verifyEmailToken(token: string) {
  const response = authentication(unwrap(await javaApi.POST('/api/v1/auth/verify-email', {
    body: { token },
  })));
  persistAuthTokens(response.accessToken);
  return response;
}

export async function resendOwnVerificationEmail(): Promise<void> {
  unwrap(await javaApi.POST('/api/v1/auth/email-verification-resends'));
}

export async function requestPasswordResetEmail(email: string): Promise<void> {
  unwrap(await javaApi.POST('/api/v1/auth/password-reset-requests', {
    body: { email },
  }));
}

export async function confirmPasswordResetToken(token: string, newPassword: string): Promise<void> {
  unwrap(await javaApi.POST('/api/v1/auth/password-reset-confirmations', {
    body: { token, newPassword },
  }));
  clearStoredAuthTokens();
}

export async function refreshAuthSession() {
  const response = authentication(unwrap(await javaApi.POST('/api/v1/auth/refresh')));
  persistAuthTokens(response.accessToken);
  return response;
}

export async function fetchAuthMe(): Promise<AuthMeResponse> {
  const response = unwrap(await javaApi.GET('/api/v1/auth/me'));
  if (!response.session?.sessionId || !response.session.expiresAt) {
    throw new Error('Authentication status response is incomplete.');
  }
  return {
    authenticated: response.authenticated ?? true,
    session: {
      sessionId: response.session.sessionId,
      expiresAt: response.session.expiresAt,
      lastActiveAt: response.session.lastActiveAt,
    },
    user: account(response.account),
    capabilities: capabilities(response.capabilities),
  };
}

export async function logoutCurrentSession() {
  unwrap(await javaApi.POST('/api/v1/auth/logout'));
  clearStoredAuthTokens();
}
