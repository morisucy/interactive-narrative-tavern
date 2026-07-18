import { readStoredAuthTokens } from './apiClient';

export interface StreamEvent {
  type: 'attempt' | 'chunk' | 'done' | 'error';
  id?: string;
  data: unknown;
}

export interface StreamAttemptOptions {
  lastEventId?: string;
  signal?: AbortSignal;
}

type ParsedSseFrame = {
  eventName: string;
  eventId?: string;
  data: string;
};

/** Parse complete SSE frames and retain an incomplete trailing frame for the next chunk. */
export function parseSseChunk(
  input: string,
  flush = false,
): { events: StreamEvent[]; remainder: string } {
  // Keep the raw trailing bytes so a CRLF split across network chunks stays one line ending.
  const frames = input.split(/\r\n(?:\r\n|\r|\n)|\r(?:\r\n|\r)|\n(?:\r\n|\r|\n)/);
  const remainder = flush ? '' : (frames.pop() ?? '');
  const events: StreamEvent[] = [];

  for (const frame of frames) {
    const parsed = parseSseFrame(frame);
    if (!parsed) continue;
    const type = parsed.eventName === 'attempt'
      ? 'attempt'
      : parsed.eventName === 'chunk'
        ? 'chunk'
      : parsed.eventName === 'done'
        ? 'done'
        : 'error';
    try {
      events.push({ type, id: parsed.eventId, data: JSON.parse(parsed.data) });
    } catch {
      // A malformed provider/application event must not kill reconnect or status fallback.
      events.push({
        type: 'error',
        id: parsed.eventId,
        data: { code: 'MALFORMED_EVENT', message: 'Malformed SSE event payload', raw: parsed.data },
      });
    }
  }
  return { events, remainder };
}

function parseSseFrame(frame: string): ParsedSseFrame | null {
  let eventName = 'message';
  let eventId: string | undefined;
  const data: string[] = [];
  for (const line of frame.split(/\r\n|\r|\n/)) {
    if (!line || line.startsWith(':')) continue;
    const separator = line.indexOf(':');
    const field = separator < 0 ? line : line.slice(0, separator);
    let value = separator < 0 ? '' : line.slice(separator + 1);
    if (value.startsWith(' ')) value = value.slice(1);
    if (field === 'event') eventName = value;
    else if (field === 'id' && !value.includes('\0')) eventId = value;
    else if (field === 'data') data.push(value);
  }
  return data.length ? { eventName, eventId, data: data.join('\n') } : null;
}

/** Attach to the persisted Java Attempt stream; disconnects never cancel it. */
export async function* streamGenerationAttempt(
  adventureId: string,
  commandId: string,
  options: StreamAttemptOptions = {},
): AsyncGenerator<StreamEvent> {
  const { accessToken } = readStoredAuthTokens();
  const params = new URLSearchParams();
  if (options.lastEventId) params.set('lastEventId', options.lastEventId);
  const response = await fetch(
    `/api/v1/adventures/${encodeURIComponent(adventureId)}/attempts/by-command/${encodeURIComponent(commandId)}/stream?${params}`,
    {
      headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : undefined,
      credentials: 'include',
      signal: options.signal,
    },
  );
  if (!response.ok) {
    throw new Error(`Attempt stream failed with HTTP ${response.status}`);
  }
  const reader = response.body?.getReader();
  if (!reader) throw new Error('Attempt stream response body is not readable');
  const decoder = new TextDecoder();
  let buffer = '';
  while (true) {
    const { done, value } = await reader.read();
    if (done) {
      buffer += decoder.decode();
      const flushed = parseSseChunk(buffer, true);
      for (const event of flushed.events) yield event;
      return;
    }
    buffer += decoder.decode(value, { stream: true });
    const parsed = parseSseChunk(buffer);
    buffer = parsed.remainder;
    for (const event of parsed.events) {
      yield event;
    }
  }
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
