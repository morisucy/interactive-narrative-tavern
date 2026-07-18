import { describe, expect, it } from 'vitest';
import type { PlayerAdventure } from './adventureClient';
import { beginLegacySetup, clearLegacySetup, readLegacySetup, readLegacySetupForAccount } from './legacySetup';

describe('Legacy setup command state', () => {
  it('keeps one command id across setup retries and refresh recovery', () => {
    const values = new Map<string, string>();
    const storage = {
      getItem: (key: string) => values.get(key) ?? null,
      setItem: (key: string, value: string) => values.set(key, value),
      removeItem: (key: string) => values.delete(key),
    };
    const predecessor = {
      adventureId: 'adventure-completed',
      legacy: { cycleNo: 2 },
    } as PlayerAdventure;

    const started = beginLegacySetup(predecessor, 'account-a', storage, 'legacy-command-1');

    expect(started).toEqual({
      accountId: 'account-a',
      predecessorAdventureId: 'adventure-completed',
      nextCycleNo: 3,
      commandId: 'legacy-command-1',
    });
    expect(readLegacySetup(storage)).toEqual(started);
    clearLegacySetup(storage);
    expect(readLegacySetup(storage)).toBeNull();
  });

  it('clears a setup command restored under another account', () => {
    const values = new Map<string, string>();
    const storage = {
      getItem: (key: string) => values.get(key) ?? null,
      setItem: (key: string, value: string) => values.set(key, value),
      removeItem: (key: string) => values.delete(key),
    };
    const predecessor = {
      adventureId: 'adventure-completed',
      legacy: { cycleNo: 1 },
    } as PlayerAdventure;
    beginLegacySetup(predecessor, 'account-a', storage, 'legacy-command-2');

    expect(readLegacySetupForAccount('account-b', storage)).toBeNull();
    expect(readLegacySetup(storage)).toBeNull();
  });

  it('ignores incomplete persisted state', () => {
    expect(readLegacySetup({ getItem: () => '{"predecessorAdventureId":"a"}' })).toBeNull();
    expect(readLegacySetup({ getItem: () => 'not-json' })).toBeNull();
  });
});
