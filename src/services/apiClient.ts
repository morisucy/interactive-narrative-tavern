const ACCESS_TOKEN_STORAGE_KEY = 'intavern.accessToken';
const REFRESH_TOKEN_STORAGE_KEY = 'intavern.refreshToken';

export function readStoredAuthTokens() {
  if (typeof window === 'undefined') {
    return {
      accessToken: null,
      refreshToken: null
    };
  }

  return {
    accessToken: window.localStorage.getItem(ACCESS_TOKEN_STORAGE_KEY),
    refreshToken: window.localStorage.getItem(REFRESH_TOKEN_STORAGE_KEY)
  };
}

export function persistAuthTokens(accessToken: string, refreshToken: string) {
  if (typeof window === 'undefined') {
    return;
  }

  window.localStorage.setItem(ACCESS_TOKEN_STORAGE_KEY, accessToken);
  window.localStorage.setItem(REFRESH_TOKEN_STORAGE_KEY, refreshToken);
}

export function clearStoredAuthTokens() {
  if (typeof window === 'undefined') {
    return;
  }

  window.localStorage.removeItem(ACCESS_TOKEN_STORAGE_KEY);
  window.localStorage.removeItem(REFRESH_TOKEN_STORAGE_KEY);
}

// ── ApiError ────────────────────────────────────────────────────────

export class ApiError extends Error {
  code: string;
  status: number;
  details?: unknown;
  traceId?: string;

  constructor(opts: { code: string; message: string; status: number; details?: unknown; traceId?: string }) {
    super(opts.message);
    this.name = 'ApiError';
    this.code = opts.code;
    this.status = opts.status;
    this.details = opts.details;
    this.traceId = opts.traceId;
  }
}

// ── ApiRequestOptions ───────────────────────────────────────────────

export interface ApiRequestOptions extends RequestInit {
  /** 请求超时时间（ms），默认 30 000 */
  timeout?: number;
  /** 最大重试次数，默认 3 */
  retries?: number;
  /** 跳过 Bearer token 自动注入 */
  skipAuth?: boolean;
}

// ── 内部工具 ────────────────────────────────────────────────────────

const DEFAULT_TIMEOUT = 30_000;
const DEFAULT_RETRIES = 3;
const BASE_DELAY_MS = 1_000;

function sleep(ms: number) {
  return new Promise(resolve => setTimeout(resolve, ms));
}

function isRetryable(status: number): boolean {
  return status >= 500 && status <= 599;
}

async function parseErrorBody(response: Response): Promise<{ details?: unknown; message?: string }> {
  try {
    const body = await response.json();
    if (body && typeof body === 'object') {
      return {
        details: body,
        message: (body as Record<string, unknown>).message as string | undefined,
      };
    }
  } catch {
    // body 不是 JSON，忽略
  }
  return {};
}

// ── Token 刷新锁 ────────────────────────────────────────────────

let refreshPromise: Promise<boolean> | null = null;

/**
 * 内部：执行 token 刷新，返回是否成功。
 * 使用动态 import 避免 apiClient ↔ authClient 循环依赖在初始化时出问题。
 */
async function executeRefresh(): Promise<boolean> {
  const { attemptTokenRefresh } = await import('./authClient');
  return attemptTokenRefresh();
}

// ── apiRequest ──────────────────────────────────────────────────────

export async function apiRequest<T>(path: string, init?: ApiRequestOptions): Promise<T> {
  const timeout = init?.timeout ?? DEFAULT_TIMEOUT;
  const maxRetries = init?.retries ?? DEFAULT_RETRIES;
  const skipAuth = init?.skipAuth ?? false;

  // 剥离自定义字段，构建纯净的 fetch init
  const { timeout: _t, retries: _r, skipAuth: _s, ...fetchInit } = init ?? {};

  // 内部函数：执行一次完整的请求（含重试）
  async function performRequest(isRetryAfterRefresh: boolean): Promise<T> {
    const traceId = crypto.randomUUID();

    // 每次执行重新读取 token（刷新后 token 已更新）
    const { accessToken } = readStoredAuthTokens();
    const userHeaders = new Headers(init?.headers);

    if (!userHeaders.has('Content-Type')) {
      userHeaders.set('Content-Type', 'application/json');
    }
    if (!skipAuth && accessToken && !userHeaders.has('Authorization')) {
      userHeaders.set('Authorization', `Bearer ${accessToken}`);
    }
    userHeaders.set('X-Trace-Id', traceId);

    let lastError: unknown;

    for (let attempt = 0; attempt <= maxRetries; attempt++) {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), timeout);

      try {
        const response = await fetch(path, {
          ...fetchInit,
          headers: userHeaders,
          signal: controller.signal,
        });

        clearTimeout(timer);

        if (!response.ok) {
          const { details, message } = await parseErrorBody(response);
          const errorMessage = message ?? response.statusText;

          // ── 401 自动刷新拦截 ──────────────────────────────
          if (response.status === 401 && !skipAuth && !isRetryAfterRefresh) {
            // 触发或等待刷新
            if (!refreshPromise) {
              refreshPromise = executeRefresh().finally(() => {
                refreshPromise = null;
              });
            }
            const refreshed = await refreshPromise;

            if (refreshed) {
              // 用新 token 重放原请求（仅一次，不再拦截 401）
              return performRequest(true);
            }
            // 刷新失败，抛出原始 401
            throw new ApiError({ code: 'HTTP_ERROR', message: errorMessage, status: 401, details, traceId });
          }

          if (isRetryable(response.status) && attempt < maxRetries) {
            lastError = new ApiError({ code: 'HTTP_ERROR', message: errorMessage, status: response.status, details, traceId });
            await sleep(BASE_DELAY_MS * Math.pow(2, attempt));
            continue;
          }

          throw new ApiError({
            code: 'HTTP_ERROR',
            message: errorMessage,
            status: response.status,
            details,
            traceId,
          });
        }

        return (await response.json()) as T;
      } catch (err) {
        clearTimeout(timer);

        if (err instanceof ApiError) {
          throw err;
        }

        if (err instanceof DOMException && err.name === 'AbortError') {
          if (attempt < maxRetries) {
            lastError = new ApiError({ code: 'TIMEOUT', message: `Request timed out after ${timeout}ms`, status: 0, traceId });
            await sleep(BASE_DELAY_MS * Math.pow(2, attempt));
            continue;
          }
          throw new ApiError({ code: 'TIMEOUT', message: `Request timed out after ${timeout}ms`, status: 0, traceId });
        }

        if (err instanceof TypeError) {
          if (attempt < maxRetries) {
            lastError = new ApiError({ code: 'NETWORK_ERROR', message: err.message, status: 0, traceId });
            await sleep(BASE_DELAY_MS * Math.pow(2, attempt));
            continue;
          }
          throw new ApiError({ code: 'NETWORK_ERROR', message: err.message, status: 0, traceId });
        }

        throw new ApiError({
          code: 'UNKNOWN_ERROR',
          message: err instanceof Error ? err.message : String(err),
          status: 0,
          traceId,
        });
      }
    }

    throw lastError instanceof ApiError
      ? lastError
      : new ApiError({ code: 'UNKNOWN_ERROR', message: 'Request failed after retries', status: 0, traceId: crypto.randomUUID() });
  }

  return performRequest(false);
}
