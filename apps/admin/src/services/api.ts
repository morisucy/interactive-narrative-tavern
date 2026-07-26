import {
  createJavaApiClient,
  createMemoryAccessTokenStore,
  type components,
  type operations,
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
export type AdminAttemptDiagnostics = components['schemas']['AdminAttemptDiagnosticsPayload']
export type AdminTurnDiagnostics = components['schemas']['AdminTurnDiagnosticsPayload']
export type AdminSession = components['schemas']['AdminSessionPayload']
export type VerificationDeliveryPayload = components['schemas']['VerificationDeliveryPayload']
export type VerificationDeliveryCommandPayload = components['schemas']['VerificationDeliveryCommandPayload']
export type AccessCatalog = components['schemas']['AccessCatalogPayload']
export type AdminRole = components['schemas']['AdminRolePayload']
export type AdminPermission = components['schemas']['AdminPermissionPayload']
export type AdminRoleTemplate = components['schemas']['AdminRoleTemplatePayload']
export type AdminMenu = components['schemas']['AdminMenuPayload']
export type AdminFeature = components['schemas']['AdminFeaturePayload']
export type CreateRoleRequest = components['schemas']['CreateRoleRequest']
export type UpdateRoleRequest = components['schemas']['UpdateRoleRequest']
export type ConfigurationRevision = components['schemas']['ConfigurationRevisionRecord']
export type ConfigurationRevisionDetail = components['schemas']['ConfigurationRevisionDetail']
export type TestConsoleStatus = components['schemas']['TestConsoleStatus']
export type TestScenarioActivation = components['schemas']['TestScenarioActivation']
export type TestScenarioDefinition = components['schemas']['TestScenarioDefinition']
export type ActivateScenarioRequest = components['schemas']['ActivateScenarioRequest']
export type ConfigureEphemeralProviderRequest = components['schemas']['ConfigureEphemeralProviderRequest']
export type EphemeralModelProfile = components['schemas']['EphemeralModelProfile']
export type EphemeralProviderProbe = components['schemas']['EphemeralProviderProbe']
export type DisableEphemeralProviderRequest = operations['disableProvider']['parameters']['query']
export type FixtureResult = components['schemas']['FixtureResult']
export type QuotaSummary = components['schemas']['QuotaSummary']
export type QuotaAdjustment = components['schemas']['QuotaAdjustmentRecord']
export type QuotaAdjustmentRequest = components['schemas']['AdjustmentRequest']
export type QuotaPlanRevision = components['schemas']['QuotaPlanRevisionView']
export type QuotaAssignment = components['schemas']['QuotaAssignmentRow']
export type CreateQuotaPlanRevisionRequest = components['schemas']['CreateRevisionRequest']
export type CreateQuotaAssignmentRequest = components['schemas']['AssignmentRequest']
export type ScheduleQuotaMigrationRequest = components['schemas']['MigrationRequest']
export type GenerationGovernanceWorkspace = components['schemas']['Workspace']
export type ModelProfileRevision = components['schemas']['ModelProfileRevisionView']
export type GenerationPolicyRelease = components['schemas']['GenerationPolicyReleaseView']
export type ProviderRouteHealth = components['schemas']['ProviderRouteHealth']
export type GenerationAttemptDiagnostics = components['schemas']['GenerationAttemptDiagnostics']
export type CreateModelProfileRequest = components['schemas']['CreateModelProfileRequest']
export type CreateGenerationPolicyRequest = components['schemas']['CreateGenerationPolicyRequest']
export type GovernanceRevision = components['schemas']['GovernanceRevisionPayload']
export type WorldReviewDecisionRequest = components['schemas']['WorldReviewDecisionRequest']
export type WorldSafetyActionRequest = components['schemas']['WorldSafetyActionRequest']
export type AdminAuditLog = components['schemas']['AdminAuditLogPayload']
export type AdminAuditLogPage = components['schemas']['PageResponseAdminAuditLogPayload']
export type AccountMailJobDiagnostics = components['schemas']['AccountMailJobDiagnosticsPayload']
export type AccountMailDelivery = components['schemas']['AccountMailDeliveryAdminRecord']
export type MailDeliveryReconciliationRequest = components['schemas']['MailDeliveryReconciliationRequest']
export type MailDeliveryReconciliationResult = components['schemas']['MailDeliveryReconciliationResult']

export type AuditLogFilters = {
  actor?: string
  action?: string
  target?: string
  from?: string
  to?: string
  page?: number
  limit?: number
}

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

export function assignAccountRole(accountId: string, roleCode: string, reason: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.PUT('/api/v1/admin/accounts/{accountId}/roles/{roleCode}', {
    params: { path: { accountId, roleCode } },
    body: { reason },
  }))
}

export function revokeAccountRole(accountId: string, roleCode: string, reason: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.DELETE('/api/v1/admin/accounts/{accountId}/roles/{roleCode}', {
    params: { path: { accountId, roleCode } },
    body: { reason },
  }))
}

export function disableAccount(accountId: string, reason: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/accounts/{accountId}/disable', {
    params: { path: { accountId } },
    body: { reason },
  }))
}

export function restoreAccount(accountId: string, reason: string): Promise<AdminAccount> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/accounts/{accountId}/restore', {
    params: { path: { accountId } },
    body: { reason },
  }))
}

export function getAccountSessions(accountId: string): Promise<AdminSession[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts/{accountId}/sessions', {
    params: { path: { accountId } },
  }))
}

export function revokeAccountSession(accountId: string, sessionId: string, reason: string): Promise<AdminSession> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/accounts/{accountId}/sessions/{sessionId}/revoke', {
    params: { path: { accountId, sessionId } },
    body: { reason },
  }))
}

export function getAccountVerificationDeliveries(accountId: string): Promise<VerificationDeliveryPayload[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts/{accountId}/verification-deliveries', {
    params: { path: { accountId } },
  }))
}

export function resendAccountVerification(
  accountId: string,
  reason: string,
): Promise<VerificationDeliveryCommandPayload> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/accounts/{accountId}/verification-deliveries', {
    params: { path: { accountId } },
    body: { reason },
  }))
}

export function getAdventures(page = 1, limit = 20): Promise<AdminAdventurePage> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/adventures', {
    params: { query: { page, limit } },
  }))
}

export function getAdventure(adventureId: string): Promise<AdminAdventure> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/adventures/{adventureId}', {
    params: { path: { adventureId } },
  }))
}

export function getAccessCatalog(): Promise<AccessCatalog> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/access/catalog'))
}

export function createRole(body: CreateRoleRequest): Promise<AdminRole> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/access/roles', { body }))
}

export function updateRole(roleCode: string, body: UpdateRoleRequest): Promise<AdminRole> {
  return requestWithRefresh(() => javaApi.PUT('/api/v1/admin/access/roles/{roleCode}', {
    params: { path: { roleCode } },
    body,
  }))
}

export function getAccountFeatures(accountId: string): Promise<AdminFeature[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts/{accountId}/features', {
    params: { path: { accountId } },
  }))
}

export function assignAccountFeature(
  accountId: string,
  featureCode: string,
  enabled: boolean,
  reason: string,
): Promise<AdminFeature> {
  return requestWithRefresh(() => javaApi.PUT('/api/v1/admin/accounts/{accountId}/features/{featureCode}', {
    params: { path: { accountId, featureCode } },
    body: { enabled, reason },
  }))
}

export function getAdventureAttempts(adventureId: string): Promise<AdminAttemptDiagnostics[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/adventures/{adventureId}/attempts', {
    params: { path: { adventureId } },
  }))
}

export function getAdventureTurns(adventureId: string): Promise<AdminTurnDiagnostics[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/adventures/{adventureId}/turns', {
    params: { path: { adventureId } },
  }))
}

export function cancelAdventureAttempt(
  adventureId: string,
  commandId: string,
  reason: string,
): Promise<AdminAttemptDiagnostics> {
  return requestWithRefresh(() => javaApi.POST(
    '/api/v1/admin/adventures/{adventureId}/attempts/by-command/{commandId}/cancellation',
    { params: { path: { adventureId, commandId } }, body: { reason } },
  ))
}

export function getAuditLogs(filters: AuditLogFilters = {}): Promise<AdminAuditLogPage> {
  const { actor, action, target, from, to, page = 1, limit = 20 } = filters
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/audit-logs', {
    params: {
      query: {
        actor: actor || undefined,
        action: action || undefined,
        target: target || undefined,
        from: from || undefined,
        to: to || undefined,
        page,
        limit,
      },
    },
  }))
}

export function getAccountMailJobDiagnostics(): Promise<AccountMailJobDiagnostics> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/operations/account-mail-jobs'))
}

export function getAccountMailDeliveries(accountId: string): Promise<AccountMailDelivery[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts/{accountId}/mail-deliveries', {
    params: { path: { accountId } },
  }))
}

export function getReconciliationRequiredMailDeliveries(limit = 50): Promise<AccountMailDelivery[]> {
  return requestWithRefresh(() => javaApi.GET(
    '/api/v1/admin/operations/account-mail-jobs/reconciliation-required',
    { params: { query: { limit } } },
  ))
}

export function reconcileAccountMailDelivery(
  accountId: string,
  deliveryId: string,
  body: MailDeliveryReconciliationRequest,
): Promise<MailDeliveryReconciliationResult> {
  return requestWithRefresh(() => javaApi.POST(
    '/api/v1/admin/accounts/{accountId}/mail-deliveries/{deliveryId}/reconciliation',
    {
      params: { path: { accountId, deliveryId } },
      body,
    },
  ))
}

export function getAccountQuota(accountId: string): Promise<QuotaSummary> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/accounts/{accountId}/quota', {
    params: { path: { accountId } },
  }))
}

export function appendQuotaAdjustment(
  accountId: string,
  body: QuotaAdjustmentRequest,
): Promise<QuotaAdjustment> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/accounts/{accountId}/quota-adjustments', {
    params: { path: { accountId } },
    body,
  }))
}

export function getQuotaPlanRevisions(): Promise<QuotaPlanRevision[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/quota-governance/plans'))
}

export function createQuotaPlanRevision(
  planCode: string,
  body: CreateQuotaPlanRevisionRequest,
): Promise<QuotaPlanRevision> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/plans/{planCode}/revisions', {
    params: { path: { planCode } },
    body,
  }))
}

export function transitionQuotaPlanRevision(
  revisionId: string,
  action: 'validate' | 'activate' | 'retire' | 'reactivate',
  reason: string,
): Promise<QuotaPlanRevision> {
  const request = { params: { path: { revisionId } }, body: { reason } }
  if (action === 'validate') {
    return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/revisions/{revisionId}/validate', request))
  }
  if (action === 'activate') {
    return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/revisions/{revisionId}/activate', request))
  }
  if (action === 'retire') {
    return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/revisions/{revisionId}/retire', request))
  }
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/revisions/{revisionId}/reactivate', request))
}

export function getQuotaAssignments(accountId: string): Promise<QuotaAssignment[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/quota-governance/accounts/{accountId}/assignments', {
    params: { path: { accountId } },
  }))
}

export function createQuotaAssignment(
  accountId: string,
  body: CreateQuotaAssignmentRequest,
): Promise<QuotaAssignment> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/accounts/{accountId}/assignments', {
    params: { path: { accountId } },
    body,
  }))
}

export function scheduleQuotaMigration(
  accountId: string,
  body: ScheduleQuotaMigrationRequest,
): Promise<QuotaAssignment> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/quota-governance/accounts/{accountId}/migrations', {
    params: { path: { accountId } },
    body,
  }))
}

export function getGenerationGovernanceWorkspace(): Promise<GenerationGovernanceWorkspace> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/generation-governance/workspace'))
}

export function getGenerationAttemptDiagnostics(limit = 50): Promise<GenerationAttemptDiagnostics[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/generation-governance/attempts', {
    params: { query: { limit } },
  }))
}

export function createModelProfileRevision(
  profileCode: string,
  body: CreateModelProfileRequest,
): Promise<ModelProfileRevision> {
  return requestWithRefresh(() => javaApi.POST(
    '/api/v1/admin/generation-governance/model-profiles/{profileCode}/revisions',
    { params: { path: { profileCode } }, body },
  ))
}

export function transitionModelProfileRevision(
  revisionId: string,
  action: 'validate' | 'activate' | 'retire' | 'reactivate',
  reason: string,
): Promise<ModelProfileRevision> {
  const request = { params: { path: { revisionId } }, body: { reason } }
  if (action === 'validate') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/model-profile-revisions/{revisionId}/validate', request))
  if (action === 'activate') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/model-profile-revisions/{revisionId}/activate', request))
  if (action === 'retire') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/model-profile-revisions/{revisionId}/retire', request))
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/model-profile-revisions/{revisionId}/reactivate', request))
}

export function createGenerationPolicyRelease(
  policyCode: string,
  body: CreateGenerationPolicyRequest,
): Promise<GenerationPolicyRelease> {
  return requestWithRefresh(() => javaApi.POST(
    '/api/v1/admin/generation-governance/generation-policies/{policyCode}/releases',
    { params: { path: { policyCode } }, body },
  ))
}

export function transitionGenerationPolicyRelease(
  releaseId: string,
  action: 'validate' | 'activate' | 'retire' | 'reactivate',
  reason: string,
): Promise<GenerationPolicyRelease> {
  const request = { params: { path: { releaseId } }, body: { reason } }
  if (action === 'validate') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/generation-policy-releases/{releaseId}/validate', request))
  if (action === 'activate') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/generation-policy-releases/{releaseId}/activate', request))
  if (action === 'retire') return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/generation-policy-releases/{releaseId}/retire', request))
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/generation-governance/generation-policy-releases/{releaseId}/reactivate', request))
}

export function getReferenceDataRevisions(): Promise<ConfigurationRevision[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/reference-data/revisions'))
}

export function getReferenceDataRevision(kind: string, id: string): Promise<ConfigurationRevisionDetail> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/reference-data/revisions/{kind}/{id}', {
    params: { path: { kind, id } },
  }))
}

export function transitionConfiguration(
  kind: string,
  id: string,
  action: 'validate' | 'activate' | 'retire',
): Promise<ConfigurationRevision> {
  if (action === 'validate') {
    return requestWithRefresh(() => javaApi.POST('/api/v1/admin/reference-data/revisions/{kind}/{id}/validate', {
      params: { path: { kind, id } },
    }))
  }
  if (action === 'activate') {
    return requestWithRefresh(() => javaApi.POST('/api/v1/admin/reference-data/revisions/{kind}/{id}/activate', {
      params: { path: { kind, id } },
    }))
  }
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/reference-data/revisions/{kind}/{id}/retire', {
    params: { path: { kind, id } },
  }))
}

export function getWorldGovernance(
  reviewStatus?: string,
  blocked?: boolean,
): Promise<GovernanceRevision[]> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/world-governance/revisions', {
    params: { query: { reviewStatus, blocked } },
  }))
}

export function getWorldGovernanceDetail(revisionId: string): Promise<GovernanceRevision> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/world-governance/revisions/{revisionId}', {
    params: { path: { revisionId } },
  }))
}

export function decideWorldPublicationReview(
  reviewId: string,
  decision: 'approved' | 'rejected',
  body: WorldReviewDecisionRequest,
): Promise<GovernanceRevision> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/world-governance/reviews/{reviewId}/{decision}', {
    params: { path: { reviewId, decision } },
    body,
  }))
}

export function changeWorldSafetyBlock(
  revisionId: string,
  action: 'block' | 'clear',
  body: WorldSafetyActionRequest,
): Promise<GovernanceRevision> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/world-governance/revisions/{revisionId}/safety/{action}', {
    params: { path: { revisionId, action } },
    body,
  }))
}

export function getTestConsoleStatus(): Promise<TestConsoleStatus> {
  return requestWithRefresh(() => javaApi.GET('/api/v1/admin/test-console'))
}

export function activateTestScenario(
  code: string,
  body: ActivateScenarioRequest,
): Promise<TestScenarioActivation> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/test-console/scenarios/{code}', {
    params: { path: { code } },
    body,
  }))
}

export function deactivateTestScenario(code: string, scope: string): Promise<Record<string, boolean>> {
  return requestWithRefresh(() => javaApi.DELETE('/api/v1/admin/test-console/scenarios/{code}', {
    params: { path: { code }, query: { scope } },
  }))
}

export function applyTestFixture(code: string): Promise<FixtureResult> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/test-console/fixtures/{code}', {
    params: { path: { code } },
  }))
}

export function configureEphemeralProvider(
  body: ConfigureEphemeralProviderRequest,
): Promise<EphemeralModelProfile> {
  return requestWithRefresh(() => javaApi.PUT('/api/v1/admin/test-console/ephemeral-provider', { body }))
}

export function disableEphemeralProvider(
  query: DisableEphemeralProviderRequest,
): Promise<Record<string, boolean>> {
  return requestWithRefresh(() => javaApi.DELETE('/api/v1/admin/test-console/ephemeral-provider', {
    params: { query },
  }))
}

export function probeEphemeralProvider(scope: string): Promise<EphemeralProviderProbe> {
  return requestWithRefresh(() => javaApi.POST('/api/v1/admin/test-console/ephemeral-provider/probe', {
    params: { query: { scope } },
  }))
}
