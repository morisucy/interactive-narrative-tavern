import { QueryClient } from '@tanstack/react-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getAccounts, getTestConsoleStatus } from './api'
import {
  accountsQueryOptions,
  adminQueryKeys,
  invalidateAccountQueries,
  invalidateTestConsoleQueries,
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
  updateRole: vi.fn(),
  transitionConfiguration: vi.fn(),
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

  it('keeps Test Console data in its own query boundary', async () => {
    vi.mocked(getTestConsoleStatus).mockResolvedValue({ activeScenarios: [], catalog: [] })
    await queryClient.fetchQuery(testConsoleQueryOptions())
    const accountKey = [...adminQueryKeys.accounts, 1, 20] as const
    queryClient.setQueryData(accountKey, { items: [] })

    await invalidateTestConsoleQueries(queryClient)

    expect(queryClient.getQueryState(adminQueryKeys.testConsole)?.isInvalidated).toBe(true)
    expect(queryClient.getQueryState(accountKey)?.isInvalidated).toBe(false)
  })
})
