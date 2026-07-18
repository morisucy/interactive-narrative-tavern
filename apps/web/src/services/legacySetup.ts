import type { PlayerAdventure } from './adventureClient';

const STORAGE_KEY = 'interactive-narrative-tavern.legacy-setup';

export interface LegacySetupState {
  accountId: string;
  predecessorAdventureId: string;
  nextCycleNo: number;
  commandId: string;
}

export function beginLegacySetup(
  predecessor: PlayerAdventure,
  accountId: string,
  storage: Pick<Storage, 'setItem'> = window.sessionStorage,
  commandId: string = crypto.randomUUID(),
): LegacySetupState {
  const state = {
    accountId,
    predecessorAdventureId: predecessor.adventureId,
    nextCycleNo: predecessor.legacy.cycleNo + 1,
    commandId,
  };
  storage.setItem(STORAGE_KEY, JSON.stringify(state));
  return state;
}

export function readLegacySetup(
  storage: Pick<Storage, 'getItem'> = window.sessionStorage,
): LegacySetupState | null {
  try {
    const stored = storage.getItem(STORAGE_KEY);
    if (!stored) return null;
    const value = JSON.parse(stored) as Partial<LegacySetupState>;
    if (!value.accountId || !value.predecessorAdventureId || !value.commandId || !Number.isInteger(value.nextCycleNo)) {
      return null;
    }
    return value as LegacySetupState;
  } catch {
    return null;
  }
}

export function readLegacySetupForAccount(
  accountId: string,
  storage: Pick<Storage, 'getItem' | 'removeItem'> = window.sessionStorage,
): LegacySetupState | null {
  const state = readLegacySetup(storage);
  if (state?.accountId === accountId) return state;
  storage.removeItem(STORAGE_KEY);
  return null;
}

export function clearLegacySetup(
  storage: Pick<Storage, 'removeItem'> = window.sessionStorage,
): void {
  storage.removeItem(STORAGE_KEY);
}
