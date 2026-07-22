import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderToStaticMarkup } from 'react-dom/server';
import { describe, expect, it, vi } from 'vitest';
import { PlayerAuthProvider, usePlayerAuth } from './PlayerAuthProvider';

vi.mock('../store/useGameStore', () => ({
  useGameStore: (selector: (state: { resetForLogout: () => void }) => unknown) =>
    selector({ resetForLogout: vi.fn() }),
}));

function AuthenticationReadinessProbe() {
  const { isReady } = usePlayerAuth();
  return <span>{isReady ? 'ready' : 'pending'}</span>;
}

describe('PlayerAuthProvider', () => {
  it('is ready when authentication restore is intentionally disabled for a mail-link route', () => {
    const queryClient = new QueryClient();

    const markup = renderToStaticMarkup(
      <QueryClientProvider client={queryClient}>
        <PlayerAuthProvider restoreEnabled={false}>
          <AuthenticationReadinessProbe />
        </PlayerAuthProvider>
      </QueryClientProvider>,
    );

    expect(markup).toContain('ready');
    expect(queryClient.getQueryState(['player', 'authentication'])).toMatchObject({
      status: 'pending',
      fetchStatus: 'idle',
    });
  });
});
