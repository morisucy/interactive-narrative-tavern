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

interface RecoveryOptions {
  onCommandResolved?: (command: ActiveGenerationCommand) => void;
}

export async function runGenerationAttempt(
  command: ActiveGenerationCommand,
  start: () => Promise<GenerationAttempt>,
  onWaiting?: () => void,
): Promise<GenerationAttempt> {
  return awaitTerminal(command, await start(), onWaiting);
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
  return awaitTerminal(resolvedCommand, attempt);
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
): Promise<GenerationAttempt> {
  if (attempt.status !== 'STARTED') {
    return attempt;
  }
  onWaiting?.();
  return waitForAttempt(command.adventureId, command.commandId);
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
