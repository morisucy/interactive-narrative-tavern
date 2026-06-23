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
  logoutCurrentSession,
  refreshAuthSession
} from '../services/authClient';
import { clearStoredAuthTokens, readStoredAuthTokens } from '../services/apiClient';
import type {
  AdventureRecord,
  AuthSessionPayload,
  ChatMessage,
  CustomWorldConfig,
  DynamicAttribute,
  GamePhase,
  GameSetup,
  LLMResponsePayload,
  ModelConfig,
  ModelProvider,
  PersistedUser,
  UserCapabilities,
  WorldType
} from '../types';
import { DEFAULT_MODEL_CONFIGS, DEFAULT_PROVIDER } from '../config';
import { getWorldConfig } from '../worldConfigs';

interface GameState {
  phase: GamePhase;
  setup: GameSetup;
  attributes: DynamicAttribute[];
  talents: string[];
  history: ChatMessage[];
  roundCount: number;
  isLoading: boolean;
  finalTitle: string;
  finalComment: string;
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

  setPhase: (phase: GamePhase) => void;
  setSetup: (setup: Partial<GameSetup>) => void;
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
  setModelConfig: (config: Partial<ModelConfig>) => void;
  setShowModelPanel: (show: boolean) => void;
  resetGame: () => void;
  saveCurrentToHistory: () => Promise<void>;
  loadFromHistory: (record: AdventureRecord) => Promise<void>;
  deleteHistory: (id: string) => Promise<void>;
  refreshAdventureHistory: () => Promise<void>;
  initializeAuth: () => Promise<void>;
  loginWithPassword: (email: string, password: string) => Promise<boolean>;
  logout: () => Promise<void>;
  hasFeature: (featureCode: string) => boolean;
  getDefaultModelConfig: (provider: ModelProvider) => ModelConfig;
}

export const useGameStore = create<GameState>()(
  persist(
    (set, get) => ({
      phase: 'setup',
      setup: {
        playerName: '',
        playerClass: '',
        playerBio: '',
        worldType: 'fantasy',
        age: '',
        gender: '',
        personality: '',
        origin: ''
      },
      attributes: [],
      talents: [],
      history: [],
      roundCount: 0,
      isLoading: false,
      finalTitle: '',
      finalComment: '',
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

      setPhase: (phase) => set({ phase }),

      setSetup: (setup) =>
        set((state) => ({
          setup: { ...state.setup, ...setup }
        })),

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
        const initialAttrs: DynamicAttribute[] = config.attributes.map((attr) => ({
          id: attr.id,
          value: 3
        }));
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
            const isBreakthrough = breakthroughFlags[attr.id];
            const normalMax = 10;
            const breakthroughMax = 15;

            if (isBreakthrough && newValue > normalMax) {
              return { ...attr, value: Math.min(breakthroughMax, newValue) };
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
          pendingOptions: [],
          pendingEvent: ''
        }),

      setLoading: (loading) => set({ isLoading: loading }),

      setFinalResult: (title, comment) =>
        set({ finalTitle: title, finalComment: comment }),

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
            playerClass: '',
            playerBio: '',
            worldType: 'fantasy',
            age: '',
            gender: '',
            personality: '',
            origin: ''
          },
          attributes: [],
          talents: [],
          history: [],
          roundCount: 0,
          isLoading: false,
          finalTitle: '',
          finalComment: '',
          showModelPanel: false,
          customWorldConfig: null,
          sessionId: Date.now(),
          pendingOptions: [],
          pendingEvent: '',
          persistedSessionId: null,
          persistedTurnCount: 0,
          currentUserId: state.currentUserId,
          currentUser: state.currentUser,
          capabilities: state.capabilities,
          authSession: state.authSession,
          isAuthReady: state.isAuthReady,
          authError: state.authError,
          adventureHistory: state.adventureHistory
        })),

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
            const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
            set((current) => ({
              currentUserId: userId,
              persistedSessionId: detail.sessionId,
              persistedTurnCount: detail.turns.length,
              adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord)
            }));
            return;
          }

          if (state.finalTitle) {
            const detail = await finalizePersistedSession(state.persistedSessionId, {
              finalTitle: state.finalTitle,
              finalComment: state.finalComment,
              currentAttributes: state.attributes
            });
            const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
            set((current) => ({
              persistedTurnCount: detail.turns.length,
              adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord)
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

          const detail = await appendPersistedTurn(state.persistedSessionId, latestTurn);
          const persistedRecord = mapPersistedDetailToAdventureRecord(detail);
          set((current) => ({
            persistedTurnCount: detail.turns.length,
            adventureHistory: upsertAdventureRecord(current.adventureHistory, persistedRecord)
          }));
        } catch (error) {
          console.error('Failed to persist adventure history', error);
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

        set({
          setup: { ...nextRecord.setup },
          attributes: [...nextRecord.attributes],
          talents: [...nextRecord.talents],
          history: [...nextRecord.history],
          roundCount: nextRecord.roundCount,
          finalTitle: nextRecord.finalTitle || '',
          finalComment: nextRecord.finalComment || '',
          customWorldConfig: nextRecord.customWorldConfig || null,
          pendingOptions: nextRecord.pendingOptions || [],
          pendingEvent: nextRecord.pendingEvent || '',
          phase: nextRecord.isFinished ? 'setup' : 'playing',
          persistedSessionId: nextRecord.id,
          persistedTurnCount: countAssistantMessages(nextRecord.history)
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
        const { accessToken, refreshToken } = readStoredAuthTokens();
        if (!accessToken && !refreshToken) {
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
          phase: 'setup',
          setup: {
            playerName: '',
            playerClass: '',
            playerBio: '',
            worldType: 'fantasy',
            age: '',
            gender: '',
            personality: '',
            origin: ''
          },
          attributes: [],
          talents: [],
          history: [],
          roundCount: 0,
          isLoading: false,
          finalTitle: '',
          finalComment: '',
          showModelPanel: false,
          customWorldConfig: null,
          sessionId: Date.now(),
          pendingOptions: [],
          pendingEvent: '',
          modelConfig: state.modelConfig
        }));
      },

      hasFeature: (featureCode) => Boolean(get().capabilities?.featureFlags?.[featureCode]),

      getDefaultModelConfig: (provider: ModelProvider) => DEFAULT_MODEL_CONFIGS[provider]
    }),
    {
      name: 'tavern-game-storage'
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
    attributes: [...state.attributes],
    talents: [...state.talents],
    history: [...state.history],
    finalTitle: state.finalTitle,
    finalComment: state.finalComment,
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
