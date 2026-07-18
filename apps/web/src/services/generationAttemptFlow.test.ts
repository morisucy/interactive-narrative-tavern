import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { GenerationAttempt } from './adventureClient';

const mocks = vi.hoisted(() => ({
  stream: vi.fn(),
  getAttempt: vi.fn(),
  getActiveAttempt: vi.fn(),
  cancelAttempt: vi.fn(),
  waitForAttempt: vi.fn(),
  startOpening: vi.fn(),
  submitIntent: vi.fn(),
}));

vi.mock('./streamClient', () => ({ streamGenerationAttempt: mocks.stream }));
vi.mock('./adventureClient', () => ({
  getAttemptByCommand: mocks.getAttempt,
  getActiveAttempt: mocks.getActiveAttempt,
  cancelAttemptByCommand: mocks.cancelAttempt,
  waitForAttempt: mocks.waitForAttempt,
  startOpeningAttempt: mocks.startOpening,
  submitAdventureIntent: mocks.submitIntent,
}));
vi.mock('./apiClient', () => ({
  ApiError: class ApiError extends Error {
    status = 500;
  },
}));

import { runGenerationAttempt } from './generationAttemptFlow';

const started = {
  attemptId: 'attempt-1',
  commandId: 'command-1',
  kind: 'INTENT',
  expectedVersion: 2,
  status: 'STARTED',
  failureCode: '',
  failureMessage: '',
  cancellationRequestedAt: '',
  adventure: { adventureId: 'adventure-1' },
} as GenerationAttempt;

const succeeded = { ...started, status: 'SUCCEEDED' } as GenerationAttempt;

describe('Generation Attempt SSE recovery', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('reconnects with the last event id and projects persisted progress', async () => {
    mocks.stream
      .mockImplementationOnce(async function* () {
        yield {
          type: 'attempt',
          id: '10',
          data: {
            status: 'STARTED',
            adventure: { snapshot: { narrative: '世界正在推进' } },
          },
        };
        throw new Error('connection lost');
      })
      .mockImplementationOnce(async function* () {
        yield { type: 'done', id: '11', data: { status: 'SUCCEEDED' } };
      });
    mocks.getAttempt.mockResolvedValue(succeeded);
    const progress = vi.fn();

    const result = await runGenerationAttempt(
      {
        adventureId: 'adventure-1',
        commandId: 'command-1',
        expectedVersion: 2,
        kind: 'INTENT',
      },
      async () => started,
      undefined,
      progress,
    );

    expect(result).toBe(succeeded);
    expect(mocks.stream).toHaveBeenNthCalledWith(2, 'adventure-1', 'command-1', {
      lastEventId: '10',
    });
    expect(progress).toHaveBeenCalledWith({ status: 'STARTED', narrative: '世界正在推进' });
    expect(mocks.waitForAttempt).not.toHaveBeenCalled();
    expect(mocks.cancelAttempt).not.toHaveBeenCalled();
  });

  it('falls back to the persistent status endpoint after bounded empty streams', async () => {
    mocks.stream.mockImplementation(async function* () {
      return;
    });
    mocks.waitForAttempt.mockResolvedValue(succeeded);

    const result = await runGenerationAttempt(
      {
        adventureId: 'adventure-1',
        commandId: 'command-1',
        expectedVersion: 2,
        kind: 'INTENT',
      },
      async () => started,
    );

    expect(result).toBe(succeeded);
    expect(mocks.stream).toHaveBeenCalledTimes(3);
    expect(mocks.waitForAttempt).toHaveBeenCalledWith('adventure-1', 'command-1');
    expect(mocks.cancelAttempt).not.toHaveBeenCalled();
  });
});
