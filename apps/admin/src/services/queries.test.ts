import { QueryClient } from '@tanstack/react-query'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { getAccounts } from './api'
import {
  accountsQueryOptions,
  adminQueryKeys,
  invalidateAccountQueries,
} from './queries'

vi.mock('./api', () => ({
  assignAccountRole: vi.fn(),
  getAccounts: vi.fn(),
  getAdventures: vi.fn(),
  revokeAccountRole: vi.fn(),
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
})
