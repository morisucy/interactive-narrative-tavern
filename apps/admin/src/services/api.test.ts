import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({
  put: vi.fn(),
  delete: vi.fn(),
}))

vi.mock('../../../../packages/api-client/src', () => ({
  createJavaApiClient: () => ({
    GET: vi.fn(),
    PUT: mocks.put,
    POST: vi.fn(),
    DELETE: mocks.delete,
  }),
  createMemoryAccessTokenStore: () => ({
    get: vi.fn(() => null),
    set: vi.fn(),
    clear: vi.fn(),
  }),
}))

import { configureEphemeralProvider, disableEphemeralProvider } from './api'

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
