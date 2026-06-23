import type {
  AdventureRecord,
  ChatMessage,
  CustomWorldConfig,
  DynamicAttribute,
  GameSetup,
  LLMResponsePayload,
  PersistedSessionDetail,
  PersistedSessionSummary,
  PersistedUser
} from '../types';
import { apiRequest } from './apiClient';

export interface CreatePersistedSessionInput {
  userId: string;
  setup: GameSetup;
  attributes: DynamicAttribute[];
  talents: string[];
  storyText?: string;
  pendingOptions?: LLMResponsePayload['next_options'];
  pendingEvent?: string;
  customWorldConfig?: CustomWorldConfig | null;
  modelProvider?: string;
  modelName?: string;
}

export interface AppendPersistedTurnInput {
  userActionType: 'OPENING' | 'OPTION' | 'FREE_TEXT' | 'ENDING' | 'SYSTEM';
  userActionText?: string;
  storyText: string;
  randomEvent?: Record<string, unknown> | null;
  scoreChanges?: Record<string, number> | null;
  breakthroughFlags?: Record<string, boolean> | null;
  options?: LLMResponsePayload['next_options'];
  attributesBefore?: DynamicAttribute[];
  attributesAfter?: DynamicAttribute[];
  pendingEvent?: string;
}

export interface FinalizePersistedSessionInput {
  finalTitle: string;
  finalComment: string;
  currentAttributes?: DynamicAttribute[];
}

export async function bootstrapLocalUser() {
  return apiRequest<PersistedUser>('/api/dev/bootstrap-user', {
    method: 'POST'
  });
}

export async function createPersistedSession(input: CreatePersistedSessionInput) {
  return apiRequest<PersistedSessionDetail>('/api/sessions', {
    method: 'POST',
    body: JSON.stringify(input)
  });
}

export async function appendPersistedTurn(sessionId: string, input: AppendPersistedTurnInput) {
  return apiRequest<PersistedSessionDetail>(`/api/sessions/${sessionId}/turns`, {
    method: 'POST',
    body: JSON.stringify(input)
  });
}

export async function finalizePersistedSession(sessionId: string, input: FinalizePersistedSessionInput) {
  return apiRequest<PersistedSessionDetail>(`/api/sessions/${sessionId}/finalize`, {
    method: 'POST',
    body: JSON.stringify(input)
  });
}

export async function listPersistedSaves(userId: string) {
  return apiRequest<{ items: PersistedSessionSummary[] }>(`/api/users/${userId}/saves`);
}

export async function loadPersistedSession(sessionId: string) {
  return apiRequest<PersistedSessionDetail>(`/api/sessions/${sessionId}`);
}

export async function deletePersistedSession(sessionId: string) {
  return apiRequest<{ ok: boolean; sessionId: string }>(`/api/sessions/${sessionId}`, {
    method: 'DELETE'
  });
}

export function mapPersistedSummaryToAdventureRecord(summary: PersistedSessionSummary): AdventureRecord {
  return {
    id: summary.sessionId,
    date: new Date(summary.updatedAt).toLocaleString(),
    setup: {
      playerName: summary.characterName,
      playerClass: summary.playerClass,
      playerBio: summary.playerBio || '',
      worldType: summary.worldType,
      age: summary.age || '',
      gender: summary.gender || '',
      personality: summary.personality || '',
      origin: summary.origin || ''
    },
    attributes: summary.currentAttributes || [],
    talents: summary.talents || [],
    history: [],
    finalTitle: summary.finalTitle || undefined,
    finalComment: summary.finalComment || undefined,
    roundCount: summary.roundCount,
    isFinished: summary.isFinished,
    customWorldConfig: summary.customWorldConfig || null,
    pendingOptions: summary.pendingOptions || [],
    pendingEvent: summary.pendingEvent || ''
  };
}

export function mapPersistedDetailToAdventureRecord(detail: PersistedSessionDetail): AdventureRecord {
  return {
    id: detail.sessionId,
    date: new Date(detail.updatedAt).toLocaleString(),
    setup: {
      playerName: detail.character.name,
      playerClass: detail.character.className,
      playerBio: detail.character.bio || '',
      worldType: detail.world.type === 'CUSTOM' ? 'custom_world' : (detail.world.theme as GameSetup['worldType']),
      age: detail.character.age || '',
      gender: detail.character.gender || '',
      personality: detail.character.personality || '',
      origin: detail.character.origin || ''
    },
    attributes: detail.currentAttributes,
    talents: detail.character.talents,
    history: buildHistoryFromTurns(detail.turns),
    finalTitle: detail.finalTitle || undefined,
    finalComment: detail.finalComment || undefined,
    roundCount: detail.roundCount,
    isFinished: detail.status === 'FINISHED',
    customWorldConfig: (detail.character.worldSnapshot as CustomWorldConfig | null) || null,
    pendingOptions: detail.pendingOptions || [],
    pendingEvent: detail.pendingEvent || ''
  };
}

function buildHistoryFromTurns(turns: PersistedSessionDetail['turns']): ChatMessage[] {
  return turns.flatMap((turn) => {
    const messages: ChatMessage[] = [];
    if (turn.userActionText) {
      messages.push({ role: 'user', content: turn.userActionText });
    }
    messages.push({ role: 'assistant', content: turn.storyText });
    return messages;
  });
}
