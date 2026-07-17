import {
  createJavaApiClient,
  type components,
} from '../../packages/api-client/src';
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

export interface AdventureModelProfileOption {
  code: string;
  name: string;
  capabilityTier: string;
}

export interface AdventureOption {
  worldRevisionId: string;
  worldCode: string;
  worldName: string;
  modelProfiles: AdventureModelProfileOption[];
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
  createdAt: string;
  updatedAt: string;
}

export interface OpeningAttempt {
  attemptId: string;
  commandId: string;
  status: string;
  failureCode: string;
  failureMessage: string;
  adventure: PlayerAdventure;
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
    modelProfiles: (option.modelProfiles ?? []).map((profile) => ({
      code: required(profile.code, 'Model Profile code'),
      name: required(profile.name, 'Model Profile name'),
      capabilityTier: required(profile.capabilityTier, 'Model Profile capability tier'),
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

export async function startOpeningAttempt(
  adventureId: string,
  commandId: string,
  expectedVersion: number,
): Promise<OpeningAttempt> {
  const payload = await requestWithRefresh(() => javaApi.POST(
    '/api/v1/adventures/{adventureId}/opening-attempts',
    {
      params: { path: { adventureId } },
      body: { commandId, expectedVersion },
    },
  ));
  if (!payload.adventure) {
    throw new Error('Opening Attempt response is missing its Adventure.');
  }
  return {
    attemptId: required(payload.attemptId, 'Opening Attempt id'),
    commandId: required(payload.commandId, 'Opening command id'),
    status: required(payload.status, 'Opening Attempt status'),
    failureCode: payload.failureCode ?? '',
    failureMessage: payload.failureMessage ?? '',
    adventure: adventure(payload.adventure),
  };
}

export async function submitAdventureIntent(
  adventureId: string,
  input: SubmitIntentInput,
): Promise<OpeningAttempt> {
  const payload = await requestWithRefresh(() => javaApi.POST(
    '/api/v1/adventures/{adventureId}/intents',
    {
      params: { path: { adventureId } },
      body: input,
    },
  ));
  if (!payload.adventure) {
    throw new Error('Player Intent response is missing its Adventure.');
  }
  return {
    attemptId: required(payload.attemptId, 'Generation Attempt id'),
    commandId: required(payload.commandId, 'Intent command id'),
    status: required(payload.status, 'Generation Attempt status'),
    failureCode: payload.failureCode ?? '',
    failureMessage: payload.failureMessage ?? '',
    adventure: adventure(payload.adventure),
  };
}

export function mapAdventureToRecord(payload: PlayerAdventure): AdventureRecord {
  const latestTurn = payload.turns.at(-1);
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
    customWorldConfig: null,
    pendingOptions: payload.snapshot.choices.map((choice) => ({
      choiceId: choice.choiceId,
      text: choice.text,
      impact: {},
    })),
    pendingEvent: latestTurn?.eventDescription ?? '',
  };
}

async function requestWithRefresh<T>(request: () => Promise<OpenApiResult<T>>): Promise<T> {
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
    createdAt: required(payload.createdAt, 'Adventure creation time'),
    updatedAt: required(payload.updatedAt, 'Adventure update time'),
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
