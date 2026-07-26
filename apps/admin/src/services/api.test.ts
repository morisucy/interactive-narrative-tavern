import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  put: vi.fn(),
  delete: vi.fn(),
}))

vi.mock('../../../../packages/api-client/src', () => ({
  createJavaApiClient: () => ({
    GET: mocks.get,
    PUT: mocks.put,
    POST: mocks.post,
    DELETE: mocks.delete,
  }),
  createMemoryAccessTokenStore: () => ({
    get: vi.fn(() => null),
    set: vi.fn(),
    clear: vi.fn(),
  }),
}))

import {
  configureEphemeralProvider,
  disableEphemeralProvider,
  getAccountMailDeliveries,
  getAccountMailJobDiagnostics,
  getReconciliationRequiredMailDeliveries,
  getAccountVerificationDeliveries,
  reconcileAccountMailDelivery,
  resendAccountVerification,
} from './api'

function success<T>(data: T) {
  return Promise.resolve({
    data: { data },
    response: { status: 200 },
  })
}

describe('ephemeral provider API', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('sends the expected revision when replacing an existing scope', async () => {
    mocks.put.mockReturnValue(success({ revisionId: 'revision-2' }))
    const body = {
      scope: 'account:player-1',
      baseUrl: 'https://api.deepseek.com',
      model: 'deepseek-chat',
      apiKey: 'test-key',
      ttlSeconds: 900,
      expectedRevisionId: 'revision-1',
    }

    await configureEphemeralProvider(body)

    expect(mocks.put).toHaveBeenCalledWith('/api/v1/admin/test-console/ephemeral-provider', { body })
  })

  it('sends both scope and revision when clearing the current profile', async () => {
    mocks.delete.mockReturnValue(success({ disabled: true }))

    await disableEphemeralProvider({ scope: 'account:player-1', revisionId: 'revision-1' })

    expect(mocks.delete).toHaveBeenCalledWith('/api/v1/admin/test-console/ephemeral-provider', {
      params: { query: { scope: 'account:player-1', revisionId: 'revision-1' } },
    })
  })
})

describe('account verification delivery API', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('loads verification deliveries for the selected account', async () => {
    mocks.get.mockReturnValue(success([]))

    await getAccountVerificationDeliveries('account-1')

    expect(mocks.get).toHaveBeenCalledWith('/api/v1/admin/accounts/{accountId}/verification-deliveries', {
      params: { path: { accountId: 'account-1' } },
    })
  })

  it('sends the audit reason when resending account verification', async () => {
    mocks.post.mockReturnValue(success({ deliveryId: 'delivery-2', status: 'QUEUED' }))

    await resendAccountVerification('account-1', 'owner requested a new link')

    expect(mocks.post).toHaveBeenCalledWith('/api/v1/admin/accounts/{accountId}/verification-deliveries', {
      params: { path: { accountId: 'account-1' } },
      body: { reason: 'owner requested a new link' },
    })
  })
})

describe('account mail Job diagnostics API', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('loads the read-only operations summary', async () => {
    mocks.get.mockReturnValue(success({
      observedAt: '2026-07-25T02:00:00Z',
      runtimeRole: 'API',
      totalCount: 1,
    }))

    await getAccountMailJobDiagnostics()

    expect(mocks.get).toHaveBeenCalledWith('/api/v1/admin/operations/account-mail-jobs')
  })
})

describe('account mail delivery reconciliation API', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('loads all mail deliveries for the selected account', async () => {
    mocks.get.mockReturnValue(success([]))

    await getAccountMailDeliveries('account-1')

    expect(mocks.get).toHaveBeenCalledWith('/api/v1/admin/accounts/{accountId}/mail-deliveries', {
      params: { path: { accountId: 'account-1' } },
    })
  })

  it('loads the bounded read-only reconciliation queue', async () => {
    mocks.get.mockReturnValue(success([]))

    await getReconciliationRequiredMailDeliveries(25)

    expect(mocks.get).toHaveBeenCalledWith(
      '/api/v1/admin/operations/account-mail-jobs/reconciliation-required',
      { params: { query: { limit: 25 } } },
    )
  })

  it('sends a structured reconciliation decision for one account delivery', async () => {
    mocks.post.mockReturnValue(success({
      decision: 'CONFIRMED_SENT',
      delivery: { deliveryId: 'delivery-1', status: 'SENT' },
      replayed: false,
    }))
    const body = {
      decision: 'CONFIRMED_SENT' as const,
      evidenceSource: 'PROVIDER_CONSOLE' as const,
      evidenceReference: 'provider-event-123',
      reason: 'Provider console confirms acceptance.',
    }

    await reconcileAccountMailDelivery('account-1', 'delivery-1', body)

    expect(mocks.post).toHaveBeenCalledWith(
      '/api/v1/admin/accounts/{accountId}/mail-deliveries/{deliveryId}/reconciliation',
      {
        params: { path: { accountId: 'account-1', deliveryId: 'delivery-1' } },
        body,
      },
    )
  })
})
