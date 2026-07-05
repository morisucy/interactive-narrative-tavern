import { readStoredAuthTokens } from './apiClient';

export interface StreamEvent {
  type: 'chunk' | 'done' | 'error';
  data: unknown;
}

/**
 * SSE streaming client for turn generation.
 * POSTs to the backend stream endpoint and yields each SSE event.
 */
export async function* streamGenerateTurn(
  sessionId: string,
  body: {
    userActionType: string;
    userActionText: string;
    narrativeLength?: 'concise' | 'balanced' | 'detailed';
    thinkEnabled?: boolean;
  }
): AsyncGenerator<StreamEvent> {
  const { accessToken } = readStoredAuthTokens();

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  if (accessToken) {
    headers['Authorization'] = `Bearer ${accessToken}`;
  }

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 120_000);

  let response: Response;
  try {
    response = await fetch(`/api/sessions/${sessionId}/generate-turn-stream`, {
      method: 'POST',
      headers,
      credentials: 'include',
      body: JSON.stringify(body),
      signal: controller.signal,
    });
  } catch (err) {
    clearTimeout(timeout);
    yield {
      type: 'error',
      data: { message: err instanceof Error ? err.message : String(err) },
    };
    return;
  }

  clearTimeout(timeout);

  if (!response.ok) {
    let errMsg = `HTTP ${response.status}`;
    try {
      const errBody = await response.json();
      if (errBody?.message) errMsg = errBody.message;
    } catch {
      // ignore parse errors
    }
    yield { type: 'error', data: { message: errMsg } };
    return;
  }

  const reader = response.body?.getReader();
  if (!reader) {
    yield { type: 'error', data: { message: 'Response body is not readable' } };
    return;
  }

  const decoder = new TextDecoder();
  let buffer = '';

  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;

      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split('\n');
      buffer = lines.pop() || '';

      for (const line of lines) {
        const trimmed = line.trim();
        if (!trimmed || !trimmed.startsWith('data: ')) continue;

        const payload = trimmed.slice(6);
        try {
          const parsed = JSON.parse(payload) as StreamEvent;
          yield parsed;

          if (parsed.type === 'done' || parsed.type === 'error') {
            return;
          }
        } catch {
          // skip malformed JSON lines
        }
      }
    }
  } catch (err) {
    if ((err as Error).name !== 'AbortError') {
      yield {
        type: 'error',
        data: { message: err instanceof Error ? err.message : String(err) },
      };
    } else {
      yield { type: 'error', data: { message: 'Stream timed out' } };
    }
  }
}
