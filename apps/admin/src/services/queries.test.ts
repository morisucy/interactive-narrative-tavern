import { QueryClient } from '@tanstack/react-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getAccountMailDeliveries,
  getAccounts,
  getAccountMailJobDiagnostics,
  getReconciliationRequiredMailDeliveries,
  getAccountVerificationDeliveries,
  getGenerationGovernanceWorkspace,
  getQuotaPlanRevisions,
  getTestConsoleStatus,
} from './api'
import {
  accountMailDeliveriesRefetchInterval,
  accountMailDeliveriesQueryOptions,
  accountMailReconciliationRequiredQueryOptions,
  accountVerificationDeliveriesQueryOptions,
  accountVerificationDeliveriesRefetchInterval,
  accountsQueryOptions,
  accountMailJobDiagnosticsQueryOptions,
  adminQueryKeys,
  invalidateAccountMailDeliveries,
  invalidateAccountMailReconciliationQueries,
  invalidateAccountMailReconciliationStateQueries,
  invalidateAccountVerificationDeliveries,
  invalidateAccountQueries,
  invalidateTestConsoleQueries,
  invalidateQuotaGovernanceQueries,
  generationGovernanceWorkspaceQueryOptions,
  invalidateGenerationGovernanceQueries,
  quotaPlanRevisionsQueryOptions,
  reconcileAccountMailDeliveryMutationOptions,
  testConsoleQueryOptions,
} from './queries'

vi.mock('./api', () => ({
  assignAccountRole: vi.fn(),
  assignAccountFeature: vi.fn(),
  cancelAdventureAttempt: vi.fn(),
  createRole: vi.fn(),
  applyTestFixture: vi.fn(),
  getAccountMailDeliveries: vi.fn(),
  getAccounts: vi.fn(),
  getAccountMailJobDiagnostics: vi.fn(),
  getReconciliationRequiredMailDeliveries: vi.fn(),
  getAdventure: vi.fn(),
  getAdventures: vi.fn(),
  getAccessCatalog: vi.fn(),
  getAccountFeatures: vi.fn(),
  getAccountSessions: vi.fn(),
  getAccountVerificationDeliveries: vi.fn(),
  getAdventureAttempts: vi.fn(),
  getAdventureTurns: vi.fn(),
  getReferenceDataRevisions: vi.fn(),
  getReferenceDataRevision: vi.fn(),
  getTestConsoleStatus: vi.fn(),
  activateTestScenario: vi.fn(),
  configureEphemeralProvider: vi.fn(),
  deactivateTestScenario: vi.fn(),
  disableEphemeralProvider: vi.fn(),
  probeEphemeralProvider: vi.fn(),
  revokeAccountRole: vi.fn(),
  revokeAccountSession: vi.fn(),
  disableAccount: vi.fn(),
  restoreAccount: vi.fn(),
  resendAccountVerification: vi.fn(),
  updateRole: vi.fn(),
  transitionConfiguration: vi.fn(),
  getQuotaPlanRevisions: vi.fn(),
  getQuotaAssignments: vi.fn(),
  createQuotaPlanRevision: vi.fn(),
  transitionQuotaPlanRevision: vi.fn(),
  createQuotaAssignment: vi.fn(),
  scheduleQuotaMigration: vi.fn(),
  getGenerationGovernanceWorkspace: vi.fn(),
  getGenerationAttemptDiagnostics: vi.fn(),
  createModelProfileRevision: vi.fn(),
  transitionModelProfileRevision: vi.fn(),
  createGenerationPolicyRelease: vi.fn(),
  transitionGenerationPolicyRelease: vi.fn(),
  reconcileAccountMailDelivery: vi.fn(),
}))

describe('admin queries', () => {
  let queryClient: QueryClient

  beforeEach(() => {
    queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    vi.clearAllMocks()
  })

  it('keeps account API failures in the query error state', async () => {
    vi.mocked(getAccounts).mockRejectedValue(new Error('account service unavailable'))

    await expect(queryClient.fetchQuery(accountsQueryOptions())).rejects.toThrow('account service unavailable')
    expect(queryClient.getQueryState([...adminQueryKeys.accounts, 1, 20])?.status).toBe('error')
  })

  it('polls the isolated operations summary every eight seconds', async () => {
    vi.mocked(getAccountMailJobDiagnostics).mockResolvedValue({
      observedAt: '2026-07-25T02:00:00Z',
      runtimeRole: 'API',
      totalCount: 1,
    })

    const options = accountMailJobDiagnosticsQueryOptions()
    await queryClient.fetchQuery(options)
    const accountKey = [...adminQueryKeys.accounts, 1, 20] as const
    queryClient.setQueryData(accountKey, { items: [] })

    expect(options.queryKey).toEqual([...adminQueryKeys.operations, 'account-mail-jobs'])
    expect(options.refetchInterval).toBe(8_000)
    expect(queryClient.getQueryData(options.queryKey)).toMatchObject({
      runtimeRole: 'API',
      totalCount: 1,
    })
    expect(queryClient.getQueryData(accountKey)).toEqual({ items: [] })
  })

  it('keeps mail deliveries scoped to the selected account', async () => {
    vi.mocked(getAccountMailDeliveries).mockResolvedValue([])

    const options = accountMailDeliveriesQueryOptions('account-1')
    await queryClient.fetchQuery(options)

    expect(options.queryKey).toEqual([
      ...adminQueryKeys.accounts,
      'mail-deliveries',
      'account-1',
    ])
    expect(options.enabled).toBe(true)
    expect(getAccountMailDeliveries).toHaveBeenCalledWith('account-1')
  })

  it('polls account mail only while a delivery or Job is still active', () => {
    expect(accountMailDeliveriesRefetchInterval([
      { deliveryId: 'delivery-pending', status: 'PENDING', jobStatus: 'COMPLETED' },
    ])).toBe(2_000)
    expect(accountMailDeliveriesRefetchInterval([
      { deliveryId: 'delivery-ready', status: 'SENT', jobStatus: 'READY' },
    ])).toBe(2_000)
    expect(accountMailDeliveriesRefetchInterval([
      { deliveryId: 'delivery-running', status: 'SENT', jobStatus: 'RUNNING' },
    ])).toBe(2_000)
    expect(accountMailDeliveriesRefetchInterval([
      { deliveryId: 'delivery-sent', status: 'SENT', jobStatus: 'COMPLETED' },
      { deliveryId: 'delivery-failed', status: 'PERMANENT_FAILED', jobStatus: 'DEAD_LETTER' },
    ])).toBe(false)
    expect(accountMailDeliveriesRefetchInterval(undefined)).toBe(false)
  })

  it('uses the limit in the read-only pending reconciliation query key', async () => {
    vi.mocked(getReconciliationRequiredMailDeliveries).mockResolvedValue([])

    const options = accountMailReconciliationRequiredQueryOptions(25)
    await queryClient.fetchQuery(options)

    expect(options.queryKey).toEqual([
      ...adminQueryKeys.operations,
      'account-mail-jobs',
      'reconciliation-required',
      25,
    ])
    expect(getReconciliationRequiredMailDeliveries).toHaveBeenCalledWith(25)
  })

  it('invalidates only the reconciliation projections affected by a decision', async () => {
    const selectedMailKey = [
      ...adminQueryKeys.accounts,
      'mail-deliveries',
      'account-1',
    ] as const
    const otherMailKey = [
      ...adminQueryKeys.accounts,
      'mail-deliveries',
      'account-2',
    ] as const
    const operationsSummaryKey = [...adminQueryKeys.operations, 'account-mail-jobs'] as const
    const pendingKey = [
      ...operationsSummaryKey,
      'reconciliation-required',
      50,
    ] as const
    const auditKey = [...adminQueryKeys.auditLogs, '', '', '', '', '', 1, 20] as const
    const adventureKey = [...adminQueryKeys.adventures, 1, 20] as const

    queryClient.setQueryData(selectedMailKey, [])
    queryClient.setQueryData(otherMailKey, [])
    queryClient.setQueryData(operationsSummaryKey, {})
    queryClient.setQueryData(pendingKey, [])
    queryClient.setQueryData(auditKey, { items: [] })
    queryClient.setQueryData(adventureKey, { items: [] })

    await invalidateAccountMailReconciliationQueries(queryClient, 'account-1')

    expect(queryClient.getQueryState(selectedMailKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(otherMailKey)?.isInvalidated).toBe(false)
    expect(queryClient.getQueryState(operationsSummaryKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(pendingKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(auditKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(adventureKey)?.isInvalidated).toBe(false)
  })

  it('refreshes reconciliation state after a failed decision without refreshing audit logs', async () => {
    const selectedMailKey = [
      ...adminQueryKeys.accounts,
      'mail-deliveries',
      'account-1',
    ] as const
    const operationsSummaryKey = [...adminQueryKeys.operations, 'account-mail-jobs'] as const
    const pendingKey = [
      ...operationsSummaryKey,
      'reconciliation-required',
      50,
    ] as const
    const auditKey = [...adminQueryKeys.auditLogs, '', '', '', '', '', 1, 20] as const

    queryClient.setQueryData(selectedMailKey, [])
    queryClient.setQueryData(operationsSummaryKey, {})
    queryClient.setQueryData(pendingKey, [])
    queryClient.setQueryData(auditKey, { items: [] })

    const options = reconcileAccountMailDeliveryMutationOptions(queryClient)
    await options.onError(new Error('conflict'), {
      accountId: 'account-1',
      deliveryId: 'delivery-1',
      body: {
        decision: 'CONFIRMED_SENT',
        evidenceSource: 'PROVIDER_CONSOLE',
        evidenceReference: 'provider-event-123',
        reason: 'Provider console confirms acceptance.',
      },
    })

    expect(queryClient.getQueryState(selectedMailKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(operationsSummaryKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(pendingKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(auditKey)?.isInvalidated).toBe(false)
  })

  it('keeps the state-only invalidation helper isolated from audit logs', async () => {
    const selectedMailKey = [
      ...adminQueryKeys.accounts,
      'mail-deliveries',
      'account-1',
    ] as const
    const auditKey = [...adminQueryKeys.auditLogs, '', '', '', '', '', 1, 20] as const
    queryClient.setQueryData(selectedMailKey, [])
    queryClient.setQueryData(auditKey, { items: [] })

    await invalidateAccountMailReconciliationStateQueries(queryClient, 'account-1')

    expect(queryClient.getQueryState(selectedMailKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(auditKey)?.isInvalidated).toBe(false)
  })

  it('invalidates account data without invalidating Adventure data', async () => {
    const accountKey = [...adminQueryKeys.accounts, 1, 20] as const
    const adventureKey = [...adminQueryKeys.adventures, 1, 20] as const
    queryClient.setQueryData(accountKey, { items: [] })
    queryClient.setQueryData(adventureKey, { items: [] })

    await invalidateAccountQueries(queryClient)

    expect(queryClient.getQueryState(accountKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(adventureKey)?.isInvalidated).toBe(false)
  })

  it('keeps verification deliveries scoped to the selected account', async () => {
    vi.mocked(getAccountVerificationDeliveries).mockResolvedValue([])

    await queryClient.fetchQuery(accountVerificationDeliveriesQueryOptions('account-1'))
    const otherAccountKey = [...adminQueryKeys.accounts, 'verification-deliveries', 'account-2'] as const
    const selectedMailKey = [...adminQueryKeys.accounts, 'mail-deliveries', 'account-1'] as const
    const otherMailKey = [...adminQueryKeys.accounts, 'mail-deliveries', 'account-2'] as const
    queryClient.setQueryData(otherAccountKey, [])
    queryClient.setQueryData(selectedMailKey, [])
    queryClient.setQueryData(otherMailKey, [])

    await invalidateAccountVerificationDeliveries(queryClient, 'account-1')
    await invalidateAccountMailDeliveries(queryClient, 'account-1')

    expect(queryClient.getQueryState(
      [...adminQueryKeys.accounts, 'verification-deliveries', 'account-1'],
    )?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(otherAccountKey)?.isInvalidated).toBe(false)
    expect(queryClient.getQueryState(selectedMailKey)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(otherMailKey)?.isInvalidated).toBe(false)
  })

  it('polls verification delivery only while an asynchronous attempt is pending', () => {
    expect(accountVerificationDeliveriesRefetchInterval([
      { deliveryId: 'delivery-1', status: 'PENDING' },
    ])).toBe(2_000)
    expect(accountVerificationDeliveriesRefetchInterval([
      { deliveryId: 'delivery-1', status: 'SENT' },
    ])).toBe(false)
    expect(accountVerificationDeliveriesRefetchInterval(undefined)).toBe(false)
  })

  it('keeps Test Console data in its own query boundary', async () => {
    vi.mocked(getTestConsoleStatus).mockResolvedValue({ activeScenarios: [], catalog: [] })
    await queryClient.fetchQuery(testConsoleQueryOptions())
    const accountKey = [...adminQueryKeys.accounts, 1, 20] as const
    queryClient.setQueryData(accountKey, { items: [] })

    await invalidateTestConsoleQueries(queryClient)

    expect(queryClient.getQueryState(adminQueryKeys.testConsole)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(accountKey)?.isInvalidated).toBe(false)
  })

  it('keeps Quota Governance plans in an isolated cache boundary', async () => {
    vi.mocked(getQuotaPlanRevisions).mockResolvedValue([])
    await queryClient.fetchQuery(quotaPlanRevisionsQueryOptions())
    const quotaSummaryKey = [...adminQueryKeys.quota, 'account-1'] as const
    queryClient.setQueryData(quotaSummaryKey, { meters: [] })

    await invalidateQuotaGovernanceQueries(queryClient)

    expect(queryClient.getQueryState([...adminQueryKeys.quotaGovernance, 'plans'])?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(quotaSummaryKey)?.isInvalidated).toBe(false)
  })

  it('keeps Generation Governance in its own cache boundary', async () => {
    vi.mocked(getGenerationGovernanceWorkspace).mockResolvedValue({
      modelProfileRevisions: [], generationPolicyReleases: [], providerRoutes: [],
    })
    await queryClient.fetchQuery(generationGovernanceWorkspaceQueryOptions())
    const quotaKey = [...adminQueryKeys.quotaGovernance, 'plans'] as const
    queryClient.setQueryData(quotaKey, [])

    await invalidateGenerationGovernanceQueries(queryClient)

    expect(queryClient.getQueryState([...adminQueryKeys.generationGovernance, 'workspace'])?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(quotaKey)?.isInvalidated).toBe(false)
  })
})
