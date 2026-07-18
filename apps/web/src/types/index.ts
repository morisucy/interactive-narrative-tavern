export type WorldType = 'fantasy' | 'cyberpunk' | 'wasteland' | 'scifi' | 'post_apocalyptic' | 'urban_fantasy' | 'steampunk' | 'horror' | 'western' | 'noir' | 'custom_world';

export type ModelProvider = 'ollama' | 'deepseek' | 'lmstudio';

export interface ModelConfig {
  provider: ModelProvider;
  modelName: string;
  apiKey?: string;
  baseUrl?: string;
  thinkEnabled: boolean;
  narrativeLength?: 'concise' | 'balanced' | 'detailed';
}

export interface ChatMessage {
  role: 'user' | 'assistant';
  content: string;
}

export interface DynamicAttribute {
  id: string;
  value: number;
  isBreakthrough?: boolean;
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
    choiceId?: string;
    text: string;
    impact?: Record<string, number>;
  }>;
}

export type EventTrigger = 'round_start' | 'low_attr' | 'high_attr' | 'random';
export type EventSeverity = 'minor' | 'moderate' | 'major' | 'catastrophic';

export interface GameEvent {
  id: string;
  name: string;
  description: string;
  trigger: EventTrigger;
  severity: EventSeverity;
  probability: number;        // 0-1 触发概率
  conditions?: {
    minRound?: number;
    maxRound?: number;
    attrBelow?: { id: string; threshold: number };
    attrAbove?: { id: string; threshold: number };
  };
  effects: {
    attrChanges?: Record<string, number>;
    promptInjection?: string;
    chainEventId?: string;
  };
  cooldownRounds?: number;
}

export type GamePhase = 'setup' | 'playing' | 'endgame';

export type EndingRoute = 'hero' | 'shadow' | 'sage' | 'wanderer' | 'destroyer';

export interface EndingConfig {
  route: EndingRoute;
  title: string;
  color: string;
  icon: string;
  promptHint: string;
  description: string;
}

export interface GameSetup {
  playerName: string;
  backstory: string;
  worldType: WorldType;
  worldRevisionId?: string;
  worldCode?: string;
  modelProfileCode?: string;
}

export interface CharacterInfo {
  playerClass: string;
  appearance: string;
  gender: string;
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

export interface AdventureRecord {
  id: string;
  date: string;
  status?: string;
  version?: number;
  setup: GameSetup;
  characterInfo?: CharacterInfo | null;
  attributes: DynamicAttribute[];
  talents: string[];
  history: ChatMessage[];
  finalTitle?: string;
  finalComment?: string;
  endingRoute?: EndingRoute;
  roundCount: number;
  isFinished: boolean;
  legacy?: {
    cycleNo: number;
    newGamePlusAvailable: boolean;
    predecessorAdventureId: string;
    predecessorWorldName: string;
    successorAdventureId: string;
    successorWorldName: string;
    inheritedAttributeBonuses: Record<string, number>;
    inheritedTalentUnlocks: string[];
  };
  customWorldConfig?: CustomWorldConfig | null;
  pendingOptions?: LLMResponsePayload['next_options'];
  pendingEvent?: string;
}

export interface PersistedUser {
  userId: string;
  email?: string | null;
  nickname: string;
  gender?: string | null;
  role?: string;
  status?: string;
  profile?: {
    displayName?: string;
    locale?: string;
    timezone?: string;
  } | null;
}

export interface CapabilityMenu {
  clientApplicationCode: string;
  code: string;
  name: string;
  path?: string | null;
  icon?: string | null;
  parentId?: string | null;
  menuType: 'GROUP' | 'PAGE' | 'ACTION';
  sortNo: number;
}

export interface CapabilityQuota {
  quotaPlanRevisionId?: string;
  planCode: string;
  planName: string;
  dailyTurnLimit: number;
  dailyTokenLimit: number;
  maxCharacterCount: number;
  maxActiveSessionCount: number;
  canUploadCustomWorld: boolean;
  canUsePremiumModels: boolean;
  effectiveFrom: string;
  effectiveTo?: string | null;
  meters: CapabilityQuotaMeter[];
}

export interface CapabilityQuotaMeter {
  metric: string;
  windowUnit: string;
  windowSize: number;
  limit: number;
  consumed: number;
  reserved: number;
  adjustment: number;
  remaining: number;
  windowStart?: string | null;
  resetAt?: string | null;
}

export interface UserCapabilities {
  roles: string[];
  permissionCodes: string[];
  featureFlags: Record<string, boolean>;
  enabledFeatures: string[];
  currentQuota: CapabilityQuota | null;
  menus: CapabilityMenu[];
}

export interface AuthSessionPayload {
  sessionId: string;
  expiresAt: string;
  lastActiveAt?: string;
}

export interface AuthResponse {
  accessToken: string;
  session: AuthSessionPayload;
  user: PersistedUser;
  capabilities: UserCapabilities;
}

export interface AuthMeResponse {
  authenticated: boolean;
  session: AuthSessionPayload;
  user: PersistedUser;
  capabilities: UserCapabilities;
}

export interface PersistedSessionSummary {
  sessionId: string;
  characterId: string;
  characterName: string;
  playerClass: string;
  playerBio?: string | null;
  age?: string | null;
  gender?: string | null;
  personality?: string | null;
  origin?: string | null;
  worldName: string;
  worldType: WorldType;
  updatedAt: string;
  roundCount: number;
  isFinished: boolean;
  finalTitle?: string | null;
  finalComment?: string | null;
  pendingEvent?: string | null;
  pendingOptions?: LLMResponsePayload['next_options'];
  currentAttributes?: DynamicAttribute[];
  talents?: string[];
  customWorldConfig?: CustomWorldConfig | null;
}

export interface PersistedSessionTurn {
  id: string;
  turnNo: number;
  userActionType: 'OPENING' | 'OPTION' | 'FREE_TEXT' | 'ENDING' | 'SYSTEM';
  userActionText?: string | null;
  storyText: string;
  options: LLMResponsePayload['next_options'];
  randomEvent?: Record<string, unknown> | null;
  scoreChanges?: Record<string, number> | null;
  breakthroughFlags?: Record<string, boolean> | null;
  attributesBefore: DynamicAttribute[];
  attributesAfter: DynamicAttribute[];
  createdAt: string;
}

export interface PersistedSessionDetail {
  sessionId: string;
  status: 'DRAFT' | 'ACTIVE' | 'FINISHED' | 'ABANDONED' | 'ARCHIVED';
  roundCount: number;
  currentAttributes: DynamicAttribute[];
  pendingOptions: LLMResponsePayload['next_options'];
  pendingEvent?: string | null;
  finalTitle?: string | null;
  finalComment?: string | null;
  modelProvider?: string | null;
  modelName?: string | null;
  startedAt: string;
  endedAt?: string | null;
  updatedAt: string;
  character: {
    id: string;
    name: string;
    className: string;
    bio?: string | null;
    age?: string | null;
    gender?: string | null;
    personality?: string | null;
    origin?: string | null;
    attributes: DynamicAttribute[];
    talents: string[];
    worldSnapshot?: CustomWorldConfig | null;
  };
  world: {
    id: string;
    type: 'PRESET' | 'CUSTOM';
    name: string;
    theme: string;
    config?: Record<string, unknown> | null;
  };
  turns: PersistedSessionTurn[];
  turnTotal?: number;
}
