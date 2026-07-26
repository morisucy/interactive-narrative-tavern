import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from '@tanstack/react-query'
import {
  assignAccountRole,
  getAccounts,
  getAdventures,
  getAdventure,
  getAdventureAttempts,
  getAdventureTurns,
  revokeAccountRole,
  disableAccount,
  restoreAccount,
  getAccountSessions,
  revokeAccountSession,
  getAccountVerificationDeliveries,
  resendAccountVerification,
  getAccessCatalog,
  createRole,
  updateRole,
  getAccountFeatures,
  assignAccountFeature,
  cancelAdventureAttempt,
  type CreateRoleRequest,
  type UpdateRoleRequest,
  activateTestScenario,
  configureEphemeralProvider,
  deactivateTestScenario,
  disableEphemeralProvider,
  applyTestFixture,
  getReferenceDataRevision,
  getReferenceDataRevisions,
  getTestConsoleStatus,
  probeEphemeralProvider,
  transitionConfiguration,
  type ActivateScenarioRequest,
  type ConfigureEphemeralProviderRequest,
  type DisableEphemeralProviderRequest,
  appendQuotaAdjustment,
  getAccountQuota,
  type QuotaAdjustmentRequest,
  getWorldGovernance,
  getWorldGovernanceDetail,
  decideWorldPublicationReview,
  changeWorldSafetyBlock,
  type WorldReviewDecisionRequest,
  type WorldSafetyActionRequest,
  getAuditLogs,
  getAccountMailDeliveries,
  getAccountMailJobDiagnostics,
  getReconciliationRequiredMailDeliveries,
  reconcileAccountMailDelivery,
  type MailDeliveryReconciliationRequest,
  type AuditLogFilters,
  getQuotaPlanRevisions,
  createQuotaPlanRevision,
  transitionQuotaPlanRevision,
  getQuotaAssignments,
  createQuotaAssignment,
  scheduleQuotaMigration,
  type CreateQuotaPlanRevisionRequest,
  type CreateQuotaAssignmentRequest,
  type ScheduleQuotaMigrationRequest,
  getGenerationGovernanceWorkspace,
  getGenerationAttemptDiagnostics,
  createModelProfileRevision,
  transitionModelProfileRevision,
  createGenerationPolicyRelease,
  transitionGenerationPolicyRelease,
  type CreateModelProfileRequest,
  type CreateGenerationPolicyRequest,
  type AccountMailDelivery,
  type VerificationDeliveryPayload,
} from './api'

export const adminQueryKeys = {
  accounts: ['admin', 'accounts'] as const,
  adventures: ['admin', 'adventures'] as const,
  referenceData: ['admin', 'reference-data'] as const,
  testConsole: ['admin', 'test-console'] as const,
  quota: ['admin', 'quota'] as const,
  quotaGovernance: ['admin', 'quota-governance'] as const,
  generationGovernance: ['admin', 'generation-governance'] as const,
  worldGovernance: ['admin', 'world-governance'] as const,
  auditLogs: ['admin', 'audit-logs'] as const,
  operations: ['admin', 'operations'] as const,
  access: ['admin', 'access'] as const,
  features: ['admin', 'features'] as const,
}

export function generationGovernanceWorkspaceQueryOptions() {
  return queryOptions({
    queryKey: [...adminQueryKeys.generationGovernance, 'workspace'],
    queryFn: getGenerationGovernanceWorkspace,
  })
}

export function accountMailJobDiagnosticsQueryOptions() {
  return queryOptions({
    queryKey: [...adminQueryKeys.operations, 'account-mail-jobs'],
    queryFn: getAccountMailJobDiagnostics,
    refetchInterval: 8_000,
  })
}

export function useAccountMailJobDiagnosticsQuery() {
  return useQuery(accountMailJobDiagnosticsQueryOptions())
}

export function accountMailDeliveriesQueryOptions(accountId: string) {
  return queryOptions({
    queryKey: [...adminQueryKeys.accounts, 'mail-deliveries', accountId],
    queryFn: () => getAccountMailDeliveries(accountId),
    enabled: Boolean(accountId),
    refetchInterval: query => accountMailDeliveriesRefetchInterval(query.state.data),
  })
}

export function accountMailDeliveriesRefetchInterval(
  deliveries: AccountMailDelivery[] | undefined,
): number | false {
  return deliveries?.some(delivery =>
    delivery.status === 'PENDING'
    || delivery.jobStatus === 'READY'
    || delivery.jobStatus === 'RUNNING',
  ) ? 2_000 : false
}

export function accountMailReconciliationRequiredQueryOptions(limit = 50) {
  return queryOptions({
    queryKey: [
      ...adminQueryKeys.operations,
      'account-mail-jobs',
      'reconciliation-required',
      limit,
    ],
    queryFn: () => getReconciliationRequiredMailDeliveries(limit),
    refetchInterval: 8_000,
  })
}

export function useAccountMailDeliveriesQuery(accountId: string) {
  return useQuery(accountMailDeliveriesQueryOptions(accountId))
}

export function useReconciliationRequiredMailDeliveriesQuery(limit = 50) {
  return useQuery(accountMailReconciliationRequiredQueryOptions(limit))
}

export function invalidateAccountMailReconciliationStateQueries(
  queryClient: QueryClient,
  accountId: string,
) {
  return Promise.all([
    invalidateAccountMailDeliveries(queryClient, accountId),
    queryClient.invalidateQueries({
      queryKey: [...adminQueryKeys.operations, 'account-mail-jobs'],
      exact: true,
    }),
    queryClient.invalidateQueries({
      queryKey: [
        ...adminQueryKeys.operations,
        'account-mail-jobs',
        'reconciliation-required',
      ],
    }),
  ])
}

export function invalidateAccountMailReconciliationQueries(
  queryClient: QueryClient,
  accountId: string,
) {
  return Promise.all([
    invalidateAccountMailReconciliationStateQueries(queryClient, accountId),
    queryClient.invalidateQueries({ queryKey: adminQueryKeys.auditLogs }),
  ])
}

type ReconcileAccountMailDeliveryVariables = {
  accountId: string
  deliveryId: string
  body: MailDeliveryReconciliationRequest
}

export function reconcileAccountMailDeliveryMutationOptions(queryClient: QueryClient) {
  return {
    mutationFn: ({ accountId, deliveryId, body }: ReconcileAccountMailDeliveryVariables) =>
      reconcileAccountMailDelivery(accountId, deliveryId, body),
    onSuccess: (_result: unknown, variables: ReconcileAccountMailDeliveryVariables) =>
      invalidateAccountMailReconciliationQueries(queryClient, variables.accountId),
    onError: (_error: unknown, variables: ReconcileAccountMailDeliveryVariables) =>
      invalidateAccountMailReconciliationStateQueries(queryClient, variables.accountId),
  }
}

export function useReconcileAccountMailDeliveryMutation() {
  const queryClient = useQueryClient()
  return useMutation(reconcileAccountMailDeliveryMutationOptions(queryClient))
}

export function generationAttemptDiagnosticsQueryOptions(limit = 50, enabled = true) {
  return queryOptions({
    queryKey: [...adminQueryKeys.generationGovernance, 'attempts', limit],
    queryFn: () => getGenerationAttemptDiagnostics(limit),
    enabled,
  })
}

export function invalidateGenerationGovernanceQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.generationGovernance })
}

export function useGenerationGovernanceWorkspaceQuery() {
  return useQuery(generationGovernanceWorkspaceQueryOptions())
}

export function useGenerationAttemptDiagnosticsQuery(limit = 50, enabled = true) {
  return useQuery(generationAttemptDiagnosticsQueryOptions(limit, enabled))
}

export function useCreateModelProfileRevisionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ profileCode, body }: { profileCode: string; body: CreateModelProfileRequest }) =>
      createModelProfileRevision(profileCode, body),
    onSuccess: () => invalidateGenerationGovernanceQueries(queryClient),
  })
}

export function useTransitionModelProfileRevisionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ revisionId, action, reason }: {
      revisionId: string
      action: 'validate' | 'activate' | 'retire' | 'reactivate'
      reason: string
    }) => transitionModelProfileRevision(revisionId, action, reason),
    onSuccess: () => invalidateGenerationGovernanceQueries(queryClient),
  })
}

export function useCreateGenerationPolicyReleaseMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ policyCode, body }: { policyCode: string; body: CreateGenerationPolicyRequest }) =>
      createGenerationPolicyRelease(policyCode, body),
    onSuccess: () => invalidateGenerationGovernanceQueries(queryClient),
  })
}

export function useTransitionGenerationPolicyReleaseMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ releaseId, action, reason }: {
      releaseId: string
      action: 'validate' | 'activate' | 'retire' | 'reactivate'
      reason: string
    }) => transitionGenerationPolicyRelease(releaseId, action, reason),
    onSuccess: () => invalidateGenerationGovernanceQueries(queryClient),
  })
}

export function quotaPlanRevisionsQueryOptions() {
  return queryOptions({
    queryKey: [...adminQueryKeys.quotaGovernance, 'plans'],
    queryFn: getQuotaPlanRevisions,
  })
}

export function quotaAssignmentsQueryOptions(accountId: string) {
  return queryOptions({
    queryKey: [...adminQueryKeys.quotaGovernance, 'assignments', accountId],
    queryFn: () => getQuotaAssignments(accountId),
    enabled: Boolean(accountId),
  })
}

export function invalidateQuotaGovernanceQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.quotaGovernance })
}

export function useQuotaPlanRevisionsQuery() {
  return useQuery(quotaPlanRevisionsQueryOptions())
}

export function useQuotaAssignmentsQuery(accountId: string, enabled = true) {
  return useQuery({ ...quotaAssignmentsQueryOptions(accountId), enabled: enabled && Boolean(accountId) })
}

export function useCreateQuotaPlanRevisionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ planCode, body }: { planCode: string; body: CreateQuotaPlanRevisionRequest }) =>
      createQuotaPlanRevision(planCode, body),
    onSuccess: () => invalidateQuotaGovernanceQueries(queryClient),
  })
}

export function useTransitionQuotaPlanRevisionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ revisionId, action, reason }: {
      revisionId: string
      action: 'validate' | 'activate' | 'retire' | 'reactivate'
      reason: string
    }) => transitionQuotaPlanRevision(revisionId, action, reason),
    onSuccess: () => invalidateQuotaGovernanceQueries(queryClient),
  })
}

export function useCreateQuotaAssignmentMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, body }: { accountId: string; body: CreateQuotaAssignmentRequest }) =>
      createQuotaAssignment(accountId, body),
    onSuccess: () => invalidateQuotaGovernanceQueries(queryClient),
  })
}

export function useScheduleQuotaMigrationMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, body }: { accountId: string; body: ScheduleQuotaMigrationRequest }) =>
      scheduleQuotaMigration(accountId, body),
    onSuccess: () => invalidateQuotaGovernanceQueries(queryClient),
  })
}

export function useAuditLogsQuery(filters: AuditLogFilters) {
  return useQuery({
    queryKey: [
      ...adminQueryKeys.auditLogs,
      filters.actor ?? '',
      filters.action ?? '',
      filters.target ?? '',
      filters.from ?? '',
      filters.to ?? '',
      filters.page ?? 1,
      filters.limit ?? 20,
    ],
    queryFn: () => getAuditLogs(filters),
  })
}

export function useWorldGovernanceQuery(reviewStatus?: string, blocked?: boolean) {
  return useQuery({
    queryKey: [...adminQueryKeys.worldGovernance, reviewStatus ?? '', blocked ?? 'all'],
    queryFn: () => getWorldGovernance(reviewStatus, blocked),
  })
}

export function useWorldGovernanceDetailQuery(revisionId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.worldGovernance, 'detail', revisionId],
    queryFn: () => getWorldGovernanceDetail(revisionId),
    enabled: Boolean(revisionId),
  })
}

export function useWorldReviewDecisionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ reviewId, decision, body }: {
      reviewId: string
      decision: 'approved' | 'rejected'
      body: WorldReviewDecisionRequest
    }) => decideWorldPublicationReview(reviewId, decision, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.worldGovernance }),
  })
}

export function useWorldSafetyMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ revisionId, action, body }: {
      revisionId: string
      action: 'block' | 'clear'
      body: WorldSafetyActionRequest
    }) => changeWorldSafetyBlock(revisionId, action, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.worldGovernance }),
  })
}

export function referenceDataDetailQueryOptions(kind: string, id: string) {
  return queryOptions({
    queryKey: [...adminQueryKeys.referenceData, 'detail', kind, id],
    queryFn: () => getReferenceDataRevision(kind, id),
    enabled: Boolean(kind && id),
  })
}

export function referenceDataQueryOptions() {
  return queryOptions({
    queryKey: adminQueryKeys.referenceData,
    queryFn: getReferenceDataRevisions,
  })
}

export function testConsoleQueryOptions() {
  return queryOptions({
    queryKey: adminQueryKeys.testConsole,
    queryFn: getTestConsoleStatus,
    refetchInterval: 15_000,
  })
}

export function accountsQueryOptions(page = 1, limit = 20) {
  return queryOptions({
    queryKey: [...adminQueryKeys.accounts, page, limit],
    queryFn: () => getAccounts(page, limit),
  })
}

export function adventuresQueryOptions(page = 1, limit = 20) {
  return queryOptions({
    queryKey: [...adminQueryKeys.adventures, page, limit],
    queryFn: () => getAdventures(page, limit),
  })
}

export function adventureQueryOptions(adventureId: string) {
  return queryOptions({
    queryKey: [...adminQueryKeys.adventures, 'detail', adventureId],
    queryFn: () => getAdventure(adventureId),
    enabled: Boolean(adventureId),
  })
}

export function invalidateAccountQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.accounts })
}

export function accountVerificationDeliveriesQueryOptions(accountId: string) {
  return queryOptions({
    queryKey: [...adminQueryKeys.accounts, 'verification-deliveries', accountId],
    queryFn: () => getAccountVerificationDeliveries(accountId),
    enabled: Boolean(accountId),
    refetchInterval: query => accountVerificationDeliveriesRefetchInterval(query.state.data),
  })
}

export function accountVerificationDeliveriesRefetchInterval(
  deliveries: VerificationDeliveryPayload[] | undefined,
): number | false {
  return deliveries?.some(delivery => delivery.status === 'PENDING') ? 2_000 : false
}

export function invalidateAccountVerificationDeliveries(queryClient: QueryClient, accountId: string) {
  return queryClient.invalidateQueries({
    queryKey: [...adminQueryKeys.accounts, 'verification-deliveries', accountId],
  })
}

export function invalidateAccountMailDeliveries(queryClient: QueryClient, accountId: string) {
  return queryClient.invalidateQueries({
    queryKey: [...adminQueryKeys.accounts, 'mail-deliveries', accountId],
    exact: true,
  })
}

export function useAccountsQuery(page = 1, limit = 20) {
  return useQuery(accountsQueryOptions(page, limit))
}

export function useAdventuresQuery(page = 1, limit = 20) {
  return useQuery(adventuresQueryOptions(page, limit))
}

export function useAdventureQuery(adventureId: string) {
  return useQuery(adventureQueryOptions(adventureId))
}

export function useAccessCatalogQuery() {
  return useQuery({
    queryKey: adminQueryKeys.access,
    queryFn: getAccessCatalog,
  })
}

export function useCreateRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (body: CreateRoleRequest) => createRole(body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.access }),
  })
}

export function useUpdateRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ roleCode, body }: { roleCode: string; body: UpdateRoleRequest }) => updateRole(roleCode, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: adminQueryKeys.access }),
  })
}

export function useAccountFeaturesQuery(accountId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.features, accountId],
    queryFn: () => getAccountFeatures(accountId),
    enabled: Boolean(accountId),
  })
}

export function useAssignAccountFeatureMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, featureCode, enabled, reason }: {
      accountId: string
      featureCode: string
      enabled: boolean
      reason: string
    }) => assignAccountFeature(accountId, featureCode, enabled, reason),
    onSuccess: (_result, variables) => queryClient.invalidateQueries({
      queryKey: [...adminQueryKeys.features, variables.accountId],
    }),
  })
}

export function useAdventureAttemptsQuery(adventureId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.adventures, 'attempts', adventureId],
    queryFn: () => getAdventureAttempts(adventureId),
    enabled: Boolean(adventureId),
  })
}

export function useAdventureTurnsQuery(adventureId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.adventures, 'turns', adventureId],
    queryFn: () => getAdventureTurns(adventureId),
    enabled: Boolean(adventureId),
  })
}

export function useCancelAdventureAttemptMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ adventureId, commandId, reason }: {
      adventureId: string
      commandId: string
      reason: string
    }) => cancelAdventureAttempt(adventureId, commandId, reason),
    onSuccess: (_result, variables) => queryClient.invalidateQueries({
      queryKey: [...adminQueryKeys.adventures, 'attempts', variables.adventureId],
    }),
  })
}

export function useAccountQuotaQuery(accountId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.quota, accountId],
    queryFn: () => getAccountQuota(accountId),
    enabled: Boolean(accountId),
  })
}

export function useAppendQuotaAdjustmentMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, body }: { accountId: string; body: QuotaAdjustmentRequest }) =>
      appendQuotaAdjustment(accountId, body),
    onSuccess: (_adjustment, variables) => queryClient.invalidateQueries({
      queryKey: [...adminQueryKeys.quota, variables.accountId],
    }),
  })
}

export function useReferenceDataQuery() {
  return useQuery(referenceDataQueryOptions())
}

export function useReferenceDataDetailQuery(kind: string, id: string) {
  return useQuery(referenceDataDetailQueryOptions(kind, id))
}

export function useTestConsoleQuery() {
  return useQuery(testConsoleQueryOptions())
}

export function invalidateTestConsoleQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.testConsole })
}

export function invalidateReferenceDataQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.referenceData })
}

export function useActivateTestScenarioMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ code, body }: { code: string; body: ActivateScenarioRequest }) =>
      activateTestScenario(code, body),
    onSuccess: () => invalidateTestConsoleQueries(queryClient),
  })
}

export function useApplyTestFixtureMutation() {
  return useMutation({ mutationFn: (code: string) => applyTestFixture(code) })
}

export function useDeactivateTestScenarioMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ code, scope }: { code: string; scope: string }) =>
      deactivateTestScenario(code, scope),
    onSuccess: () => invalidateTestConsoleQueries(queryClient),
  })
}

export function useConfigureEphemeralProviderMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    gcTime: 0,
    mutationFn: (body: ConfigureEphemeralProviderRequest) => configureEphemeralProvider(body),
    onSuccess: () => invalidateTestConsoleQueries(queryClient),
  })
}

export function useDisableEphemeralProviderMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (request: DisableEphemeralProviderRequest) => disableEphemeralProvider(request),
    onSuccess: () => invalidateTestConsoleQueries(queryClient),
  })
}

export function useProbeEphemeralProviderMutation() {
  return useMutation({ mutationFn: (scope: string) => probeEphemeralProvider(scope) })
}

export function useTransitionConfigurationMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ kind, id, action }: {
      kind: string
      id: string
      action: 'validate' | 'activate' | 'retire'
    }) => transitionConfiguration(kind, id, action),
    onSuccess: () => invalidateReferenceDataQueries(queryClient),
  })
}

export function useAssignAccountRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, roleCode, reason }: { accountId: string; roleCode: string; reason: string }) =>
      assignAccountRole(accountId, roleCode, reason),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useRevokeAccountRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, roleCode, reason }: { accountId: string; roleCode: string; reason: string }) =>
      revokeAccountRole(accountId, roleCode, reason),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useDisableAccountMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, reason }: { accountId: string; reason: string }) =>
      disableAccount(accountId, reason),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useRestoreAccountMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, reason }: { accountId: string; reason: string }) =>
      restoreAccount(accountId, reason),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useAccountSessionsQuery(accountId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.accounts, 'sessions', accountId],
    queryFn: () => getAccountSessions(accountId),
    enabled: Boolean(accountId),
  })
}

export function useAccountVerificationDeliveriesQuery(accountId: string) {
  return useQuery(accountVerificationDeliveriesQueryOptions(accountId))
}

export function useResendAccountVerificationMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, reason }: { accountId: string; reason: string }) =>
      resendAccountVerification(accountId, reason),
    onSuccess: (_result, variables) => Promise.all([
      invalidateAccountVerificationDeliveries(queryClient, variables.accountId),
      invalidateAccountMailDeliveries(queryClient, variables.accountId),
    ]),
  })
}

export function useRevokeSessionMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, sessionId, reason }: { accountId: string; sessionId: string; reason: string }) =>
      revokeAccountSession(accountId, sessionId, reason),
    onSuccess: (_result, variables) => queryClient.invalidateQueries({
      queryKey: [...adminQueryKeys.accounts, 'sessions', variables.accountId],
    }),
  })
}
