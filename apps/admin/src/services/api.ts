import {
  createJavaApiClient,
  createMemoryAccessTokenStore,
  type components,
} from '../../../../packages/api-client/src'

type ApiEnvelope<T> = {
  code?: string
  data?: T
  message?: string
  traceId?: string
}

type ApiResult<T> = {
  data?: ApiEnvelope<T>
  error?: unknown
  response: Response
}

export type AdminAuthentication = components['schemas']['AuthResponse']
export type AdminAccount = components['schemas']['AdminAccountPayload']
export type AdminAccountPage = components['schemas']['PageResponseAdminAccountPayload']
export type AdminAdventure = components['schemas']['AdminAdventureRecord']
export type AdminAdventurePage = components['schemas']['PageResponseAdminAdventureRecord']

export const AUTH_EXPIRED_EVENT = 'intavern:admin-auth-expired'

const accessTokens = createMemoryAccessTokenStore()
const javaApi = createJavaApiClient('', accessTokens)
let refreshPromise: Promise<AdminAuthentication> | null = null

export class AdminApiError extends Error {
  readonly code: string
  readonly status: number
  readonly traceId?: string

  constructor(code: string, message: string, status: number, traceId?: string) {
    super(message)
    this.name = 'AdminApiError'
    this.code = code
    this.status = status
    this.traceId = traceId
  }
}

function unwrap<T>(result: ApiResult<T>): T {
  if (result.data?.data !== undefined) {
    return result.data.data
  }
  const error = result.error as ApiEnvelope<never> | undefined
  throw new AdminApiError(
    error?.code ?? 'HTTP_ERROR',
    error?.message ?? `请求失败 (${result.response.status})`,
    result.response.status,
    error?.traceId,
  )
}

function storeAuthentication(authentication: AdminAuthentication): AdminAuthentication {
  if (!authentication.accessToken || !authentication.account?.accountId) {
    throw new AdminApiError('INVALID_RESPONSE', '认证响应不完整', 500)
  }
  accessTokens.set(authentication.accessToken)
  return authentication
}

async function requestWithRefresh<T>(request: () => Promise<ApiResult<T>>): Promise<T> {
  let result = await request()
  if (result.response.status === 401) {
    try {
      await refreshAuthentication()
      result = await request()
    } catch (error) {
      accessTokens.clear()
      window.dispatchEvent(new Event(AUTH_EXPIRED_EVENT))
      throw error
    }
  }
  return unwrap(result)
}

export async function loginWithPassword(email: string, password: string): Promise<AdminAuthentication> {
  const authentication = unwrap(await javaApi.POST('/api/v1/auth/login', {
    body: { email, password },
  }))
  return storeAuthentication(authentication)
}

export function refreshAuthentication(): Promise<AdminAuthentication> {
  if (!refreshPromise) {
    refreshPromise = javaApi.POST('/api/v1/auth/refresh')
      .then(unwrap)
      .then(storeAuthentication)
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

export async function logoutAuthentication(): Promise<void> {
  unwrap(await javaApi.POST('/api/v1/auth/logout'))
  accessTokens.clear()
}

export function clearAuthentication(): void {
  accessTokens.clear()
}

export function getAccounts(page = 1, limit = 20): Promise<AdminAccountPage> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts', {
    params: { query: { page, limit } },
  }))
}

export function assignAccountRole(accountId: string, roleCode: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.PUT('/api/v1/admin/accounts/{accountId}/roles/{roleCode}', {
    params: { path: { accountId, roleCode } },
  }))
}

export function revokeAccountRole(accountId: string, roleCode: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.DELETE('/api/v1/admin/accounts/{accountId}/roles/{roleCode}', {
    params: { path: { accountId, roleCode } },
  }))
}

export function getAdventures(page = 1, limit = 20): Promise<AdminAdventurePage> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/adventures', {
    params: { query: { page, limit } },
  }))
}
