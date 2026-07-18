/**
 * 全局配置文件
 * 所有 LLM 服务提供商的连接配置都集中在这里管理。
 * 如果这里配置了有效值，首页的配置面板会自动读取；
 * 如果留空，用户可以在首页 UI 中手动设置。
 */

import type { ModelConfig, ModelProvider } from './types';

// ============================================================
// LM Studio 本地服务配置
// ============================================================
export const LMSTUDIO_CONFIG = {
  /** LM Studio 服务器地址（通过 Vite 代理转发，避免 CORS） */
  baseUrl: '/lmstudio/v1',
  /** LM Studio 加载的模型标识符（通过 /v1/models 接口确认） */
  modelName: 'qwen3.6-40b-claude-4.6-opus-deckard-heretic-uncensored-thinking-neo-code-di-imatrix-max',
};

// ============================================================
// Ollama 本地服务配置
// ============================================================
export const OLLAMA_CONFIG = {
  /** Ollama API 地址（通过 Vite 代理转发） */
  baseUrl: '/api',
  /** 默认模型名称 */
  modelName: 'qwen3.5:9b',
};

// ============================================================
// DeepSeek 云端服务配置
// ============================================================
export const DEEPSEEK_CONFIG = {
  /** DeepSeek API 地址 */
  baseUrl: 'https://api.deepseek.com/v1',
  /** DeepSeek API Key（留空则需要用户在 UI 中填写） */
  apiKey: '',  // 由用户在设置界面输入
  /** 默认模型名称 */
  modelName: 'deepseek-v4-flash',
};

// ============================================================
// 各 Provider 的完整默认 ModelConfig
// ============================================================
export const DEFAULT_MODEL_CONFIGS: Record<ModelProvider, ModelConfig> = {
  ollama: {
    provider: 'ollama',
    modelName: OLLAMA_CONFIG.modelName,
    baseUrl: OLLAMA_CONFIG.baseUrl,
    thinkEnabled: false,
    narrativeLength: 'balanced',
  },
  deepseek: {
    provider: 'deepseek',
    modelName: DEEPSEEK_CONFIG.modelName,
    baseUrl: DEEPSEEK_CONFIG.baseUrl,
    apiKey: DEEPSEEK_CONFIG.apiKey,
    thinkEnabled: false,
    narrativeLength: 'balanced',
  },
  lmstudio: {
    provider: 'lmstudio',
    modelName: LMSTUDIO_CONFIG.modelName,
    baseUrl: LMSTUDIO_CONFIG.baseUrl,
    thinkEnabled: false,
    narrativeLength: 'balanced',
  },
};

// ============================================================
// 默认启动时使用的 Provider
// ============================================================
export const DEFAULT_PROVIDER: ModelProvider = 'lmstudio';

// ============================================================
// 新游+（NG+）配置
// ============================================================
export const NG_PLUS = {
  ATTR_BONUS_PER_CYCLE: 1,     // 每周目属性初始值 +1
  MAX_BONUS: 3,                // 最大继承加成
  TALENT_UNLOCK_CYCLE: 2,      // 第2周目解锁 epic/legendary 天赋
};

// ============================================================
// 回合引导配置
// ============================================================
/** 建议最大回合数，超过后向 LLM 注入收束引导 */
export const MAX_ROUND = 50;
/** 倒计时引导起始（剩余 N 轮时开始注入收束指令） */
export const ENDING_COUNTDOWN = 5;

// ============================================================
// 请求超时配置（毫秒）
// ============================================================
export const TIMEOUT_CONFIG = {
  /** 本地模型（Ollama / LM Studio）超时 */
  local: {
    custom: 120000,
    opening: 90000,
    ending: 90000,
    talent: 120000,
    turn: 60000,
  },
  /** 云端模型（DeepSeek）超时 */
  cloud: {
    custom: 60000,
    opening: 45000,
    ending: 45000,
    talent: 60000,
    turn: 35000,
  },
};
