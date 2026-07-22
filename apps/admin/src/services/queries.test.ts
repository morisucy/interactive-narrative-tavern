import { QueryClient } from '@tanstack/react-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getAccounts,
  getAccountVerificationDeliveries,
  getGenerationGovernanceWorkspace,
  getQuotaPlanRevisions,
  getTestConsoleStatus,
} from './api'
import {
  accountVerificationDeliveriesQueryOptions,
  accountVerificationDeliveriesRefetchInterval,
  accountsQueryOptions,
  adminQueryKeys,
  invalidateAccountVerificationDeliveries,
  invalidateAccountQueries,
  invalidateTestConsoleQueries,
  invalidateQuotaGovernanceQueries,
  generationGovernanceWorkspaceQueryOptions,
  invalidateGenerationGovernanceQueries,
  quotaPlanRevisionsQueryOptions,
  testConsoleQueryOptions,
} from './queries'

vi.mock('./api', () => ({
  assignAccountRole: vi.fn(),
  assignAccountFeature: vi.fn(),
  cancelAdventureAttempt: vi.fn(),
  createRole: vi.fn(),
  applyTestFixture: vi.fn(),
  getAccounts: vi.fn(),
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
    queryClient.setQueryData(otherAccountKey, [])

    await invalidateAccountVerificationDeliveries(queryClient, 'account-1')

    expect(queryClient.getQueryState(
      [...adminQueryKeys.accounts, 'verification-deliveries', 'account-1'],
    )?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(otherAccountKey)?.isInvalidated).toBe(false)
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
