import type { CustomWorldConfig, CustomWorldTalent, LLMResponsePayload, ChatMessage, GameSetup, DynamicAttribute, EndingRoute, ModelConfig, TalentRarity, WorldType } from '../types';
import { getWorldConfig, type TalentDef } from '../worldConfigs';
import { ENDING_CONFIGS } from './endingService';
import { MAX_ROUND, ENDING_COUNTDOWN, TIMEOUT_CONFIG } from '../config';
import { useGameStore } from '../store/useGameStore';

interface ChatCompletionPayload {
  message?: { content?: string; reasoning_content?: string };
  choices?: Array<{ message?: { content?: string; reasoning_content?: string } }>;
}

type FetchWithTimeoutOptions = RequestInit & { signal?: AbortSignal };

function getRequestTimeout(modelConfig: ModelConfig, kind: 'opening' | 'turn' | 'ending' | 'custom' | 'talent' = 'turn') {
  const isLocal = modelConfig.provider === 'ollama' || modelConfig.provider === 'lmstudio';
  const cfg = isLocal ? TIMEOUT_CONFIG.local : TIMEOUT_CONFIG.cloud;
  return cfg[kind] || cfg.turn;
}

function normalizeRarity(rarity: unknown): TalentRarity {
  return rarity === 'rare' || rarity === 'epic' || rarity === 'legendary' ? rarity : 'common';
}

/**
 * 截断对话历史，保留第一条（开场）+ 最近 maxMessages-1 条，
 * 避免 token 超限。
 */
function truncateHistory(
  history: Array<{ role: string; content: string }>,
  maxMessages: number = 20  // 保留最近20条消息（约10轮对话）
): Array<{ role: string; content: string }> {
  if (history.length <= maxMessages) return history;
  return [history[0], ...history.slice(-(maxMessages - 1))];
}

function tryParseJson(text: string): unknown {
  try { return JSON.parse(text); } catch { return null; }
}

function applyDeepSeekThinking(body: Record<string, unknown>, modelConfig: ModelConfig) {
  if (modelConfig.provider === 'deepseek' && modelConfig.thinkEnabled) {
    body.thinking = { type: 'enabled', budget_tokens: 4096 };
  }
}

function getResponseContent(data: ChatCompletionPayload): string {
  const msg = data.message || data.choices?.[0]?.message;
  return msg?.content || msg?.reasoning_content || '';
}

async function fetchWithTimeout(url: string, options: FetchWithTimeoutOptions, timeout = 600000) {
  const controller = new AbortController();
  const id = setTimeout(() => controller.abort(), timeout);
  try {
    const response = await fetch(url, {
      ...options,
      signal: controller.signal
    });
    clearTimeout(id);
    return response;
  } catch (e) {
    clearTimeout(id);
    throw e;
  }
}

export async function generateOpening(
  setup: GameSetup,
  customWorldConfig: CustomWorldConfig | null,
  modelConfig: ModelConfig
): Promise<LLMResponsePayload | null> {
  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const characterInfo = useGameStore.getState().characterInfo;
  const prompt = `你是文字RPG游戏的开场生成器。

【任务】
请创作一段极具沉浸感的开场白（约 400 字），并提供 3 个初始互动选项。
要求：
1. 叙事要有细节描写，分 2-3 个自然段。必须包含强烈的感官描写，描述角色出生的环境或当前所处的危机。
2. 必须严格依据角色的职业、背景等信息。
3. 必须严格遵循该世界的基调。

角色信息：
- 名字：${setup.playerName}
- 性别：${characterInfo?.gender || '未知'}
- 职业：${characterInfo?.playerClass || '未知'}
- 外貌：${characterInfo?.appearance || '未知'}
- 世界：${config.title} (${config.backstoryPrompt})
${setup.backstory ? `- 角色背景：${setup.backstory}` : ''}

请严格输出纯净的 JSON 格式，严禁任何解释性文字，严禁输出思考过程（Think）：
{
  "story_text": "沉浸式的开场叙述...",
  "random_event": { "triggered": false, "event_desc": "" },
  "score_changes": {},
  "breakthrough_flags": {},
  "is_dead_end": false,
  "next_options": [
    { "text": "选项1", "impact": {} },
    { "text": "选项2", "impact": {} },
    { "text": "选项3", "impact": {} }
  ]
}`;

  const requestBody: Record<string, unknown> = {
    model: modelConfig.modelName,
    messages: [{ role: 'user', content: prompt }],
    stream: false,
    temperature: 1.1,
  };

  if (modelConfig.provider === 'ollama') {
    requestBody.options = { temperature: 1.1, num_predict: 2048 };
  } else {
    requestBody.max_tokens = 2048;
    if (modelConfig.provider === 'deepseek') {
      requestBody.response_format = { type: 'json_object' };
    }
  }

  applyDeepSeekThinking(requestBody, modelConfig);

  let apiUrl = '/api/chat';
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };

  if (modelConfig.provider === 'ollama') {
    requestBody.base_url = modelConfig.baseUrl || '/api';
  } else {
    apiUrl = `${modelConfig.baseUrl}/chat/completions`;
    if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;
  }

  console.info('[LLM] generateOpening →', { provider: modelConfig.provider, model: modelConfig.modelName, apiUrl });
  try {
    const response = await fetchWithTimeout(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }, getRequestTimeout(modelConfig, 'opening'));

    if (!response.ok) {
      const errText = await response.text().catch(() => '');
      console.error('[LLM] generateOpening 接口返回非 2xx', { status: response.status, body: errText });
      return null;
    }
    const data = await response.json() as ChatCompletionPayload;
    const content = getResponseContent(data);
    const parsed = parseLLMResponse(content);
    if (!parsed) {
      console.warn('[LLM] generateOpening 解析失败，原始内容：', content);
    }
    return parsed;
  } catch (err) {
    console.error('[LLM] generateOpening 请求异常（网络/超时/CORS）', err);
    return null;
  }
}

function buildSystemPrompt(setup: GameSetup, talentDefs: TalentDef[], customWorldConfig: CustomWorldConfig | null, modelConfig: ModelConfig, roundCount?: number): string {
  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const characterInfo = useGameStore.getState().characterInfo;

  const talentsText = talentDefs.map(t => `- [${t.rarity}] ${t.name}: ${t.desc}`).join('\n');
  const narrativeStyle = modelConfig.narrativeLength === 'concise' ? '干练、充满打击感、快节奏' :
    modelConfig.narrativeLength === 'detailed' ? '细腻、充满氛围感、意识流、大量细节描写' : '平衡、节奏适中、强调代入感';

  const lengthRequirement = modelConfig.narrativeLength === 'concise' ? '控制在 150 字以内' :
    modelConfig.narrativeLength === 'detailed' ? '控制在 400 字以上' : '控制在 250 字左右';

  let prompt = `你是一个文字 RPG 游戏的叙述者。你正在为玩家续写他/她的冒险故事。

【核心指令】
1. **剧情推进**：基于玩家的最新行动，逻辑严密地描述结果。故事必须具有${narrativeStyle}，${lengthRequirement}。
2. **状态感知**：时刻注意 <CHARACTER_SHEET> 中的属性变化。
3. **随机性**：如果玩家的行为存在风险，请根据其对应的属性值判定成功或失败，并在 random_event 中体现。

<CHARACTER_SHEET>
- 姓名：${setup.playerName}
- 职业：${characterInfo?.playerClass || '未知'}
- 世界观：${config.title} - ${config.backstoryPrompt}
- 拥有天赋：
${talentsText || '无'}
</CHARACTER_SHEET>

<GAME_RULES>
1. 【绝对忠诚设定】：故事的展开、判定必须 100% 依据 <CHARACTER_SHEET>。
2. 【被动天赋生效】：如果玩家当前的危机恰好被其拥有的天赋克制，必须在剧情中主动提及该天赋。
3. 【选项生成强制规则】：返回的 3 个 next_options 中，必须至少有 1 个选项是直接利用玩家当前拥有的某个天赋的，该选项必须以 "[天赋名称]" 作为前缀。
4. 【严禁思考】：禁止输出思考过程（Think），必须直接返回纯净 JSON。
</GAME_RULES>

请严格按照以下 JSON 格式输出：
{
  "story_text": "...",
  "random_event": { "triggered": boolean, "event_desc": "..." },
  "score_changes": { "属性ID": 数值变动 },
  "breakthrough_flags": { "属性ID": boolean },
  "is_dead_end": boolean,
  "next_options": [
    { "text": "选项文本", "impact": { "属性ID": 预计变动 } }
  ]
}`;

  // 终局收束引导：当剩余轮数 <= ENDING_COUNTDOWN 时注入
  if (roundCount !== undefined && roundCount >= MAX_ROUND - ENDING_COUNTDOWN) {
    const remaining = MAX_ROUND - roundCount;
    if (remaining <= 0) {
      prompt += `\n\n【重要】冒险已到达最终回合。请为角色的旅程画上史诗般的句号，将 is_dead_end 设为 true。`;
    } else {
      prompt += `\n\n【重要】冒险即将在 ${remaining} 轮后结束。请逐步收束故事线，为角色的冒险旅程铺垫结局。在最后一轮，将 is_dead_end 设为 true。`;
    }
  }

  return prompt;
}

function buildPrompt(
  setup: GameSetup,
  attributes: DynamicAttribute[],
  talentDefs: TalentDef[],
  history: ChatMessage[],
  lastUserInput: string,
  modelConfig: ModelConfig,
  customWorldConfig: CustomWorldConfig | null,
  roundCount?: number
): string {
  const config = getWorldConfig(setup.worldType, customWorldConfig);

  const attrsText = attributes.map(attr => {
    const def = config.attributes.find(a => a.id === attr.id);
    return `${def?.name || attr.id}=${attr.value}`;
  }).join('、');

  const truncatedHistory = truncateHistory(history);
  const historyText = truncatedHistory.length > 0
    ? `对话历史：\n${truncatedHistory.map(m => `${m.role === 'user' ? '玩家' : '叙述者'}：${m.content}`).join('\n')}`
    : '尚无对话历史';

  const systemPrompt = buildSystemPrompt(setup, talentDefs, customWorldConfig, modelConfig, roundCount);

  return `${systemPrompt}\n\n<当前状态>\n${attrsText}\n</当前状态>\n\n${historyText}\n\n玩家行动：${lastUserInput}`;
}

export function parseLLMResponse(text: string): LLMResponsePayload | null {
  let jsonStr = text.trim();
  // 1. 剥离 think/thinking 标签
  jsonStr = jsonStr.replace(/<think>[\s\S]*?<\/think>/gi, '');
  jsonStr = jsonStr.replace(/<thinking>[\s\S]*?<\/thinking>/gi, '');

  // 2. 尝试直接 JSON.parse
  let parsed: Record<string, unknown> | null = tryParseJson(jsonStr) as Record<string, unknown> | null;

  // 3. 尝试提取 markdown 代码块中的 JSON
  if (!parsed) {
    const jsonMatch = jsonStr.match(/```(?:json)?\s*([\s\S]*?)```/);
    if (jsonMatch) parsed = tryParseJson(jsonMatch[1].trim()) as Record<string, unknown> | null;
  }

  // 4. 尝试提取第一个 { 到最后一个 } 之间的内容
  if (!parsed) {
    const start = jsonStr.indexOf('{');
    const end = jsonStr.lastIndexOf('}');
    if (start !== -1 && end > start) {
      parsed = tryParseJson(jsonStr.slice(start, end + 1)) as Record<string, unknown> | null;
    }
  }

  if (!parsed) {
    console.error(`[LLM Parse] Failed to parse response. First 500 chars: ${jsonStr.slice(0, 500)}`);
    return null;
  }

  // 5. 字段验证和降级填充
  const storyText = (parsed.story_text || parsed.narrative || parsed.text || '（叙事生成异常，请重试）') as string;

  let rawOptions = Array.isArray(parsed.next_options) ? parsed.next_options :
                   Array.isArray(parsed.options) ? parsed.options : [];
  // 兼容字符串选项
  let nextOptions = rawOptions
    .map((opt: unknown) => {
      if (typeof opt === 'string') return { text: opt, impact: {} };
      if (opt && typeof opt === 'object' && 'text' in opt) {
        return { text: (opt as { text: string }).text, impact: (opt as { impact?: Record<string, number> }).impact || {} };
      }
      return null;
    })
    .filter((opt: { text: string; impact: Record<string, number> } | null): opt is { text: string; impact: Record<string, number> } => opt !== null && !!opt.text);

  if (nextOptions.length === 0) {
    nextOptions = [{ text: '继续探索', impact: {} }];
  }

  const scoreChanges = (parsed.score_changes || parsed.attribute_changes || {}) as Record<string, number>;
  const randomEvent = (parsed.random_event || parsed.event || { triggered: false, event_desc: '' }) as { triggered: boolean; event_desc: string };
  const breakthroughFlags = (parsed.breakthrough_flags || parsed.breakthroughs || {}) as Record<string, boolean>;

  return {
    story_text: storyText,
    random_event: randomEvent,
    score_changes: scoreChanges,
    breakthrough_flags: breakthroughFlags,
    is_dead_end: Boolean(parsed.is_dead_end),
    next_options: nextOptions.slice(0, 3)
  };
}

export async function sendToLLM(
  setup: GameSetup,
  attributes: DynamicAttribute[],
  talentIds: string[],
  history: ChatMessage[],
  userInput: string,
  modelConfig: ModelConfig,
  customWorldConfig: CustomWorldConfig | null = null,
  eventInjection?: string
): Promise<LLMResponsePayload | null> {
  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const talentDefs = config.talents.filter(t => talentIds.includes(t.id));

  const roundCount = useGameStore.getState().roundCount;
  const prompt = buildPrompt(setup, attributes, talentDefs, history, userInput, modelConfig, customWorldConfig, roundCount);

  const messages: Array<{ role: string; content: string }> = [{ role: 'user', content: prompt }];
  if (eventInjection) {
    messages.push({ role: 'system', content: `【突发事件】${eventInjection}` });
  }

  const requestBody: Record<string, unknown> = {
    model: modelConfig.modelName,
    messages,
    stream: false,
    temperature: 1.2,
  };

  if (modelConfig.provider === 'ollama') {
    requestBody.options = { temperature: 1.1, num_predict: 1024 };
  } else {
    requestBody.max_tokens = 1024;
    if (modelConfig.provider === 'deepseek') {
      requestBody.response_format = { type: 'json_object' };
    }
  }

  applyDeepSeekThinking(requestBody, modelConfig);

  const apiUrl = modelConfig.provider === 'ollama' ? '/api/chat' : `${modelConfig.baseUrl}/chat/completions`;
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;

  try {
    const response = await fetchWithTimeout(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }, getRequestTimeout(modelConfig, 'turn'));

    if (!response.ok) return null;
    const data = await response.json() as ChatCompletionPayload;
    const content = getResponseContent(data);
    return parseLLMResponse(content);
  } catch {
    return null;
  }
}

export async function generateEnding(
  setup: GameSetup,
  attributes: DynamicAttribute[],
  talentIds: string[],
  _history: ChatMessage[],
  modelConfig: ModelConfig,
  customWorldConfig: CustomWorldConfig | null = null,
  endingRoute: EndingRoute = 'wanderer'
): Promise<{ title: string; comment: string } | null> {
  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const talentDefs = config.talents.filter(t => talentIds.includes(t.id));
  const talentNames = talentDefs.map(t => t.name);

  const attrsText = attributes.map(attr => {
    const def = config.attributes.find(a => a.id === attr.id);
    return `${def?.name || attr.id}=${attr.value}`;
  }).join('、');

  const characterInfo = useGameStore.getState().characterInfo;
  const prompt = `你是文字RPG游戏的结局生成器。

玩家信息：
- 姓名：${setup.playerName}
- 职业：${characterInfo?.playerClass || '未知'}
- 世界：${config.title}
- 天赋：${talentNames.join('、') || '无'}

最终属性：${attrsText}

结局方向：${ENDING_CONFIGS[endingRoute].promptHint}

请撰写一段史诗般的后记（约 200 字）。请像一位历史记录者一样，用深沉的语调总结玩家的这段旅程，重点描述他/她的最终数值是如何彻底改变了这个世界。称号和后记必须符合上述结局方向的风格。

输出有效的JSON格式：
{ "title": "称号", "comment": "后记" }`;

  const requestBody: Record<string, unknown> = {
    model: modelConfig.modelName,
    messages: [{ role: 'user', content: prompt }],
    stream: false,
    temperature: 1.2,
  };

  applyDeepSeekThinking(requestBody, modelConfig);

  const apiUrl = modelConfig.provider === 'ollama' ? '/api/chat' : `${modelConfig.baseUrl}/chat/completions`;
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;

  try {
    const response = await fetchWithTimeout(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }, getRequestTimeout(modelConfig, 'ending'));

    if (!response.ok) throw new Error(`HTTP ${response.status}`);
    const data = await response.json() as ChatCompletionPayload;
    const content = getResponseContent(data);

    const firstBrace = content.indexOf('{');
    const lastBrace = content.lastIndexOf('}');
    if (firstBrace !== -1) {
      const result = JSON.parse(content.substring(firstBrace, lastBrace + 1)) as { title?: string; comment?: string };
      return { title: result.title || '冒险者', comment: result.comment || '' };
    }
    return { title: '冒险者', comment: '你的旅程到此结束。' };
  } catch {
    return { title: '冒险者', comment: '你的旅程到此结束。' };
  }
}

export async function generateMoreTalents(
  worldType: WorldType,
  _existingTalents: TalentDef[],
  modelConfig: ModelConfig,
  count: number = 10,
  customWorldConfig: CustomWorldConfig | null = null
): Promise<TalentDef[]> {
  const config = getWorldConfig(worldType, customWorldConfig);

  const prompt = `你是一位文字 RPG 游戏数值策划。
当前世界观：${config.title} - ${config.backstoryPrompt}

现有天赋参考：
${config.talents.map(t => `- [${t.rarity}] ${t.name}: ${t.desc}`).join('\n')}

【任务】
请为该世界观再构思 ${count} 个全新的专属天赋。输出 JSON 数组。`;

  const requestBody: Record<string, unknown> = {
    model: modelConfig.modelName,
    messages: [{ role: 'user', content: prompt }],
    stream: false
  };

  applyDeepSeekThinking(requestBody, modelConfig);

  const apiUrl = modelConfig.provider === 'ollama' ? '/api/chat' : `${modelConfig.baseUrl}/chat/completions`;
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;

  try {
    const response = await fetchWithTimeout(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }, getRequestTimeout(modelConfig, 'talent'));

    if (!response.ok) return [];
    const data = await response.json() as ChatCompletionPayload;
    const content = getResponseContent(data);

    const firstBracket = content.indexOf('[');
    const lastBracket = content.lastIndexOf(']');
    if (firstBracket === -1) return [];

    const parsed = JSON.parse(content.substring(firstBracket, lastBracket + 1)) as Array<Partial<CustomWorldTalent> & { description?: string; rarity?: string }>;
    return parsed.map((t, i: number) => ({
      id: t.id || `gen_${Date.now()}_${i}`,
      name: t.name || '未知天赋',
      desc: t.desc || t.description || '',
      icon: t.icon || '✨',
      rarity: normalizeRarity(t.rarity?.toLowerCase()),
    }));
  } catch {
    return [];
  }
}

export async function parseCustomWorld(userText: string, modelConfig: ModelConfig) {
  const prompt = `你是一位 RPG 策划。请将用户输入的世界设定转化为 JSON。
  {
    "title": "世界名",
    "theme": "主题描述",
    "attributes": {
      "survival": { "name": "生命", "icon": "❤️", "color": "#ff0000" },
      "core": { "name": "能量", "icon": "⚡", "color": "#0000ff" },
      "social": { "name": "魅力", "icon": "✨", "color": "#00ff00" },
      "resource": { "name": "金钱", "icon": "💰", "color": "#ffff00" }
    },
    "talentPool": [{ "name": "天赋1", "desc": "效果", "rarity": "common" }]
  }
  
  设定：${userText}`;

  const requestBody: Record<string, unknown> = {
    model: modelConfig.modelName,
    messages: [{ role: 'user', content: prompt }],
    stream: false
  };

  applyDeepSeekThinking(requestBody, modelConfig);

  const apiUrl = modelConfig.provider === 'ollama' ? '/api/chat' : `${modelConfig.baseUrl}/chat/completions`;
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;

  try {
    const response = await fetchWithTimeout(
      apiUrl,
      { method: 'POST', headers, body: JSON.stringify(requestBody) },
      getRequestTimeout(modelConfig, 'custom')
    );
    const data = await response.json() as ChatCompletionPayload;
    const content = getResponseContent(data);

    const firstBrace = content.indexOf('{');
    const lastBrace = content.lastIndexOf('}');
    if (firstBrace === -1) return null;
    const jsonStr = content.substring(firstBrace, lastBrace + 1);
    const parsed = JSON.parse(jsonStr) as {
      id?: string;
      title: string;
      theme?: string;
      attributes: Partial<Record<'survival' | 'core' | 'social' | 'resource', Record<string, unknown>>>;
      talentPool?: Array<Partial<CustomWorldTalent> & { description?: string }>;
    };

    return {
      id: 'custom_world' as const,
      title: parsed.title,
      theme: parsed.theme || '',
      attributes: {
        survival: { id: 'survival', name: '体力', icon: '❤️', max: 10, color: '#ef4444', ...parsed.attributes.survival },
        core: { id: 'core', name: '魔力', icon: '💫', max: 10, color: '#3b82f6', ...parsed.attributes.core },
        social: { id: 'social', name: '声望', icon: '⭐', max: 10, color: '#f59e0b', ...parsed.attributes.social },
        resource: { id: 'resource', name: '财富', icon: '💰', max: 10, color: '#10b981', ...parsed.attributes.resource },
      },
      talentPool: (parsed.talentPool || []).map((t, i: number) => ({
        id: t.id || `t${i + 1}`,
        name: t.name || `天赋${i + 1}`,
        desc: t.desc || t.description || '',
        icon: t.icon || '✨',
        rarity: normalizeRarity(t.rarity?.toLowerCase()),
      })),
    };
  } catch {
    return null;
  }
}
