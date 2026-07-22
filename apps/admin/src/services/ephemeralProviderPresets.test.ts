import { describe, expect, it } from 'vitest'
import {
  attachExpectedEphemeralProviderRevision,
  DEFAULT_EPHEMERAL_PROVIDER_PRESET_ID,
  DEFAULT_EPHEMERAL_PROVIDER_SCOPE,
  EPHEMERAL_PROVIDER_PRESETS,
  findEphemeralProviderRevisionId,
  resolveEphemeralProviderDraft,
} from './ephemeralProviderPresets'

describe('ephemeral provider presets', () => {
  it('uses the DeepSeek endpoint and model as the first default', () => {
    expect(DEFAULT_EPHEMERAL_PROVIDER_PRESET_ID).toBe('deepseek')
    expect(resolveEphemeralProviderDraft('deepseek', { baseUrl: '', model: '' })).toEqual({
      baseUrl: 'https://api.deepseek.com',
      model: 'deepseek-chat',
    })
  })

  it('uses the current revision only when replacing the same scope', () => {
    const profiles = [
      { scope: 'account:player-1', revisionId: 'revision-account-1' },
      { scope: 'global', revisionId: 'revision-global-1' },
    ]

    expect(findEphemeralProviderRevisionId(profiles, 'account:player-1')).toBe('revision-account-1')
    expect(findEphemeralProviderRevisionId(profiles, 'account:player-2')).toBeUndefined()

    const request = { scope: 'account:player-1', model: 'deepseek-chat' }
    expect(attachExpectedEphemeralProviderRevision(request, profiles)).toEqual({
      ...request,
      expectedRevisionId: 'revision-account-1',
    })
    expect(attachExpectedEphemeralProviderRevision(
      { scope: 'account:player-2', model: 'deepseek-chat' },
      profiles,
    )).toEqual({ scope: 'account:player-2', model: 'deepseek-chat' })
  })

  it('requires an explicit scope instead of routing every account by default', () => {
    expect(DEFAULT_EPHEMERAL_PROVIDER_SCOPE).toBe('')
    expect(DEFAULT_EPHEMERAL_PROVIDER_SCOPE).not.toBe('global')
  })

  it('keeps custom provider values independent from the DeepSeek preset', () => {
    expect(resolveEphemeralProviderDraft('custom', {
      baseUrl: 'https://provider.example/v1',
      model: 'custom-model',
    })).toEqual({
      baseUrl: 'https://provider.example/v1',
      model: 'custom-model',
    })
  })

  it('does not place credentials in preset data', () => {
    expect(JSON.stringify(EPHEMERAL_PROVIDER_PRESETS)).not.toMatch(/api.?key|authorization|bearer|sk-/i)
  })
})
