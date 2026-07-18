import { describe, expect, it } from 'vitest';
import { parseSseChunk } from './streamClient';

describe('SSE parser', () => {
  it('joins multi-line data and keeps event/id metadata', () => {
    const result = parseSseChunk(
      'id: 41\nevent: attempt\ndata: {"status":"STARTED",\ndata: "phase":"ignored"}\n\n',
    );

    expect(result.remainder).toBe('');
    expect(result.events).toEqual([{
      type: 'attempt',
      id: '41',
      data: { status: 'STARTED', phase: 'ignored' },
    }]);
  });

  it('retains an incomplete frame and flushes it at EOF', () => {
    const first = parseSseChunk('id: 7\nevent: done\ndata: {"status":"SUCCEEDED"}');
    expect(first.events).toHaveLength(0);
    expect(first.remainder).toContain('event: done');

    const second = parseSseChunk(first.remainder, true);
    expect(second.events).toEqual([{
      type: 'done',
      id: '7',
      data: { status: 'SUCCEEDED' },
    }]);
  });

  it('preserves event metadata when CRLF is split across chunks', () => {
    const first = parseSseChunk('id: 9\r\nevent: attempt\r');
    expect(first.events).toHaveLength(0);

    const second = parseSseChunk(first.remainder + '\ndata: {"status":"STARTED"}\r\n\r\n');
    expect(second.events).toEqual([{
      type: 'attempt',
      id: '9',
      data: { status: 'STARTED' },
    }]);
  });

  it('emits a recoverable error for malformed JSON and continues', () => {
    const result = parseSseChunk(
      'event: attempt\ndata: {bad}\n\n' +
      'id: 8\nevent: done\ndata: {"status":"FAILED"}\n\n',
    );

    expect(result.events[0]).toMatchObject({
      type: 'error',
      data: { code: 'MALFORMED_EVENT' },
    });
    expect(result.events[1]).toMatchObject({
      type: 'done',
      id: '8',
      data: { status: 'FAILED' },
    });
  });

  it('ignores comments and blank frames', () => {
    const result = parseSseChunk(': keep-alive\n\n\n' + 'event: attempt\ndata: {"status":"STARTED"}\n\n');
    expect(result.events).toHaveLength(1);
    expect(result.events[0]?.type).toBe('attempt');
  });
});
