import {
  createJavaApiClient,
  type components,
} from '../../../../packages/api-client/src';
import { ApiError, accessTokenStore } from './apiClient';
import { attemptTokenRefresh } from './authClient';
import type { AdventureRecord, EndingRoute, WorldType } from '../types';

const javaApi = createJavaApiClient('', accessTokenStore);

type ApiEnvelope<T> = {
  code?: string;
  data?: T;
  message?: string;
  traceId?: string;
};

type OpenApiResult<T> = {
  data?: ApiEnvelope<T>;
  error?: unknown;
  response: Response;
};

export type CreateAdventureInput = components['schemas']['CreateAdventureRequest'];
export type CreateLegacySuccessorInput = components['schemas']['CreateLegacySuccessorRequest'];

export interface AdventureModelProfileOption {
  code: string;
  name: string;
  capabilityTier: string;
}

export interface AdventureAttributeOption {
  id: string;
  initialValue: number;
  minimum: number;
  maximum: number;
}

export interface AdventureTalentOption {
  id: string;
  name: string;
  description: string;
}

export interface AdventureOption {
  worldRevisionId: string;
  worldCode: string;
  worldName: string;
  official: boolean;
  owned: boolean;
  modelProfiles: AdventureModelProfileOption[];
  attributes: AdventureAttributeOption[];
  talents: AdventureTalentOption[];
}

export interface PlayerAdventure {
  adventureId: string;
  status: string;
  version: number;
  worldRevisionId: string;
  worldCode: string;
  worldName: string;
  preferredModelProfileCode: string;
  character: {
    characterId: string;
    name: string;
    className: string;
    bio: string;
    age: string;
    gender: string;
    personality: string;
    origin: string;
    attributes: Record<string, number>;
    talentIds: string[];
  };
  snapshot: {
    narrative: string;
    choices: Array<{ choiceId: string; text: string }>;
    attributes: Record<string, number>;
  };
  turns: Array<{
    turnId: string;
    turnNo: number;
    actionType: string;
    storyText: string;
    choices: Array<{ choiceId: string; text: string }>;
    eventCode: string;
    eventDescription: string;
    attributeChanges: Record<string, number>;
    generationPolicyReleaseId: string;
    ruleVersion: string;
    endingType: string;
    createdAt: string;
  }>;
  legacy: {
    cycleNo: number;
    newGamePlusAvailable: boolean;
    predecessorAdventureId: string;
    predecessorWorldName: string;
    successorAdventureId: string;
    successorWorldName: string;
    inheritedAttributeBonuses: Record<string, number>;
    inheritedTalentUnlocks: string[];
  };
  createdAt: string;
  updatedAt: string;
}

export interface GenerationAttempt {
  attemptId: string;
  commandId: string;
  kind: 'OPENING' | 'INTENT';
  expectedVersion: number;
  status: string;
  failureCode: string;
  failureMessage: string;
  cancellationRequestedAt: string;
  adventure: PlayerAdventure;
}

export interface ActiveGenerationCommand {
  adventureId: string;
  commandId: string;
  expectedVersion: number;
  kind: 'OPENING' | 'INTENT';
  choiceId?: string;
  freeText?: string;
}

export interface SubmitIntentInput {
  commandId: string;
  expectedVersion: number;
  choiceId?: string;
  freeText?: string;
}

export async function listAdventureOptions(): Promise<AdventureOption[]> {
  const payload = await requestWithRefresh(() => javaApi.GET('/api/v1/adventures/options'));
  return payload.map((option) => ({
    worldRevisionId: required(option.worldRevisionId, 'World Revision id'),
    worldCode: required(option.worldCode, 'World code'),
    worldName: required(option.worldName, 'World name'),
    official: option.official ?? false,
    owned: option.owned ?? false,
    modelProfiles: (option.modelProfiles ?? []).map((profile) => ({
      code: required(profile.code, 'Model Profile code'),
      name: required(profile.name, 'Model Profile name'),
      capabilityTier: required(profile.capabilityTier, 'Model Profile capability tier'),
    })),
    attributes: (option.attributes ?? []).map((attribute) => ({
      id: required(attribute.id, 'World attribute id'),
      initialValue: attribute.initialValue ?? 0,
      minimum: attribute.minimum ?? 0,
      maximum: attribute.maximum ?? 0,
    })),
    talents: (option.talents ?? []).map((talent) => ({
      id: required(talent.id, 'World talent id'),
      name: required(talent.name, 'World talent name'),
      description: required(talent.description, 'World talent description'),
    })),
  }));
}

export async function listAdventures(): Promise<PlayerAdventure[]> {
  const payload = await requestWithRefresh(() => javaApi.GET('/api/v1/adventures'));
  return payload.map(adventure);
}

export async function getAdventure(adventureId: string): Promise<PlayerAdventure> {
  return adventure(await requestWithRefresh(() => javaApi.GET('/api/v1/adventures/{adventureId}', {
    params: { path: { adventureId } },
  })));
}

export async function createDraftAdventure(body: CreateAdventureInput): Promise<PlayerAdventure> {
  return adventure(await requestWithRefresh(() => javaApi.POST('/api/v1/adventures', { body })));
}

export async function createLegacySuccessor(
  predecessorAdventureId: string,
  body: CreateLegacySuccessorInput,
): Promise<PlayerAdventure> {
  return adventure(await requestWithRefresh(() => javaApi.POST(
    '/api/v1/adventures/{predecessorAdventureId}/legacy-successor',
    {
      params: { path: { predecessorAdventureId } },
      body,
    },
  )));
}

export async function changeAdventureModelProfile(
  adventureId: string,
  modelProfileCode: string,
  expectedVersion: number,
): Promise<PlayerAdventure> {
  return adventure(await requestWithRefresh(() => javaApi.PATCH(
    '/api/v1/adventures/{adventureId}/model-profile',
    {
      params: { path: { adventureId } },
      body: { modelProfileCode, expectedVersion },
    },
  )));
}

export async function startOpeningAttempt(
  adventureId: string,
  commandId: string,
  expectedVersion: number,
): Promise<GenerationAttempt> {
  const payload = await requestWithRefresh(() => javaApi.POST(
    '/api/v1/adventures/{adventureId}/opening-attempts',
    {
      params: { path: { adventureId } },
      body: { commandId, expectedVersion },
    },
  ));
  return generationAttempt(payload);
}

export async function submitAdventureIntent(
  adventureId: string,
  input: SubmitIntentInput,
): Promise<GenerationAttempt> {
  const payload = await requestWithRefresh(() => javaApi.POST(
    '/api/v1/adventures/{adventureId}/intents',
    {
      params: { path: { adventureId } },
      body: input,
    },
  ));
  return generationAttempt(payload);
}

export async function getAttemptByCommand(
  adventureId: string,
  commandId: string,
): Promise<GenerationAttempt> {
  const payload = await requestWithRefresh(() => javaApi.GET(
    '/api/v1/adventures/{adventureId}/attempts/by-command/{commandId}',
    { params: { path: { adventureId, commandId } } },
  ));
  return generationAttempt(payload);
}

export async function getActiveAttempt(adventureId: string): Promise<GenerationAttempt> {
  const payload = await requestWithRefresh(() => javaApi.GET(
    '/api/v1/adventures/{adventureId}/attempts/active',
    { params: { path: { adventureId } } },
  ));
  return generationAttempt(payload);
}

export async function cancelAttemptByCommand(
  adventureId: string,
  commandId: string,
): Promise<GenerationAttempt> {
  for (let requestNo = 1; requestNo <= 5; requestNo += 1) {
    try {
      const payload = await requestWithRefresh(() => javaApi.POST(
        '/api/v1/adventures/{adventureId}/attempts/by-command/{commandId}/cancellation',
        { params: { path: { adventureId, commandId } } },
      ));
      return generationAttempt(payload);
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 404 || requestNo === 5) {
        throw error;
      }
      await new Promise((resolve) => window.setTimeout(resolve, 100));
    }
  }
  throw new Error('Generation Attempt cancellation did not resolve.');
}

export async function waitForAttempt(
  adventureId: string,
  commandId: string,
  intervalMs = 750,
): Promise<GenerationAttempt> {
  while (true) {
    const attempt = await getAttemptByCommand(adventureId, commandId);
    if (attempt.status !== 'STARTED') {
      return attempt;
    }
    await new Promise((resolve) => window.setTimeout(resolve, intervalMs));
  }
}

export function mapAdventureToRecord(payload: PlayerAdventure): AdventureRecord {
  const latestTurn = payload.turns[payload.turns.length - 1];
  const ending = endingPresentation(latestTurn?.endingType);
  return {
    id: payload.adventureId,
    date: new Date(payload.updatedAt).toLocaleString(),
    status: payload.status,
    version: payload.version,
    setup: {
      playerName: payload.character.name,
      backstory: payload.character.bio,
      worldType: worldType(payload.worldCode),
      worldRevisionId: payload.worldRevisionId,
      worldCode: payload.worldCode,
      modelProfileCode: payload.preferredModelProfileCode,
    },
    characterInfo: {
      playerClass: payload.character.className,
      appearance: '',
      gender: payload.character.gender,
    },
    attributes: Object.entries(payload.snapshot.attributes).map(([id, value]) => ({ id, value })),
    talents: payload.character.talentIds,
    history: payload.turns.map((turn) => ({ role: 'assistant' as const, content: turn.storyText })),
    roundCount: payload.turns.length,
    finalTitle: payload.status === 'COMPLETED' ? ending.title : undefined,
    finalComment: payload.status === 'COMPLETED' ? latestTurn?.storyText : undefined,
    endingRoute: payload.status === 'COMPLETED' ? ending.route : undefined,
    isFinished: payload.status === 'COMPLETED',
    legacy: payload.legacy,
    customWorldConfig: null,
    pendingOptions: payload.snapshot.choices.map((choice) => ({
      choiceId: choice.choiceId,
      text: choice.text,
      impact: {},
    })),
    pendingEvent: latestTurn?.eventDescription ?? '',
  };
}

export async function requestWithRefresh<T>(request: () => Promise<OpenApiResult<T>>): Promise<T> {
  let result = await request();
  if (result.response.status === 401 && await attemptTokenRefresh()) {
    result = await request();
  }
  return unwrap(result);
}

function unwrap<T>(result: OpenApiResult<T>): T {
  if (result.data?.data !== undefined) {
    return result.data.data;
  }
  const error = result.error as ApiEnvelope<never> | undefined;
  throw new ApiError({
    code: error?.code ?? 'HTTP_ERROR',
    message: error?.message ?? `API request failed: ${result.response.status}`,
    status: result.response.status,
    details: result.error,
    traceId: error?.traceId,
  });
}

function adventure(payload: components['schemas']['AdventurePayload']): PlayerAdventure {
  const character = payload.character;
  if (!character) {
    throw new Error('Adventure response is missing its Character.');
  }
  const snapshot = payload.snapshot;
  return {
    adventureId: required(payload.adventureId, 'Adventure id'),
    status: required(payload.status, 'Adventure status'),
    version: payload.version ?? 0,
    worldRevisionId: required(payload.worldRevisionId, 'World Revision id'),
    worldCode: required(payload.worldCode, 'World code'),
    worldName: required(payload.worldName, 'World name'),
    preferredModelProfileCode: required(payload.preferredModelProfileCode, 'Model Profile code'),
    character: {
      characterId: required(character.characterId, 'Character id'),
      name: required(character.name, 'Character name'),
      className: required(character.className, 'Character class'),
      bio: character.bio ?? '',
      age: character.age ?? '',
      gender: character.gender ?? '',
      personality: character.personality ?? '',
      origin: character.origin ?? '',
      attributes: character.attributes ?? {},
      talentIds: character.talentIds ?? [],
    },
    snapshot: {
      narrative: snapshot?.narrative ?? '',
      choices: (snapshot?.choices ?? []).map(choice),
      attributes: snapshot?.attributes ?? character.attributes ?? {},
    },
    turns: (payload.turns ?? []).map((turn) => ({
      turnId: required(turn.turnId, 'Turn id'),
      turnNo: turn.turnNo ?? 0,
      actionType: required(turn.actionType, 'Turn action type'),
      storyText: required(turn.storyText, 'Turn story text'),
      choices: (turn.choices ?? []).map(choice),
      eventCode: turn.eventCode ?? '',
      eventDescription: turn.eventDescription ?? '',
      attributeChanges: turn.attributeChanges ?? {},
      generationPolicyReleaseId: turn.generationPolicyReleaseId ?? '',
      ruleVersion: turn.ruleVersion ?? '',
      endingType: turn.endingType ?? '',
      createdAt: required(turn.createdAt, 'Turn creation time'),
    })),
    legacy: {
      cycleNo: payload.legacy?.cycleNo ?? 1,
      newGamePlusAvailable: payload.legacy?.newGamePlusAvailable ?? false,
      predecessorAdventureId: payload.legacy?.predecessorAdventureId ?? '',
      predecessorWorldName: payload.legacy?.predecessorWorldName ?? '',
      successorAdventureId: payload.legacy?.successorAdventureId ?? '',
      successorWorldName: payload.legacy?.successorWorldName ?? '',
      inheritedAttributeBonuses: payload.legacy?.inheritedAttributeBonuses ?? {},
      inheritedTalentUnlocks: payload.legacy?.inheritedTalentUnlocks ?? [],
    },
    createdAt: required(payload.createdAt, 'Adventure creation time'),
    updatedAt: required(payload.updatedAt, 'Adventure update time'),
  };
}

function generationAttempt(
  payload: components['schemas']['GenerationAttemptPayload'],
): GenerationAttempt {
  if (!payload.adventure) {
    throw new Error('Generation Attempt response is missing its Adventure.');
  }
  return {
    attemptId: required(payload.attemptId, 'Generation Attempt id'),
    commandId: required(payload.commandId, 'Generation command id'),
    kind: payload.kind === 'OPENING' ? 'OPENING' : 'INTENT',
    expectedVersion: payload.expectedVersion ?? 0,
    status: required(payload.status, 'Generation Attempt status'),
    failureCode: payload.failureCode ?? '',
    failureMessage: payload.failureMessage ?? '',
    cancellationRequestedAt: payload.cancellationRequestedAt ?? '',
    adventure: adventure(payload.adventure),
  };
}

function endingPresentation(endingType?: string): { route: EndingRoute; title: string } {
  const endings: Record<string, { route: EndingRoute; title: string }> = {
    FALLEN: { route: 'destroyer', title: '陨落者' },
    WARDEN: { route: 'hero', title: '守望者' },
    SEER: { route: 'sage', title: '洞见者' },
    WANDERER: { route: 'wanderer', title: '远行者' },
  };
  return endings[endingType ?? ''] ?? { route: 'wanderer', title: '远行者' };
}

function choice(payload: components['schemas']['ChoicePayload']) {
  return {
    choiceId: required(payload.choiceId, 'Choice id'),
    text: required(payload.text, 'Choice text'),
  };
}

function required(value: string | undefined, label: string): string {
  if (!value) {
    throw new Error(`${label} is missing from the Java API response.`);
  }
  return value;
}

function worldType(worldCode: string): WorldType {
  const knownWorlds: Record<string, WorldType> = {
    EMBERFALL: 'fantasy',
  };
  return knownWorlds[worldCode] ?? 'fantasy';
}
