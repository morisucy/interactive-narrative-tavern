export type EphemeralProviderPresetId = 'deepseek' | 'custom'

export type EphemeralProviderDraft = {
  baseUrl: string
  model: string
}

type EphemeralProviderRevision = {
  scope?: string
  revisionId?: string
}

type EphemeralProviderPreset = EphemeralProviderDraft & {
  id: EphemeralProviderPresetId
  label: string
}

export const DEFAULT_EPHEMERAL_PROVIDER_PRESET_ID: EphemeralProviderPresetId = 'deepseek'
export const DEFAULT_EPHEMERAL_PROVIDER_SCOPE = ''

export const EPHEMERAL_PROVIDER_PRESETS: readonly EphemeralProviderPreset[] = [
  {
    id: 'deepseek',
    label: 'DeepSeek',
    baseUrl: 'https://api.deepseek.com',
    model: 'deepseek-chat',
  },
  {
    id: 'custom',
    label: '自定义',
    baseUrl: '',
    model: '',
  },
]

export function resolveEphemeralProviderDraft(
  presetId: EphemeralProviderPresetId,
  customDraft: EphemeralProviderDraft,
): EphemeralProviderDraft {
  if (presetId === 'custom') return customDraft

  const preset = EPHEMERAL_PROVIDER_PRESETS.find(candidate => candidate.id === presetId)
  if (!preset) throw new Error(`Unknown ephemeral provider preset: ${presetId}`)
  return { baseUrl: preset.baseUrl, model: preset.model }
}

export function findEphemeralProviderRevisionId(
  profiles: readonly EphemeralProviderRevision[],
  scope: string,
): string | undefined {
  return profiles.find(profile => profile.scope === scope)?.revisionId
}

export function attachExpectedEphemeralProviderRevision<T extends { scope: string }>(
  request: T,
  profiles: readonly EphemeralProviderRevision[],
): T & { expectedRevisionId?: string } {
  const expectedRevisionId = findEphemeralProviderRevisionId(profiles, request.scope)
  return expectedRevisionId ? { ...request, expectedRevisionId } : request
}
