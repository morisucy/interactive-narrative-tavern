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
  getAccountVerificationDeliveries,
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
