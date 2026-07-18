import {
  createJavaApiClient,
  type components,
} from '../../../../packages/api-client/src';
import type { CustomWorldAttribute, CustomWorldConfig, CustomWorldTalent } from '../types';
import { accessTokenStore } from './apiClient';
import { requestWithRefresh } from './adventureClient';
import { apiRequest, ApiError } from './apiClient';

const javaApi = createJavaApiClient('', accessTokenStore);

type ApiEnvelope<T> = { code?: string; data?: T; message?: string; traceId?: string };

function requirePayload<T>(envelope: ApiEnvelope<T>): T {
  if (envelope.data === undefined) {
    throw new ApiError({
      code: envelope.code ?? 'HTTP_ERROR',
      message: envelope.message ?? 'World request failed',
      status: 400,
      details: envelope,
      traceId: envelope.traceId,
    });
  }
  return envelope.data;
}

export async function generatePrivateWorld(
  sourceText: string,
  modelProfileCode = 'STANDARD_LOCAL',
  worldId?: string,
  commandId = crypto.randomUUID(),
): Promise<{ revision: components['schemas']['PrivateWorldRevisionPayload']; config: CustomWorldConfig }> {
  const payload = await requestWithRefresh(() => javaApi.POST('/api/v1/worlds/private/generate', {
    body: { commandId, sourceText, modelProfileCode, worldId },
  }));
  return {
    revision: payload,
    config: manifestToCustomWorldConfig(payload.manifest),
  };
}

export async function createStructuredPrivateWorld(
  manifest: unknown,
  worldId?: string,
  commandId = crypto.randomUUID(),
): Promise<{ revision: components['schemas']['PrivateWorldRevisionPayload']; config: CustomWorldConfig }> {
  const payload = await requestWithRefresh(() => javaApi.POST('/api/v1/worlds/private', {
    body: { commandId, manifest: isRecord(manifest) ? manifest : {}, worldId },
  }));
  return { revision: payload, config: manifestToCustomWorldConfig(payload.manifest) };
}

export async function uploadPrivateWorld(
  file: File,
  modelProfileCode = 'STANDARD_LOCAL',
  worldId?: string,
  commandId = crypto.randomUUID(),
): Promise<{ revision: components['schemas']['PrivateWorldRevisionPayload']; config: CustomWorldConfig }> {
  const form = new FormData();
  form.append('file', file, file.name);
  const query = new URLSearchParams({ commandId, modelProfileCode });
  if (worldId) query.set('worldId', worldId);
  const envelope = await apiRequest<ApiEnvelope<components['schemas']['PrivateWorldRevisionPayload']>>(
    `/api/v1/worlds/private/upload?${query.toString()}`,
    { method: 'POST', body: form, timeout: 120_000, retries: 0 },
  );
  const payload = requirePayload(envelope);
  return { revision: payload, config: manifestToCustomWorldConfig(payload.manifest) };
}

export async function listPrivateWorldRevisions() {
  return requestWithRefresh(() => javaApi.GET('/api/v1/worlds/private'));
}

export async function getPrivateWorldUpload(uploadId: string) {
  return requestWithRefresh(() => javaApi.GET('/api/v1/worlds/private/uploads/{uploadId}', {
    params: { path: { uploadId } },
  }));
}

export async function submitPrivateWorldPublicationReview(
  revisionId: string,
  evidence: string[] = [],
) {
  return requestWithRefresh(() => javaApi.POST('/api/v1/worlds/private/revisions/{revisionId}/publication-reviews', {
    params: { path: { revisionId } },
    body: { evidence },
  }));
}

export async function withdrawPrivateWorldPublicationReview(reviewId: string, expectedVersion: number) {
  return requestWithRefresh(() => javaApi.POST('/api/v1/worlds/private/publication-reviews/{reviewId}/withdraw', {
    params: { path: { reviewId } },
    body: { expectedVersion },
  }));
}

export function manifestToCustomWorldConfig(manifest: unknown): CustomWorldConfig {
  const value = isRecord(manifest) ? manifest : {};
  const attributes = {
    resolve: attribute('resolve', '决意', '❤️', '#ef4444'),
    insight: attribute('insight', '洞察', '✨', '#f59e0b'),
    vitality: attribute('vitality', '生命', '⚡', '#3b82f6'),
  };
  return {
    id: 'custom_world',
    title: text(value.title, text(value.worldName, '自定义世界')),
    theme: text(value.theme, '由 Java 固化的私有世界'),
    attributes: {
      survival: attributes.vitality,
      core: attributes.resolve,
      social: attributes.insight,
      resource: attribute('resource', '资源', '💰', '#10b981'),
    },
    talentPool: defaultTalents(),
  };
}

function attribute(id: string, name: string, icon: string, color: string): CustomWorldAttribute {
  return { id, name, icon, max: 10, color };
}

function defaultTalents(): CustomWorldTalent[] {
  return [
    { id: 'adapt', name: '世界适配', desc: '快速理解陌生世界的规则。', icon: '🧭', rarity: 'common' },
    { id: 'improvise', name: '临场发挥', desc: '在不确定局面中找到可行路径。', icon: '🛠️', rarity: 'rare' },
    { id: 'rewrite', name: '改写可能', desc: '在关键时刻重新审视选择。', icon: '🌌', rarity: 'epic' },
  ];
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function text(value: unknown, fallback: string): string {
  return typeof value === 'string' && value.trim() ? value : fallback;
}
