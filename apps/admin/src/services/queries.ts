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
  getAdventureAttempts,
  revokeAccountRole,
  disableAccount,
  restoreAccount,
  getAccountSessions,
  revokeAccountSession,
  getAccessCatalog,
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
  type AuditLogFilters,
} from './api'

export const adminQueryKeys = {
  accounts: ['admin', 'accounts'] as const,
  adventures: ['admin', 'adventures'] as const,
  referenceData: ['admin', 'reference-data'] as const,
  testConsole: ['admin', 'test-console'] as const,
  quota: ['admin', 'quota'] as const,
  worldGovernance: ['admin', 'world-governance'] as const,
  auditLogs: ['admin', 'audit-logs'] as const,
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

export function invalidateAccountQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.accounts })
}

export function useAccountsQuery(page = 1, limit = 20) {
  return useQuery(accountsQueryOptions(page, limit))
}

export function useAdventuresQuery(page = 1, limit = 20) {
  return useQuery(adventuresQueryOptions(page, limit))
}

export function useAccessCatalogQuery() {
  return useQuery({
    queryKey: ['admin', 'access-catalog'] as const,
    queryFn: getAccessCatalog,
  })
}

export function useAdventureAttemptsQuery(adventureId: string) {
  return useQuery({
    queryKey: [...adminQueryKeys.adventures, 'attempts', adventureId],
    queryFn: () => getAdventureAttempts(adventureId),
    enabled: Boolean(adventureId),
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
    mutationFn: (scope: string) => disableEphemeralProvider(scope),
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
    mutationFn: ({ accountId, roleCode }: { accountId: string; roleCode: string }) =>
      assignAccountRole(accountId, roleCode),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useRevokeAccountRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, roleCode }: { accountId: string; roleCode: string }) =>
      revokeAccountRole(accountId, roleCode),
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
