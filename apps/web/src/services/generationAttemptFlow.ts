import {
  cancelAttemptByCommand,
  getActiveAttempt,
  getAttemptByCommand,
  startOpeningAttempt,
  submitAdventureIntent,
  waitForAttempt,
  type ActiveGenerationCommand,
  type GenerationAttempt,
} from './adventureClient';
import { ApiError } from './apiClient';
import { streamGenerationAttempt } from './streamClient';

interface RecoveryOptions {
  onCommandResolved?: (command: ActiveGenerationCommand) => void;
  onProgress?: (progress: GenerationProgress) => void;
}

export interface GenerationProgress {
  status: string;
  narrative?: string;
}

export async function runGenerationAttempt(
  command: ActiveGenerationCommand,
  start: () => Promise<GenerationAttempt>,
  onWaiting?: () => void,
  onProgress?: (progress: GenerationProgress) => void,
): Promise<GenerationAttempt> {
  return awaitTerminal(command, await start(), onWaiting, onProgress);
}

export async function recoverGenerationAttempt(
  command: ActiveGenerationCommand,
  options: RecoveryOptions = {},
): Promise<GenerationAttempt> {
  let attempt: GenerationAttempt;
  try {
    attempt = await getAttemptByCommand(command.adventureId, command.commandId);
  } catch (error) {
    if (!isNotFound(error)) {
      throw error;
    }
    try {
      attempt = await getActiveAttempt(command.adventureId);
    } catch (activeError) {
      if (!isNotFound(activeError)) {
        throw activeError;
      }
      attempt = await retryGenerationCommand(command);
    }
  }
  const resolvedCommand = commandForAttempt(command.adventureId, attempt, command);
  options.onCommandResolved?.(resolvedCommand);
  return awaitTerminal(resolvedCommand, attempt, undefined, options.onProgress);
}

export async function findActiveGenerationCommand(
  adventureId: string,
): Promise<ActiveGenerationCommand | null> {
  try {
    const attempt = await getActiveAttempt(adventureId);
    return commandForAttempt(adventureId, attempt);
  } catch (error) {
    if (isNotFound(error)) {
      return null;
    }
    throw error;
  }
}

export async function stopGenerationAttempt(
  command: ActiveGenerationCommand,
): Promise<GenerationAttempt> {
  return cancelAttemptByCommand(command.adventureId, command.commandId);
}

async function awaitTerminal(
  command: ActiveGenerationCommand,
  attempt: GenerationAttempt,
  onWaiting?: () => void,
  onProgress?: (progress: GenerationProgress) => void,
): Promise<GenerationAttempt> {
  if (attempt.status !== 'STARTED') {
    return attempt;
  }
  onWaiting?.();
  return awaitAttemptWithSse(command, onProgress);
}

async function awaitAttemptWithSse(
  command: ActiveGenerationCommand,
  onProgress?: (progress: GenerationProgress) => void,
): Promise<GenerationAttempt> {
  let lastEventId: string | undefined;
  const reconnectDelays = [0, 250, 750];

  for (let connection = 0; connection < reconnectDelays.length; connection += 1) {
    if (reconnectDelays[connection] > 0) {
      await delay(reconnectDelays[connection]);
    }
    try {
      for await (const event of streamGenerationAttempt(
        command.adventureId,
        command.commandId,
        { lastEventId },
      )) {
        if (event.id) lastEventId = event.id;
        if (event.type === 'attempt') {
          const progress = attemptProgress(event.data);
          if (progress) onProgress?.(progress);
          if (progress && progress.status !== 'STARTED') {
            return getAttemptByCommand(command.adventureId, command.commandId);
          }
        }
        if (event.type === 'done') {
          return getAttemptByCommand(command.adventureId, command.commandId);
        }
        // An error event is a stream transport failure, so let the bounded reconnect loop
        // try the same persisted Attempt before falling back to status polling.
        if (event.type === 'error' && isTerminalAttempt(event.data)) {
          return getAttemptByCommand(command.adventureId, command.commandId);
        }
      }
    } catch {
      // Authentication/API errors and disconnected readers are handled by the fallback below.
    }
  }

  return waitForAttempt(command.adventureId, command.commandId);
}

function isTerminalAttempt(value: unknown): value is { status: string } {
  return isRecord(value) && typeof value.status === 'string' && value.status !== 'STARTED';
}

function attemptProgress(value: unknown): GenerationProgress | null {
  if (!isRecord(value) || typeof value.status !== 'string') return null;
  const adventure = isRecord(value.adventure) ? value.adventure : null;
  const snapshot = adventure && isRecord(adventure.snapshot) ? adventure.snapshot : null;
  return {
    status: value.status,
    narrative: snapshot && typeof snapshot.narrative === 'string' ? snapshot.narrative : undefined,
  };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function delay(milliseconds: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, milliseconds));
}

async function retryGenerationCommand(
  command: ActiveGenerationCommand,
): Promise<GenerationAttempt> {
  return command.kind === 'OPENING'
    ? startOpeningAttempt(command.adventureId, command.commandId, command.expectedVersion)
    : submitAdventureIntent(command.adventureId, {
      commandId: command.commandId,
      expectedVersion: command.expectedVersion,
      choiceId: command.choiceId,
      freeText: command.freeText,
    });
}

function commandForAttempt(
  adventureId: string,
  attempt: GenerationAttempt,
  local?: ActiveGenerationCommand,
): ActiveGenerationCommand {
  if (local?.commandId === attempt.commandId) {
    return local;
  }
  return {
    adventureId,
    commandId: attempt.commandId,
    expectedVersion: attempt.expectedVersion,
    kind: attempt.kind,
  };
}

function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404;
}
