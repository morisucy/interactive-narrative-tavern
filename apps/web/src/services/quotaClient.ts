import { createJavaApiClient, type components } from '../../../../packages/api-client/src';
import { ApiError, accessTokenStore } from './apiClient';

export type PlayerQuotaSummary = components['schemas']['QuotaSummary'];

const javaApi = createJavaApiClient('', accessTokenStore);

export const playerQuotaQueryKey = ['player', 'quota'] as const;

export async function getMyQuota(): Promise<PlayerQuotaSummary> {
  const result = await javaApi.GET('/api/v1/account/me/quota');
  if (result.data?.data) {
    return result.data.data;
  }
  const error = result.error as { code?: string; message?: string; traceId?: string } | undefined;
  throw new ApiError({
    code: error?.code ?? 'HTTP_ERROR',
    message: error?.message ?? `配额查询失败 (${result.response.status})`,
    status: result.response.status,
    details: result.error,
    traceId: error?.traceId,
  });
}
