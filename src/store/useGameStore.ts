import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import type { GamePhase, GameSetup, ChatMessage, WorldType, DynamicAttribute, ModelConfig, ModelProvider, CustomWorldConfig, LLMResponsePayload } from '../types';
import { getWorldConfig } from '../worldConfigs';

export interface AdventureRecord {
  id: string;
  date: string;
  setup: GameSetup;
  attributes: DynamicAttribute[];
  talents: string[];
  history: ChatMessage[]; // 保存聊天记录以支持继续
  finalTitle?: string;
  finalComment?: string;
  roundCount: number;
  isFinished: boolean; // 区分是否已完结
  customWorldConfig?: CustomWorldConfig | null; // 新增：保存自定义配置
  pendingOptions?: LLMResponsePayload['next_options'];
  pendingEvent?: string;
}

// 默认模型配置
const DEFAULT_MODEL_CONFIGS: Record<ModelProvider, ModelConfig> = {
  ollama: {
    provider: 'ollama',
    modelName: 'qwen3.5:9b',
    baseUrl: '/api',
    thinkEnabled: false,
    thinkLevel: 1,
    narrativeLength: 'balanced',
  },
  deepseek: {
    provider: 'deepseek',
    modelName: 'deepseek-v4-flash',
    baseUrl: 'https://api.deepseek.com',
    apiKey: '',
    thinkEnabled: false,
    thinkLevel: 1,
    narrativeLength: 'balanced',
  },
  minimax: {
    provider: 'minimax',
    modelName: 'MiniMax-M2.7',
    baseUrl: 'https://api.minimaxi.com/v1',
    apiKey: 'sk-cp-153nIYhOzsakbmguY4ZhwI7iOz3Jpe1U_0bH-PrBsTOFP5w5Nj57CLCnKRiGtP-mmhNkzAxNu5hM27kK7WUUd_BB4x1reEXsJYkipWcbGD9Xp7Y5OfbK_5c',
    thinkEnabled: false,
    thinkLevel: 1,
    narrativeLength: 'balanced',
  },
};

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
  customWorldConfig: CustomWorldConfig | null; // 存储自定义生成的配置
  adventureHistory: AdventureRecord[];
  sessionId: number; // 用于防止重开后的过期请求回调影响状态
  pendingOptions: LLMResponsePayload['next_options'];
  pendingEvent: string;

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
  saveCurrentToHistory: () => void;
  loadFromHistory: (record: AdventureRecord) => void;
  deleteHistory: (id: string) => void;
  getDefaultModelConfig: (provider: ModelProvider) => ModelConfig;
}

export const useGameStore = create<GameState>()(
  persist(
    (set) => ({
      phase: 'setup',
      setup: {
        playerName: '',
        playerClass: '',
        playerBio: '',
        worldType: 'fantasy',
        age: '',
        gender: '',
        personality: '',
        origin: '',
      },
      attributes: [],
      talents: [],
      history: [],
      roundCount: 0,
      isLoading: false,
      finalTitle: '',
      finalComment: '',
      modelConfig: {
        provider: 'ollama',
        modelName: 'qwen3.5:9b',
        baseUrl: '/api',
        thinkEnabled: false,
        thinkLevel: 1,
      },
      showModelPanel: false,
      customWorldConfig: null,
      adventureHistory: [],
      sessionId: Date.now(),
      pendingOptions: [],
      pendingEvent: '',

      setPhase: (phase) => set({ phase }),

      setSetup: (setup) =>
        set((state) => ({
          setup: { ...state.setup, ...setup },
        })),

      setWorldType: (worldType) =>
        set((state) => ({
          setup: { ...state.setup, worldType },
        })),

      setCustomWorldConfig: (config) => set({ customWorldConfig: config }),

      setPendingOptions: (options) => set({ pendingOptions: options }),

      setPendingEvent: (event) => set({ pendingEvent: event }),

      initAttributesForWorld: (worldType) => {
        const state = useGameStore.getState();
        const config = getWorldConfig(worldType, state.customWorldConfig);
        const initialAttrs: DynamicAttribute[] = config.attributes.map(attr => ({
          id: attr.id,
          value: 3, // 初始3点
        }));
        set({ attributes: initialAttrs });
      },

      updateAttribute: (attrId, delta) =>
        set((state) => ({
          attributes: state.attributes.map(attr =>
            attr.id === attrId
              ? { ...attr, value: Math.max(0, Math.min(15, attr.value + delta)) } // 突破上限15
              : attr
          ),
        })),

      setAttributes: (attrs) => set({ attributes: attrs }),

      setTalents: (talents) => set({ talents }),

      updateAttributes: (changes, breakthroughFlags = {}) =>
        set((state) => ({
          attributes: state.attributes.map(attr => {
            const change = changes[attr.id];
            if (change !== undefined) {
              const newValue = attr.value + change;
              const isBreakthrough = breakthroughFlags[attr.id];
              const NORMAL_MAX = 10;
              const BREAKTHROUGH_MAX = 15;
              // 只有明确标记为突破时才能超过10
              if (isBreakthrough && newValue > NORMAL_MAX) {
                return { ...attr, value: Math.min(BREAKTHROUGH_MAX, newValue) };
              }
              return { ...attr, value: Math.max(0, Math.min(NORMAL_MAX, newValue)) };
            }
            return attr;
          }),
        })),

      addHistory: (message) =>
        set((state) => ({
          history: [...state.history, message],
          // 只有用户选择/输入才计入回合数，LLM 返回不计
          roundCount: message.role === 'user' ? state.roundCount + 1 : state.roundCount,
        })),

      clearHistory: () => set({ history: [], roundCount: 0 }),

      setLoading: (loading) => set({ isLoading: loading }),

      setFinalResult: (title, comment) =>
        set({ finalTitle: title, finalComment: comment }),

      setModelConfig: (config) =>
        set((state) => ({
          modelConfig: { ...state.modelConfig, ...config },
        })),

      setShowModelPanel: (show) => set({ showModelPanel: show }),

      resetGame: () =>
        set({
          phase: 'setup',
          setup: {
            playerName: '',
            playerClass: '',
            playerBio: '',
            worldType: 'fantasy',
            age: '',
            gender: '',
            personality: '',
            origin: '',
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
        }),

      saveCurrentToHistory: () =>
        set((state) => {
          if (state.history.length === 0) return state;

          const customWorldKey = state.customWorldConfig?.title || '';
          
          // 如果已存在同个 setup 的记录（且未完结），可能是更新存档
          const existingIdx = state.adventureHistory.findIndex(h => 
            !h.isFinished &&
            h.setup.playerName === state.setup.playerName &&
            h.setup.playerClass === state.setup.playerClass &&
            h.setup.worldType === state.setup.worldType &&
            (h.customWorldConfig?.title || '') === customWorldKey
          );

          const newRecord: AdventureRecord = {
            id: existingIdx >= 0 ? state.adventureHistory[existingIdx].id : Date.now().toString(),
            date: new Date().toLocaleString(),
            setup: { ...state.setup },
            attributes: [...state.attributes],
            talents: [...state.talents],
            history: [...state.history],
            finalTitle: state.finalTitle,
            finalComment: state.finalComment,
            roundCount: state.roundCount,
            isFinished: !!state.finalTitle,
            customWorldConfig: state.customWorldConfig ? { ...state.customWorldConfig } : null,
            pendingOptions: [...state.pendingOptions],
            pendingEvent: state.pendingEvent,
          };

          const newHistory = [...state.adventureHistory];
          if (existingIdx >= 0) {
            newHistory[existingIdx] = newRecord;
          } else {
            newHistory.unshift(newRecord);
          }
          
          return { adventureHistory: newHistory };
        }),

      loadFromHistory: (record) =>
        set({
          setup: { ...record.setup },
          attributes: [...record.attributes],
          talents: [...record.talents],
          history: [...record.history],
          roundCount: record.roundCount,
          finalTitle: record.finalTitle || '',
          finalComment: record.finalComment || '',
          customWorldConfig: record.customWorldConfig || null,
          pendingOptions: record.pendingOptions || [],
          pendingEvent: record.pendingEvent || '',
          phase: record.isFinished ? 'setup' : 'playing', // 如果未完结，直接进入游戏
        }),

      deleteHistory: (id) =>
        set((state) => ({
          adventureHistory: state.adventureHistory.filter((h) => h.id !== id),
        })),

      getDefaultModelConfig: (provider: ModelProvider) => DEFAULT_MODEL_CONFIGS[provider],
    }),
    {
      name: 'tavern-game-storage',
    }
  )
);
