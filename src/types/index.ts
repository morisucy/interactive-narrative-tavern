export type WorldType = 'fantasy' | 'cyberpunk' | 'wasteland' | 'scifi' | 'post_apocalyptic' | 'urban_fantasy' | 'steampunk' | 'horror' | 'western' | 'noir' | 'custom_world';

export type ModelProvider = 'ollama' | 'deepseek' | 'minimax';

export interface ModelConfig {
  provider: ModelProvider;
  modelName: string;
  apiKey?: string;
  baseUrl?: string;
  thinkEnabled: boolean;
  thinkLevel: number; // 1-5, higher = more reasoning tokens
  narrativeLength?: 'concise' | 'balanced' | 'detailed'; // concise: fast/short, balanced: default, detailed: immersive/long
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
}

export interface DynamicAttribute {
  id: string;
  value: number;
}

export type TalentRarity = 'common' | 'rare' | 'epic' | 'legendary';

export interface CustomWorldTalent {
  id: string;
  name: string;
  desc: string;
  icon?: string;
  rarity: TalentRarity;
}

export interface CustomWorldAttribute {
  id: string;
  name: string;
  icon: string;
  max: number;
  color: string;
}

export interface CustomWorldConfig {
  id: 'custom_world';
  title: string;
  theme: string;
  attributes: {
    survival: CustomWorldAttribute;
    core: CustomWorldAttribute;
    social: CustomWorldAttribute;
    resource: CustomWorldAttribute;
  };
  talentPool: CustomWorldTalent[];
}

export interface LLMResponsePayload {
  story_text: string;
  random_event: {
    triggered: boolean;
    event_desc: string;
  };
  score_changes: Record<string, number>;
  breakthrough_flags: Record<string, boolean>;
  is_dead_end: boolean;
  next_options: Array<{
    text: string;
    impact?: Record<string, number>;
  }>;
}

export type GamePhase = 'setup' | 'playing' | 'endgame';

export interface GameSetup {
  playerName: string;
  playerClass: string;
  playerBio: string;
  worldType: WorldType;
  age?: string;
  gender?: string;
  personality?: string;
  origin?: string;
}

export interface GameState {
  phase: GamePhase;
  setup: GameSetup;
  attributes: DynamicAttribute[];
  talents: string[];
  history: ChatMessage[];
  roundCount: number;
  isLoading: boolean;
  finalTitle: string;
  finalComment: string;
}
