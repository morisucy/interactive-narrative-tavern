import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import {
  mapAdventureToRecord,
  type ActiveGenerationCommand,
  type PlayerAdventure,
} from '../services/adventureClient';
import type {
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
  WorldType
} from '../types';
import { DEFAULT_MODEL_CONFIGS, DEFAULT_PROVIDER, NG_PLUS } from '../config';
import { getWorldConfig } from '../worldConfigs';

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
  sessionId: number;
  pendingOptions: LLMResponsePayload['next_options'];
  pendingEvent: string;
  persistedSessionId: string | null;
  syncStatus: 'synced' | 'syncing' | 'error' | 'offline';
  ngPlus: NgPlusState;
  activeEvent: GameEvent | null;
  eventHistory: Array<{ event: GameEvent; round: number }>;
  activeGeneration: ActiveGenerationCommand | null;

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
  applyServerAdventure: (adventure: PlayerAdventure) => void;
  resetForLogout: () => void;
  getDefaultModelConfig: (provider: ModelProvider) => ModelConfig;
  setActiveEvent: (event: GameEvent | null) => void;
  addEventToHistory: (event: GameEvent, round: number) => void;
  clearEventState: () => void;
  setActiveGeneration: (command: ActiveGenerationCommand | null) => void;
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
      sessionId: Date.now(),
      pendingOptions: [],
      pendingEvent: '',
      persistedSessionId: null,
      syncStatus: 'synced',
      ngPlus: { cycleCount: 0, inheritedBonuses: {}, unlockedTalentIds: [] },
      activeEvent: null,
      eventHistory: [],
      activeGeneration: null,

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
          finalTitle: '',
          finalComment: '',
          endingRoute: null,
          pendingOptions: [],
          pendingEvent: '',
          activeEvent: null,
          eventHistory: [],
          syncStatus: 'synced',
          activeGeneration: null
        }),

      applyServerAdventure: (adventure) => {
        const record = mapAdventureToRecord(adventure);
        set({
          setup: { ...record.setup },
          characterInfo: record.characterInfo || null,
          attributes: [...record.attributes],
          talents: [...record.talents],
          history: [...record.history],
          roundCount: record.roundCount,
          pendingOptions: record.pendingOptions || [],
          pendingEvent: record.pendingEvent || '',
          finalTitle: record.finalTitle || '',
          finalComment: record.finalComment || '',
          endingRoute: record.endingRoute || null,
          persistedSessionId: record.id,
          syncStatus: 'synced',
        });
      },

      setLoading: (loading) => set({ isLoading: loading }),

      setFinalResult: (title, comment) =>
        set({ finalTitle: title, finalComment: comment }),

      setEndingRoute: (route) => set({ endingRoute: route }),

      endGame: () =>
        set({ phase: 'endgame' }),

      setModelConfig: (config) =>
        set((state) => ({
          modelConfig: { ...state.modelConfig, ...config }
        })),

      setShowModelPanel: (show) => set({ showModelPanel: show }),

      resetGame: () =>
        set({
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
          syncStatus: 'synced',
          ngPlus: { cycleCount: 0, inheritedBonuses: {}, unlockedTalentIds: [] },
          activeEvent: null,
          eventHistory: [],
          activeGeneration: null,
        }),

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
            syncStatus: 'synced',
            ngPlus: {
              cycleCount: newCycleCount,
              inheritedBonuses: newBonuses,
              unlockedTalentIds: state.ngPlus.unlockedTalentIds,
            },
            activeEvent: null,
            eventHistory: [],
            activeGeneration: null,
          };
        }),

      resetForLogout: () => {
        set((state) => ({
          persistedSessionId: null,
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
          modelConfig: state.modelConfig,
          activeGeneration: null
        }));
      },

      getDefaultModelConfig: (provider: ModelProvider) => DEFAULT_MODEL_CONFIGS[provider],

      setActiveEvent: (event) => set({ activeEvent: event }),

      addEventToHistory: (event, round) =>
        set((state) => ({
          eventHistory: [...state.eventHistory, { event, round }]
        })),

      clearEventState: () => set({ activeEvent: null, eventHistory: [] }),

      setActiveGeneration: (activeGeneration) => set({ activeGeneration })
    }),
    {
      name: 'tavern-game-storage',
      version: 3,
      partialize: (state) => ({
        persistedSessionId: state.persistedSessionId,
        modelConfig: {
          provider: state.modelConfig.provider,
          modelName: state.modelConfig.modelName,
          baseUrl: state.modelConfig.baseUrl,
          thinkEnabled: state.modelConfig.thinkEnabled,
          narrativeLength: state.modelConfig.narrativeLength,
        },
        ngPlus: state.ngPlus,
        activeGeneration: state.activeGeneration,
      }),
      migrate: (persistedState: unknown) => {
        const old = persistedState as Record<string, unknown>;
        if (!old || typeof old !== 'object') return persistedState;

        // v1 → v2: strip fields that should not be persisted
        const staleKeys = [
          'currentUserId', 'currentUser', 'capabilities', 'authSession',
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

        const persistedModelConfig = old.modelConfig;
        if (persistedModelConfig && typeof persistedModelConfig === 'object') {
          delete (persistedModelConfig as Record<string, unknown>).apiKey;
        }

        return persistedState;
      },
    }
  )
);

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
