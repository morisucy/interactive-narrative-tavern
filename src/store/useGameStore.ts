import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import {
  appendPersistedTurn,
  createPersistedSession,
  deletePersistedSession,
  finalizePersistedSession,
  listPersistedSaves,
  loadPersistedSession,
  mapPersistedDetailToAdventureRecord,
  mapPersistedSummaryToAdventureRecord
} from '../services/sessionPersistence';
import {
  fetchAuthMe,
  loginWithPassword as loginWithPasswordRequest,
  registerUser as registerUserRequest,
  logoutCurrentSession,
  refreshAuthSession
} from '../services/authClient';
import { clearStoredAuthTokens, readStoredAuthTokens } from '../services/apiClient';
import type {
  AdventureRecord,
  AuthSessionPayload,
  ChatMessage,
  CharacterInfo,
  CustomWorldConfig,
  DynamicAttribute,
  EndingRoute,
  GameEvent,
  GamePhase,
  GameSetup,
  LLMResponsePayload,
  ModelConfig,
  ModelProvider,
  NgPlusState,
  PersistedUser,
  UserCapabilities,
  WorldType
} from '../types';
import { DEFAULT_MODEL_CONFIGS, DEFAULT_PROVIDER, NG_PLUS } from '../config';
import { getWorldConfig } from '../worldConfigs';
import { determineEndingRoute } from '../services/endingService';

interface GameState {
  phase: GamePhase;
  setup: GameSetup;
  characterInfo: CharacterInfo | null;
  attributes: DynamicAttribute[];
  talents: string[];
  history: ChatMessage[];
  roundCount: number;
  isLoading: boolean;
  finalTitle: string;
  finalComment: string;
  endingRoute: EndingRoute | null;
  modelConfig: ModelConfig;
  showModelPanel: boolean;
  customWorldConfig: CustomWorldConfig | null;
  adventureHistory: AdventureRecord[];
  sessionId: number;
  pendingOptions: LLMResponsePayload['next_options'];
  pendingEvent: string;
  currentUserId: string | null;
  currentUser: PersistedUser | null;
  capabilities: UserCapabilities | null;
  authSession: AuthSessionPayload | null;
  isAuthReady: boolean;
  authError: string | null;
  persistedSessionId: string | null;
  persistedTurnCount: number;
  syncStatus: 'synced' | 'syncing' | 'error' | 'offline';
  ngPlus: NgPlusState;
  activeEvent: GameEvent | null;
  eventHistory: Array<{ event: GameEvent; round: number }>;

  setPhase: (phase: GamePhase) => void;
  setSetup: (setup: Partial<GameSetup>) => void;
  setCharacterInfo: (info: CharacterInfo | null) => void;
  setWorldType: (worldType: WorldType) => void;
  setCustomWorldConfig: (config: CustomWorldConfig | null) => void;
  setPendingOptions: (options: LLMResponsePayload['next_options']) => void;
  setPendingEvent: (event: string) => void;
  initAttributesForWorld: (worldType: WorldType) => void;
  updateAttribute: (attrId: string, delta: number) => void;
  setAttributes: (attrs: DynamicAttribute[]) => void;
  setTalents: (talents: string[]) => void;
  updateAttributes: (changes: Record<string, number>, breakthroughFlags?: Record<string, boolean>) => void;
  addHistory: (message: ChatMessage) => void;
  clearHistory: () => void;
  setLoading: (loading: boolean) => void;
  setFinalResult: (title: string, comment: string) => void;
  setEndingRoute: (route: EndingRoute | null) => void;
  endGame: () => void;
  setModelConfig: (config: Partial<ModelConfig>) => void;
  setShowModelPanel: (show: boolean) => void;
  resetGame: () => void;
  startNewCycle: () => void;
  saveCurrentToHistory: () => Promise<void>;
  loadFromHistory: (record: AdventureRecord) => Promise<void>;
  deleteHistory: (id: string) => Promise<void>;
  refreshAdventureHistory: () => Promise<void>;
  initializeAuth: () => Promise<void>;
  loginWithPassword: (email: string, password: string) => Promise<boolean>;
  registerUser: (email: string, password: string, nickname: string, gender?: string) => Promise<boolean>;
  logout: () => Promise<void>;
  hasFeature: (featureCode: string) => boolean;
  getDefaultModelConfig: (provider: ModelProvider) => ModelConfig;
  setActiveEvent: (event: GameEvent | null) => void;
  addEventToHistory: (event: GameEvent, round: number) => void;
  clearEventState: () => void;
}

export const useGameStore = create<GameState>()(
  persist(
    (set, get) => ({
      phase: 'setup',
      setup: {
        playerName: '',
        backstory: '',
        worldType: 'fantasy',
      },
      characterInfo: null,
      attributes: [],
      talents: [],
      history: [],
      roundCount: 0,
      isLoading: false,
      finalTitle: '',
      finalComment: '',
      endingRoute: null,
      modelConfig: { ...DEFAULT_MODEL_CONFIGS[DEFAULT_PROVIDER] },
      showModelPanel: false,
      customWorldConfig: null,
      adventureHistory: [],
      sessionId: Date.now(),
      pendingOptions: [],
      pendingEvent: '',
      currentUserId: null,
      currentUser: null,
      capabilities: null,
      authSession: null,
      isAuthReady: false,
      authError: null,
      persistedSessionId: null,
      persistedTurnCount: 0,
      syncStatus: 'synced',
      ngPlus: { cycleCount: 0, inheritedBonuses: {}, unlockedTalentIds: [] },
      activeEvent: null,
      eventHistory: [],

      setPhase: (phase) => set({ phase }),

      setSetup: (setup) =>
        set((state) => ({
          setup: { ...state.setup, ...setup }
        })),

      setCharacterInfo: (info) => set({ characterInfo: info }),

      setWorldType: (worldType) =>
        set((state) => ({
          setup: { ...state.setup, worldType }
        })),

      setCustomWorldConfig: (config) => set({ customWorldConfig: config }),

      setPendingOptions: (options) => set({ pendingOptions: options }),

      setPendingEvent: (event) => set({ pendingEvent: event }),

      initAttributesForWorld: (worldType) => {
        const state = get();
        const config = getWorldConfig(worldType, state.customWorldConfig);
        const bonuses = state.ngPlus.inheritedBonuses;
        const initialAttrs: DynamicAttribute[] = config.attributes.map((attr) => {
          const bonus = bonuses[attr.id] || 0;
          const value = Math.min(3 + bonus, attr.max);
          return { id: attr.id, value, isBreakthrough: false };
        });
        set({ attributes: initialAttrs });
      },

      updateAttribute: (attrId, delta) =>
        set((state) => ({
          attributes: state.attributes.map((attr) =>
            attr.id === attrId
              ? { ...attr, value: Math.max(0, Math.min(15, attr.value + delta)) }
              : attr
          )
        })),

      setAttributes: (attrs) => set({ attributes: attrs }),

      setTalents: (talents) => set({ talents }),

      updateAttributes: (changes, breakthroughFlags = {}) =>
        set((state) => ({
          attributes: state.attributes.map((attr) => {
            const change = changes[attr.id];
            if (change === undefined) {
              return attr;
            }

            const newValue = attr.value + change;
            const isBreakthroughFlag = breakthroughFlags[attr.id];
            const normalMax = 10;
            const breakthroughMax = 15;

            if (isBreakthroughFlag && newValue > normalMax) {
              return { ...attr, value: Math.min(breakthroughMax, newValue), isBreakthrough: true };
            }

            return { ...attr, value: Math.max(0, Math.min(normalMax, newValue)) };
          })
        })),

      addHistory: (message) =>
        set((state) => ({
          history: [...state.history, message],
          roundCount: message.role === 'user' ? state.roundCount + 1 : state.roundCount
        })),

      clearHistory: () =>
        set({
          history: [],
          roundCount: 0,
          persistedSessionId: null,
          persistedTurnCount: 0,
          finalTitle: '',
          finalComment: '',
          endingRoute: null,
          pendingOptions: [],
          pendingEvent: '',
          activeEvent: null,
          eventHistory: [],
          syncStatus: 'synced'
        }),

      setLoading: (loading) => set({ isLoading: loading }),

      setFinalResult: (title, comment) =>
        set({ finalTitle: title, finalComment: comment }),

      setEndingRoute: (route) => set({ endingRoute: route }),

      endGame: () =>
        set((state) => ({
          endingRoute: determineEndingRoute(state.attributes),
          phase: 'endgame'
        })),

      setModelConfig: (config) =>
        set((state) => ({
          modelConfig: { ...state.modelConfig, ...config }
        })),

      setShowModelPanel: (show) => set({ showModelPanel: show }),

      resetGame: () =>
        set((state) => ({
          phase: 'setup',
          setup: {
            playerName: '',
            backstory: '',
            worldType: 'fantasy',
          },
          characterInfo: null,
          attributes: [],
          talents: [],
          history: [],
          roundCount: 0,
          isLoading: false,
          finalTitle: '',
          finalComment: '',
          endingRoute: null,
          showModelPanel: false,
          customWorldConfig: null,
          sessionId: Date.now(),
          pendingOptions: [],
          pendingEvent: '',
          persistedSessionId: null,
          persistedTurnCount: 0,
          syncStatus: 'synced',
          ngPlus: { cycleCount: 0, inheritedBonuses: {}, unlockedTalentIds: [] },
          activeEvent: null,
          eventHistory: [],
          currentUserId: state.currentUserId,
          currentUser: state.currentUser,
          capabilities: state.capabilities,
          authSession: state.authSession,
          isAuthReady: state.isAuthReady,
          authError: state.authError,
          adventureHistory: state.adventureHistory
        })),

      startNewCycle: () =>
        set((state) => {
          const newCycleCount = state.ngPlus.cycleCount + 1;
          const newBonuses = calculateInheritedBonuses(
            state.attributes,
            state.ngPlus.inheritedBonuses,
            NG_PLUS.MAX_BONUS
          );
          return {
            phase: 'setup',
            setup: {
              playerName: '',
              backstory: '',
              worldType: 'fantasy',
            },
            characterInfo: null,
            attributes: [],
            talents: [],
            history: [],
            roundCount: 0,
            isLoading: false,
            finalTitle: '',
            finalComment: '',
            endingRoute: null,
            showModelPanel: false,
            customWorldConfig: null,
            sessionId: Date.now(),
            pendingOptions: [],
            pendingEvent: '',
            persistedSessionId: null,
            persistedTurnCount: 0,
            syncStatus: 'synced',
            ngPlus: {
              cycleCount: newCycleCount,
              inheritedBonuses: newBonuses,
              unlockedTalentIds: state.ngPlus.unlockedTalentIds,
            },
            activeEvent: null,
            eventHistory: [],
            currentUserId: state.currentUserId,
            currentUser: state.currentUser,
            capabilities: state.capabilities,
            authSession: state.authSession,
            isAuthReady: state.isAuthReady,
            authError: state.authError,
            adventureHistory: state.adventureHistory
          };
        }),

      saveCurrentToHistory: async () => {
        const state = get();
        if (state.history.length === 0) {
          return;
        }

        const localRecord = buildAdventureRecordFromState(state);
        set((current) => ({
          adventureHistory: upsertAdventureRecord(current.adventureHistory, localRecord)
        }));

        try {
          const userId = await ensureCurrentUserId(get, set);
          const assistantTurnCount = countAssistantMessages(state.history);

          if (!state.persistedSessionId) {
            const openingStory = state.history.find((message) => message.role === 'assistant')?.content;
            set({ syncStatus: 'syncing' });
            const detail = await createPersistedSession({
              userId,
              setup: state.setup,
              attributes: state.attributes,
              talents: state.talents,
              storyText: openingStory,
              pendingOptions: state.pendingOptions,
              pendingEvent: state.pendingEvent,
              customWorldConfig: state.customWorldConfig,
              modelProvider: state.modelConfig.provider,
              modelName: state.modelConfig.modelName
            });
            if (!detail) {
              set({ syncStatus: 'error' });
              console.error('[saveCurrentToHistory] createPersistedSession 同步失败，下次将重试');
              return;
            }
            const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
            persistedRecord.endingRoute = state.endingRoute || undefined;
            set((current) => ({
              currentUserId: userId,
              persistedSessionId: detail.sessionId,
              persistedTurnCount: detail.turns.length,
              adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord),
              syncStatus: 'synced'
            }));
            return;
          }

          if (state.finalTitle) {
            set({ syncStatus: 'syncing' });
            const detail = await finalizePersistedSession(state.persistedSessionId, {
              finalTitle: state.finalTitle,
              finalComment: state.finalComment,
              currentAttributes: state.attributes
            });
            if (!detail) {
              set({ syncStatus: 'error' });
              console.error('[saveCurrentToHistory] finalizePersistedSession 同步失败，下次将重试');
              return;
            }
            const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
            persistedRecord.endingRoute = state.endingRoute || undefined;
            set((current) => ({
              persistedTurnCount: detail.turns.length,
              adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord),
              syncStatus: 'synced'
            }));
            return;
          }

          if (assistantTurnCount <= state.persistedTurnCount) {
            return;
          }

          const latestTurn = getLatestTurnPayload(state.history, state.attributes, state.pendingOptions, state.pendingEvent);
          if (!latestTurn) {
            return;
          }

          // 乐观更新：UI 状态已由 addHistory 等方法完成，此处仅异步同步后端
          set({ syncStatus: 'syncing' });
          const detail = await appendPersistedTurn(state.persistedSessionId, latestTurn);
          if (!detail) {
            // 不回滚 UI 状态，仅标记同步失败
            set({ syncStatus: 'error' });
            console.error('[saveCurrentToHistory] appendPersistedTurn 同步失败，下次将重试');
            return;
          }
          const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
          set((current) => ({
            persistedTurnCount: detail.turns.length,
            adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord),
            syncStatus: 'synced'
          }));
        } catch (error) {
          console.error('Failed to persist adventure history', error);
          set({ syncStatus: 'error' });
        }
      },

      loadFromHistory: async (record) => {
        let nextRecord = record;

        if (record.history.length === 0) {
          const detail = await loadPersistedSession(record.id);
          nextRecord = mapPersistedDetailToAdventureRecord(detail);
          set((state) => ({
            adventureHistory: upsertAdventureRecord(state.adventureHistory, nextRecord)
          }));
        }

        // 冲突检测：对比本地 persistedTurnCount 与后端 roundCount
        const currentState = get();
        if (
          currentState.persistedSessionId === nextRecord.id &&
          currentState.persistedTurnCount !== nextRecord.roundCount
        ) {
          console.warn(
            `[loadFromHistory] 本地 persistedTurnCount(${currentState.persistedTurnCount}) 与后端 roundCount(${nextRecord.roundCount}) 不一致，以后端数据为准覆盖本地状态`
          );
        }

        set({
          setup: { ...nextRecord.setup },
          characterInfo: nextRecord.characterInfo || null,
          attributes: [...nextRecord.attributes],
          talents: [...nextRecord.talents],
          history: [...nextRecord.history],
          roundCount: nextRecord.roundCount,
          finalTitle: nextRecord.finalTitle || '',
          finalComment: nextRecord.finalComment || '',
          endingRoute: nextRecord.endingRoute || null,
          customWorldConfig: nextRecord.customWorldConfig || null,
          pendingOptions: nextRecord.pendingOptions || [],
          pendingEvent: nextRecord.pendingEvent || '',
          phase: nextRecord.isFinished ? 'setup' : 'playing',
          persistedSessionId: nextRecord.id,
          persistedTurnCount: countAssistantMessages(nextRecord.history),
          syncStatus: 'synced'
        });
      },

      deleteHistory: async (id) => {
        try {
          await deletePersistedSession(id);
        } catch (error) {
          console.error('Failed to delete persisted session', error);
        }

        set((state) => ({
          adventureHistory: state.adventureHistory.filter((historyRecord) => historyRecord.id !== id),
          persistedSessionId: state.persistedSessionId === id ? null : state.persistedSessionId,
          persistedTurnCount: state.persistedSessionId === id ? 0 : state.persistedTurnCount
        }));
      },

     refreshAdventureHistory: async () => {
        try {
          if (!get().currentUserId) {
            set(() => ({
              adventureHistory: []
            }));
            return;
          }

          const userId = await ensureCurrentUserId(get, set);
          const response = await listPersistedSaves(userId);
          set(() => ({
            currentUserId: userId,
            adventureHistory: response.items.map(mapPersistedSummaryToAdventureRecord)
          }));
        } catch (error) {
          console.error('Failed to refresh persisted adventure history', error);
        }
      },

      initializeAuth: async () => {
        const { accessToken } = readStoredAuthTokens();
        if (!accessToken) {
          set({
            currentUserId: null,
            currentUser: null,
            capabilities: null,
            authSession: null,
            isAuthReady: true,
            authError: null,
            adventureHistory: []
          });
          return;
        }

        try {
          let me = await fetchAuthMe().catch(async () => {
            const refreshed = await refreshAuthSession();
            if (!refreshed) {
              return null;
            }

            return fetchAuthMe();
          });

          if (!me) {
            throw new Error('Unable to restore login state.');
          }

          set({
            currentUserId: me.user.userId,
            currentUser: me.user,
            capabilities: me.capabilities,
            authSession: me.session,
            isAuthReady: true,
            authError: null
          });
        } catch (error) {
          console.error('Failed to initialize auth', error);
          clearStoredAuthTokens();
          set({
            currentUserId: null,
            currentUser: null,
            capabilities: null,
            authSession: null,
            isAuthReady: true,
            authError: error instanceof Error ? error.message : '登录状态恢复失败',
            adventureHistory: []
          });
        }
      },

      loginWithPassword: async (email, password) => {
        try {
          const response = await loginWithPasswordRequest(email, password);
          set({
            currentUserId: response.user.userId,
            currentUser: response.user,
            capabilities: response.capabilities,
            authSession: response.session,
            isAuthReady: true,
            authError: null,
            persistedSessionId: null,
            persistedTurnCount: 0
          });
          return true;
        } catch (error) {
          console.error('Login failed', error);
          set({
            authError: error instanceof Error ? error.message : '登录失败'
          });
          return false;
        }
      },

      registerUser: async (email, password, nickname, gender) => {
        try {
          const response = await registerUserRequest(email, password, nickname, gender);
          set({
            currentUserId: response.user.userId,
            currentUser: response.user,
            capabilities: response.capabilities,
            authSession: response.session,
            isAuthReady: true,
            authError: null,
            persistedSessionId: null,
            persistedTurnCount: 0
          });
          return true;
        } catch (error) {
          console.error('Register failed', error);
          set({
            authError: error instanceof Error ? error.message : '注册失败'
          });
          return false;
        }
      },

      logout: async () => {
        await logoutCurrentSession();
        set((state) => ({
          currentUserId: null,
          currentUser: null,
          capabilities: null,
          authSession: null,
          isAuthReady: true,
          authError: null,
          adventureHistory: [],
          persistedSessionId: null,
          persistedTurnCount: 0,
          syncStatus: 'synced',
          phase: 'setup',
          setup: {
            playerName: '',
            backstory: '',
            worldType: 'fantasy',
          },
          characterInfo: null,
          attributes: [],
          talents: [],
          history: [],
          roundCount: 0,
          isLoading: false,
          finalTitle: '',
          finalComment: '',
          endingRoute: null,
          showModelPanel: false,
          customWorldConfig: null,
          sessionId: Date.now(),
          pendingOptions: [],
          pendingEvent: '',
          activeEvent: null,
          eventHistory: [],
          modelConfig: state.modelConfig
        }));
      },

      hasFeature: (featureCode) => Boolean(get().capabilities?.featureFlags?.[featureCode]),

      getDefaultModelConfig: (provider: ModelProvider) => DEFAULT_MODEL_CONFIGS[provider],

      setActiveEvent: (event) => set({ activeEvent: event }),

      addEventToHistory: (event, round) =>
        set((state) => ({
          eventHistory: [...state.eventHistory, { event, round }]
        })),

      clearEventState: () => set({ activeEvent: null, eventHistory: [] })
    }),
    {
      name: 'tavern-game-storage',
      version: 2,
      partialize: (state) => ({
        currentUserId: state.currentUserId,
        persistedSessionId: state.persistedSessionId,
        persistedTurnCount: state.persistedTurnCount,
        modelConfig: state.modelConfig,
        ngPlus: state.ngPlus,
      }),
      migrate: (persistedState: unknown) => {
        const old = persistedState as Record<string, unknown>;
        if (!old || typeof old !== 'object') return persistedState;

        // v1 → v2: strip fields that should not be persisted
        const staleKeys = [
          'currentUser', 'capabilities', 'authSession',
          'isAuthReady', 'authError', 'isLoading',
          'history', 'phase', 'setup', 'attributes',
          'talents', 'roundCount', 'finalTitle', 'finalComment',
          'showModelPanel', 'customWorldConfig', 'sessionId',
          'pendingOptions', 'pendingEvent', 'adventureHistory',
          'activeEvent', 'eventHistory',
        ];
        for (const key of staleKeys) {
          delete (old as Record<string, unknown>)[key];
        }

        return persistedState;
      },
    }
  )
);

async function ensureCurrentUserId(
  get: () => GameState,
  set: (partial: Partial<GameState> | ((state: GameState) => Partial<GameState>)) => void
) {
  const existing = get().currentUserId;
  if (existing) {
    return existing;
  }

  if (!get().isAuthReady) {
    await get().initializeAuth();
  }

  const authenticatedUserId = get().currentUser?.userId || get().currentUserId;
  if (!authenticatedUserId) {
    throw new Error('Authentication is required before saving adventures.');
  }

  set({ currentUserId: authenticatedUserId });
  return authenticatedUserId;
}

function buildAdventureRecordFromState(state: GameState): AdventureRecord {
  const existingRecord = state.persistedSessionId
    ? state.adventureHistory.find((record) => record.id === state.persistedSessionId)
    : undefined;

  return {
    id: state.persistedSessionId || existingRecord?.id || Date.now().toString(),
    date: new Date().toLocaleString(),
    setup: { ...state.setup },
    characterInfo: state.characterInfo ? { ...state.characterInfo } : null,
    attributes: [...state.attributes],
    talents: [...state.talents],
    history: [...state.history],
    finalTitle: state.finalTitle,
    finalComment: state.finalComment,
    endingRoute: state.endingRoute || undefined,
    roundCount: state.roundCount,
    isFinished: Boolean(state.finalTitle),
    customWorldConfig: state.customWorldConfig ? { ...state.customWorldConfig } : null,
    pendingOptions: [...state.pendingOptions],
    pendingEvent: state.pendingEvent
  };
}

function upsertAdventureRecord(records: AdventureRecord[], record: AdventureRecord) {
  const next = [...records];
  const index = next.findIndex((item) => item.id === record.id);

  if (index >= 0) {
    next[index] = record;
  } else {
    next.unshift(record);
  }

  return next;
}

function countAssistantMessages(history: ChatMessage[]) {
  return history.filter((message) => message.role === 'assistant').length;
}

function getLatestTurnPayload(
  history: ChatMessage[],
  attributes: DynamicAttribute[],
  pendingOptions: LLMResponsePayload['next_options'],
  pendingEvent: string
) {
  const assistantIndex = findLastIndex(history, (message) => message.role === 'assistant');
  if (assistantIndex === -1) {
    return null;
  }

  const assistantMessage = history[assistantIndex];
  const userMessage = assistantIndex > 0 && history[assistantIndex - 1]?.role === 'user'
    ? history[assistantIndex - 1]
    : null;

  return {
    userActionType: userMessage ? 'FREE_TEXT' as const : 'OPENING' as const,
    userActionText: userMessage?.content,
    storyText: assistantMessage.content,
    options: pendingOptions,
    attributesAfter: attributes,
    pendingEvent
  };
}

function findLastIndex<T>(items: T[], predicate: (item: T) => boolean) {
  for (let index = items.length - 1; index >= 0; index -= 1) {
    if (predicate(items[index])) {
      return index;
    }
  }

  return -1;
}

function calculateInheritedBonuses(
  attrs: DynamicAttribute[],
  prevBonuses: Record<string, number>,
  maxBonus: number
): Record<string, number> {
  const bonuses: Record<string, number> = {};
  for (const attr of attrs) {
    const prev = prevBonuses[attr.id] || 0;
    const newBonus = attr.value >= 7 ? Math.min(prev + 1, maxBonus) : prev;
    bonuses[attr.id] = newBonus;
  }
  return bonuses;
}
