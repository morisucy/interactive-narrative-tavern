import type { CustomWorldConfig, WorldType } from './types';

export type TalentRarity = 'common' | 'rare' | 'epic' | 'legendary';

export interface AttributeDef {
  id: string;
  name: string;
  max: number;
  icon: string;
  color: string;
}

export interface TalentDef {
  id: string;
  name: string;
  desc: string;
  icon: string;
  rarity: TalentRarity;
}

export interface WorldConfig {
  type: WorldType;
  title: string;
  desc: string;
  color: string;
  attributes: AttributeDef[];
  talents: TalentDef[];
  backstoryPrompt: string;
  terminology: {
    attrOverclock: string;
    talentSystem: string;
    rerollAction: string;
    startAction: string;
    loadingText: string;
    initStatusText: string;
  };
}

const attrColors: Record<string, string> = {
  hp: '#ef4444',
  mp: '#8b5cf6',
  mana: '#8b5cf6',
  energy: '#f59e0b',
  radiation: '#22c55e',
  san: '#8b5cf6',
  stress: '#f59e0b',
  charm: '#ec4899',
  charisma: '#ec4899',
  street_cred: '#10b981',
  intimidation: '#ef4444',
  fame: '#fbbf24',
  leadership: '#ec4899',
  deception: '#6b7280',
  stamina: '#f59e0b',
  implant_load: '#8b5cf6',
  mutation: '#22c55e',
  steam: '#b45309',
  reputation: '#10b981',
  gold: '#f59e0b',
  credits: '#f59e0b',
  bottlecaps: '#22c55e',
  supplies: '#f59e0b',
  cash: '#f59e0b',
  gears: '#b45309',
  dollars: '#f59e0b',
  funds: '#f59e0b',
};

function getAttrColor(id: string): string {
  return attrColors[id] || '#9ca3af';
}

export const RARITY_CONFIG: Record<TalentRarity, { label: string; color: string; glow: string }> = {
  common: { label: '普通', color: '#9ca3af', glow: '' },
  rare: { label: '稀有', color: '#3b82f6', glow: 'shadow-[0_0_10px_rgba(59,130,246,0.3)]' },
  epic: { label: '史诗', color: '#a855f7', glow: 'shadow-[0_0_15px_rgba(168,85,247,0.5)]' },
  legendary: { label: '传说', color: '#fbbf24', glow: 'shadow-[0_0_20px_rgba(250,204,21,0.8)] animate-pulse' },
};

// 颜色转换工具，用于提取 RGB 数值给 CSS 变量使用
export function hexToRgbStr(hex: string): string {
  const result = /^#?([a-f\d]{2})([a-f\d]{2})([a-f\d]{2})$/i.exec(hex);
  return result 
    ? `${parseInt(result[1], 16)}, ${parseInt(result[2], 16)}, ${parseInt(result[3], 16)}` 
    : '236, 72, 153';
}

export const WORLD_CONFIGS: Record<WorldType, WorldConfig> = {
  fantasy: {
    type: 'fantasy',
    title: '古典奇幻',
    desc: '魔法与剑的世界',
    color: '#f59e0b',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'mp', name: '魔力值', max: 10, icon: '💎', color: getAttrColor('mp') },
      { id: 'charm', name: '魅力值', max: 10, icon: '✨', color: getAttrColor('charm') },
      { id: 'gold', name: '金币', max: 10, icon: '💰', color: getAttrColor('gold') },
    ],
    talents: [
      { id: 'lucky', name: '天选之人', desc: '判定时骰子运气更好，随机事件偏向有利结果', icon: '🎲', rarity: 'common' },
      { id: 'iron_will', name: '钢铁意志', desc: '面对精神压迫时抗性提升，不易被恐吓', icon: '🛡️', rarity: 'common' },
      { id: 'eagle_eye', name: '鹰眼', desc: '观察与感知判定获得优势，细节无所遁形', icon: '🦅', rarity: 'common' },
      { id: 'swift_blade', name: '迅捷之刃', desc: '先手判定占优，近战攻击速度提升', icon: '⚡', rarity: 'rare' },
      { id: 'battle_master', name: '战斗大师', desc: '徒手和近战伤害提升，格斗判定有优势', icon: '⚔️', rarity: 'rare' },
      { id: 'nature_bond', name: '自然契约', desc: '在野外环境中体力恢复加快，动植物不主动敌视', icon: '🌿', rarity: 'rare' },
      { id: 'arcane_affinity', name: '奥术亲和', desc: '天生对魔法元素敏感，施法消耗降低', icon: '🔮', rarity: 'epic' },
      { id: 'dragon_blood', name: '龙裔血脉', desc: '威压判定自带优势，免疫普通火焰伤害', icon: '🐉', rarity: 'epic' },
      { id: 'fate_weaver', name: '命运织者', desc: '每场冒险中可将一次失败的判定改为成功，仅一次', icon: '🕸️', rarity: 'legendary' },
      { id: 'magic_origin', name: '魔法本源', desc: '你就是魔法的化身，任何法术对你而言不过是呼吸', icon: '🌟', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Classical fantasy world: realm rises and falls, dragons and dungeons, heroes and evils.',
    terminology: {
      attrOverclock: '神性加冕',
      talentSystem: '天赋异能',
      rerollAction: '祈求神启',
      startAction: '开启征程',
      loadingText: '正在编织命运之线...',
      initStatusText: '正在编织降生点...',
    }
  },

  cyberpunk: {
    type: 'cyberpunk',
    title: '赛博朋克',
    desc: '高科技与低生活并存',
    color: '#8b5cf6',
    attributes: [
      { id: 'hp', name: '体力', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'implant_load', name: '义体负荷', max: 10, icon: '🦾', color: getAttrColor('implant_load') },
      { id: 'street_cred', name: '街头声望', max: 10, icon: '🎧', color: getAttrColor('street_cred') },
      { id: 'credits', name: '信用点', max: 10, icon: '💳', color: getAttrColor('credits') },
    ],
    talents: [
      { id: 'night_eyes', name: '夜视眼', desc: '在黑暗中视物不受惩罚，霓虹灯下洞察力增强', icon: '👁️', rarity: 'common' },
      { id: 'street_rat', name: '街头耗子', desc: '在小巷和贫民窟中移动速度更快，不易被追踪', icon: '🐀', rarity: 'common' },
      { id: 'data_miner', name: '数据矿工', desc: '更容易从废弃终端或电子设备中提取有价值的信息', icon: '💾', rarity: 'common' },
      { id: 'smooth_talker', name: '交际花', desc: '商业谈判和贿赂更容易成功，能降低义体价格', icon: '💬', rarity: 'rare' },
      { id: 'chrome_body', name: '强化义体', desc: '肉体强度提升，负重能力增加，近战伤害微升', icon: '🦿', rarity: 'rare' },
      { id: 'reflex_booster', name: '反应神经超频', desc: '枪战中先发制人，闪避率显著提升', icon: '⚡', rarity: 'rare' },
      { id: 'netrunner', name: '网络潜行', desc: '入侵系统时不易被发现，骇客判定极大优势', icon: '🌐', rarity: 'epic' },
      { id: 'black_market_vip', name: '黑市贵宾', desc: '能买到稀有的军用级装备，且总能拿到内部折扣', icon: '💎', rarity: 'epic' },
      { id: 'ghost_in_shell', name: '攻壳机动', desc: '免疫绝大多数针对心智的黑客攻击，肉体受损可临时忽略', icon: '👻', rarity: 'legendary' },
      { id: 'cybergod', name: '赛博神明', desc: '你已经超越了人类的极限，是机械与意识的最终形态', icon: '🤖', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Cyberpunk world: high tech, low life. Megacorp control, net hackers in neon lights.',
    terminology: {
      attrOverclock: '属性超频',
      talentSystem: '神经植入物',
      rerollAction: '重构基因序列',
      startAction: '开始潜入',
      loadingText: 'NEURAL LINK SYNCING',
      initStatusText: '正在初始化降生点...',
    }
  },

  wasteland: {
    type: 'wasteland',
    title: '废土末日',
    desc: '资源匮乏，辐射横行',
    color: '#ef4444',
    attributes: [
      { id: 'hp', name: '体能', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'radiation', name: '辐射感染度', max: 10, icon: '☢️', color: getAttrColor('radiation') },
      { id: 'intimidation', name: '威慑力', max: 10, icon: '💪', color: getAttrColor('intimidation') },
      { id: 'bottlecaps', name: '瓶盖', max: 10, icon: '🧪', color: getAttrColor('bottlecaps') },
    ],
    talents: [
      { id: 'camouflage', name: '废土伪装', desc: '在废墟中更易隐藏，不易被掠夺者或变异生物发现', icon: '🥷', rarity: 'common' },
      { id: 'iron_stomach', name: '铁胃', desc: '食用受辐射污染的食物和水时，副作用大幅降低', icon: '🥫', rarity: 'common' },
      { id: 'scout', name: '探路者', desc: '在荒原上行进时，发现陷阱和伏击的概率提升', icon: '👣', rarity: 'common' },
      { id: 'scavenger', name: '拾荒专家', desc: '探索废墟时更容易找到好东西，能拆解废品', icon: '🔍', rarity: 'rare' },
      { id: 'smooth_talker', name: '交际手腕', desc: '在废土交易时更有优势，容易说服中立NPC', icon: '🤝', rarity: 'rare' },
      { id: 'rad_resistant', name: '辐射抗性', desc: '暴露在辐射区时受到的持续伤害减半', icon: '🛡️', rarity: 'rare' },
      { id: 'mutation_control', name: '变异控制', desc: '获得某种变异能力且能自由控制，无负面效果', icon: '🧬', rarity: 'epic' },
      { id: 'wasteland_medic', name: '废土医生', desc: '能用最简陋的材料制作强力医疗品，治疗效果翻倍', icon: '💉', rarity: 'epic' },
      { id: 'lone_wanderer', name: '孤独行者', desc: '单人行动时所有基础属性获得全方位提升', icon: '🚶', rarity: 'legendary' },
      { id: 'apocalypse_king', name: '废土之王', desc: '整个废土都将是你的领地，无人敢直视你的双眼', icon: '👑', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Wasteland apocalypse world: scarce resources, radiation, humans struggling in ruins.',
    terminology: {
      attrOverclock: '生存进化',
      talentSystem: '辐射突变',
      rerollAction: '重新筛选基因',
      startAction: '踏入荒原',
      loadingText: '正在扫描生存环境...',
      initStatusText: '正在搜寻生存点...',
    }
  },

  scifi: {
    type: 'scifi',
    title: '科幻太空',
    desc: '星际旅行与探索',
    color: '#10b981',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'energy', name: '能量值', max: 10, icon: '⚡', color: getAttrColor('energy') },
      { id: 'fame', name: '星际名望', max: 10, icon: '🌟', color: getAttrColor('fame') },
      { id: 'credits', name: '星际信用', max: 10, icon: '💎', color: getAttrColor('credits') },
    ],
    talents: [
      { id: 'lucky', name: '幸运星', desc: '随机事件更有利，陨石总是擦肩而过', icon: '⭐', rarity: 'common' },
      { id: 'zero_g_adap', name: '无重力适应', desc: '在零重力环境中行动自如，甚至能获得战斗优势', icon: '🧑‍🚀', rarity: 'common' },
      { id: 'alien_linguist', name: '星际翻译家', desc: '能快速理解未知的异星语言，社交检定有优势', icon: '🗣️', rarity: 'common' },
      { id: 'pilot', name: '王牌飞行员', desc: '驾驶飞船和载具时更有优势，规避动作无懈可击', icon: '🚀', rarity: 'rare' },
      { id: 'engineer', name: '工程师', desc: '修理和改造设备时更有优势，能临场组装道具', icon: '🔧', rarity: 'rare' },
      { id: 'laser_precision', name: '激光准度', desc: '使用能量武器时射击精度极高', icon: '🎯', rarity: 'rare' },
      { id: 'hacker', name: '黑客', desc: '入侵星际网络更容易，能轻易越过高级防火墙', icon: '💻', rarity: 'epic' },
      { id: 'psionic_latent', name: '灵能觉醒', desc: '拥有微弱的灵能，能感知危险或短距离隔空取物', icon: '🔮', rarity: 'epic' },
      { id: 'time_anomaly', name: '时空异常者', desc: '你能轻微干涉时间流，在致命危机前倒转几秒钟', icon: '⏳', rarity: 'legendary' },
      { id: 'galaxy_god', name: '银河系主宰', desc: '你是星际文明的最终形态，整个星带都在你掌控之中', icon: '🌌', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Sci-fi space world: interstellar travel, star empires, alien civilizations, cosmos mysteries.',
    terminology: {
      attrOverclock: '维度跃迁',
      talentSystem: '星际义肢',
      rerollAction: '刷新量子概率',
      startAction: '跃迁启动',
      loadingText: '正在计算轨道参数...',
      initStatusText: '正在锁定降落坐标...',
    }
  },

  post_apocalyptic: {
    type: 'post_apocalyptic',
    title: '后启示录',
    desc: '文明遗迹中的新秩序',
    color: '#6b7280',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'mutation', name: '变异度', max: 10, icon: '🧬', color: getAttrColor('mutation') },
      { id: 'leadership', name: '领导力', max: 10, icon: '👑', color: getAttrColor('leadership') },
      { id: 'supplies', name: '物资', max: 10, icon: '📦', color: getAttrColor('supplies') },
    ],
    talents: [
      { id: 'survivalist', name: '生存专家', desc: '在野外更容易找到食物和水源，营地休息恢复更多', icon: '🏕️', rarity: 'common' },
      { id: 'ruin_runner', name: '遗迹跑者', desc: '在复杂的地形中移动不受阻碍', icon: '🏃', rarity: 'common' },
      { id: 'craftsman', name: '土制工匠', desc: '能用破铜烂铁拼凑出实用的临时武器或工具', icon: '🔨', rarity: 'common' },
      { id: 'trader', name: '交易高手', desc: '贸易时更容易获得好价格，NPC初始好感度高', icon: '💰', rarity: 'rare' },
      { id: 'tamer', name: '废土驯兽师', desc: '能安抚甚至驯服变异的野兽为你作战', icon: '🐕', rarity: 'rare' },
      { id: 'immune_system', name: '铁人免疫', desc: '对大部分疾病和毒素具有极高抗性', icon: '🛡️', rarity: 'rare' },
      { id: 'mutation_control', name: '变异控制', desc: '变异带来的负面效果降低，并能开发出特殊能力', icon: '🧪', rarity: 'epic' },
      { id: 'wagon_master', name: '商队领袖', desc: '领导群体时能赋予队友士气加成，旅行更安全', icon: '🛒', rarity: 'epic' },
      { id: 'prophet_of_ruin', name: '废墟先知', desc: '你总能神奇地预感到灾难降临或发现隐藏的避难所', icon: '👁️', rarity: 'legendary' },
      { id: 'new_order', name: '新秩序之主', desc: '你是废土新文明的缔造者，历史将由你书写', icon: '🏛️', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Post-apocalyptic world: civilization ruins, new orders rising from ashes.',
    terminology: {
      attrOverclock: '残骸重构',
      talentSystem: '遗迹插件',
      rerollAction: '挖掘新的可能性',
      startAction: '离开避难所',
      loadingText: '正在探测地表活动...',
      initStatusText: '正在清理出口障碍...',
    }
  },

  urban_fantasy: {
    type: 'urban_fantasy',
    title: '都市奇幻',
    desc: '现代都市的隐藏面',
    color: '#ec4899',
    attributes: [
      { id: 'hp', name: '生命力', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'mana', name: '灵力', max: 10, icon: '✨', color: getAttrColor('mana') },
      { id: 'charm', name: '魅力', max: 10, icon: '💫', color: getAttrColor('charm') },
      { id: 'cash', name: '现金', max: 10, icon: '💵', color: getAttrColor('cash') },
    ],
    talents: [
      { id: 'medium', name: '通灵师', desc: '可以和灵魂交流，在涉及灵异的判定中获得额外信息', icon: '👻', rarity: 'common' },
      { id: 'urban_parkour', name: '城市跑酷', desc: '在复杂的都市地形中移动自如，闪避率提升', icon: '🏙️', rarity: 'common' },
      { id: 'techno_mage', name: '科技法师', desc: '能将魔法与电子设备结合，入侵电子门锁有加成', icon: '📱', rarity: 'common' },
      { id: 'werewolf_senses', name: '狼人感知', desc: '嗅觉和听觉极其敏锐，能看穿谎言和隐形', icon: '🐺', rarity: 'rare' },
      { id: 'vampire_reflex', name: '吸血鬼反应', desc: '反应速度超越人类极限，格斗判定极高优势', icon: '🧛', rarity: 'rare' },
      { id: 'shadow_step', name: '影步', desc: '能在阴影中短距离传送，潜行时几乎无法被发现', icon: '👤', rarity: 'rare' },
      { id: 'spell_slinger', name: '咒语使者', desc: '施法消耗降低，能瞬间释放中阶法术', icon: '🔮', rarity: 'epic' },
      { id: 'ancient_blood', name: '远古之血', desc: '你继承了古老族群的力量，魔力恢复速度倍增', icon: '🩸', rarity: 'epic' },
      { id: 'god_speaker', name: '神谕者', desc: '你听到了诸神的低语，他们的力量为你所用', icon: '✧', rarity: 'legendary' },
      { id: 'chaos_master', name: '混沌大师', desc: '都市的表世界与里世界都在你一念之间', icon: '🌙', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Urban fantasy world: hidden magical layer beneath modern city life.',
    terminology: {
      attrOverclock: '灵力爆发',
      talentSystem: '契约印记',
      rerollAction: '改变因果律',
      startAction: '推开里世界之门',
      loadingText: '正在连接以太网络...',
      initStatusText: '正在定位空间裂隙...',
    }
  },

  steampunk: {
    type: 'steampunk',
    title: '蒸汽朋克',
    desc: '维多利亚时代的机械浪漫',
    color: '#b45309',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'steam', name: '蒸汽量', max: 10, icon: '💨', color: getAttrColor('steam') },
      { id: 'reputation', name: '声望', max: 10, icon: '🎩', color: getAttrColor('reputation') },
      { id: 'gears', name: '齿轮币', max: 10, icon: '⚙️', color: getAttrColor('gears') },
    ],
    talents: [
      { id: 'inventor', name: '发明家', desc: '可以发明新装置，在修理和改造判定中获益', icon: '🔩', rarity: 'common' },
      { id: 'clockwork_heart', name: '发条心脏', desc: '体能消耗降低，不易感到疲劳', icon: '❤️', rarity: 'common' },
      { id: 'brass_eye', name: '黄铜之眼', desc: '能看透机械构造的弱点，增加破甲伤害', icon: '👁️', rarity: 'common' },
      { id: 'steam_engineer', name: '蒸汽技师', desc: '修理和改造蒸汽机械更有优势，能超频运作设备', icon: '🔧', rarity: 'rare' },
      { id: 'alchemist', name: '炼金术士', desc: '能配置各种功效的药剂，环境检定有优势', icon: '🧪', rarity: 'rare' },
      { id: 'gentleman_rogue', name: '绅士雅贼', desc: '社交和潜行检定获得加成，具有极高的魅力', icon: '🎩', rarity: 'rare' },
      { id: 'airship_pilot', name: '飞艇驾驶员', desc: '驾驶飞行器时不容易坠机，空战检定极高优势', icon: '🎈', rarity: 'epic' },
      { id: 'tesla_coil', name: '特斯拉线圈', desc: '能操控微弱的电流进行防御或攻击', icon: '⚡', rarity: 'epic' },
      { id: 'steam_god', name: '蒸汽之神', desc: '你就是蒸汽文明的最终形态，所有机械为你臣服', icon: '⚙️', rarity: 'legendary' },
      { id: 'time_master', name: '时空大师', desc: '掌握了穿梭时空的奥秘，过去与未来尽在掌控', icon: '⏱️', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Steampunk world: Victorian era mechanical romance, coal-powered machinery.',
    terminology: {
      attrOverclock: '核心增压',
      talentSystem: '齿轮构造',
      rerollAction: '调整精密发条',
      startAction: '锅炉点火',
      loadingText: '正在预热蒸汽锅炉...',
      initStatusText: '正在构建活塞压力...',
    }
  },

  horror: {
    type: 'horror',
    title: '恐怖生存',
    desc: '黑暗中潜伏的恐惧',
    color: '#991b1b',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'san', name: '理智值', max: 10, icon: '🧠', color: getAttrColor('san') },
      { id: 'deception', name: '伪装口才', max: 10, icon: '🎭', color: getAttrColor('deception') },
      { id: 'funds', name: '调查资金', max: 10, icon: '💵', color: getAttrColor('funds') },
    ],
    talents: [
      { id: 'survivor', name: '幸存者直觉', desc: '逃脱判定更有优势，能预感到即将到来的危险', icon: '🏃', rarity: 'common' },
      { id: 'occult_investigator', name: '神秘学调查员', desc: '搜索线索时更有效率，对符文有天然理解', icon: '🔍', rarity: 'common' },
      { id: 'gravedigger', name: '掘墓人', desc: '面对尸体和亡灵时精神抗性提升', icon: '⚰️', rarity: 'common' },
      { id: 'eldritch_knowledge', name: '异界知识', desc: '理解异界存在时理智损失减少，能辨识古神语', icon: '📚', rarity: 'rare' },
      { id: 'silver_bullet', name: '银弹专家', desc: '针对诅咒和黑暗生物的伤害大幅提升', icon: '🔫', rarity: 'rare' },
      { id: 'unyielding_spirit', name: '不屈灵魂', desc: '濒死判定获得巨大加成，极难被彻底摧毁', icon: '✨', rarity: 'rare' },
      { id: 'exorcist', name: '驱魔人', desc: '对超自然生物伤害更高，能释放净化力场', icon: '✝️', rarity: 'epic' },
      { id: 'dream_walker', name: '入梦者', desc: '能干涉他人的梦境，或在虚实之间穿梭', icon: '🌙', rarity: 'epic' },
      { id: 'cthulhu_blood', name: '克苏鲁血脉', desc: '你拥有古老存在的力量，理智与疯狂并存', icon: '🐙', rarity: 'legendary' },
      { id: 'fearless', name: '恐惧化身', desc: '你即是恐惧本身，任何生物见到你都会颤抖', icon: '💀', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Horror survival world: fear lurking in darkness, eldritch horrors awake.',
    terminology: {
      attrOverclock: '疯狂意志',
      talentSystem: '古神寄生',
      rerollAction: '直视不可知物',
      startAction: '深入黑暗',
      loadingText: '正在聆听旧日低语...',
      initStatusText: '正在凝视深渊...',
    }
  },

  western: {
    type: 'western',
    title: '荒野西部',
    desc: '枪火与自由的边疆',
    color: '#92400e',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'stamina', name: '耐力', max: 10, icon: '🤠', color: getAttrColor('stamina') },
      { id: 'charisma', name: '个人魅力', max: 10, icon: '🌵', color: getAttrColor('charisma') },
      { id: 'dollars', name: '美元', max: 10, icon: '💵', color: getAttrColor('dollars') },
    ],
    talents: [
      { id: 'gambler', name: '赌徒直觉', desc: '赌博和判定时运气更好，擅长计算概率', icon: '🎰', rarity: 'common' },
      { id: 'tracking', name: '追踪术', desc: '在荒野中搜寻猎物或逃犯时获得优势', icon: '🐕', rarity: 'common' },
      { id: 'outlaw', name: '无法无天', desc: '在非法地带行事更自如，威胁判定有加成', icon: '⛓️', rarity: 'common' },
      { id: 'horse_rider', name: '马术师', desc: '骑马时移动和战斗更有优势，坐骑更耐跑', icon: '🐎', rarity: 'rare' },
      { id: 'steady_hand', name: '稳健之手', desc: '远程武器射击精度提升，不受移动干扰', icon: '🎯', rarity: 'rare' },
      { id: 'bounty_hunter', name: '赏金猎人', desc: '针对特定目标的追踪和捕获判定更易成功', icon: '🤠', rarity: 'rare' },
      { id: 'quick_draw', name: '快速拔枪', desc: '先手攻击判定有绝对优势，拔枪速度无人能及', icon: '🔫', rarity: 'epic' },
      { id: 'gold_fever', name: '淘金热', desc: '总能神奇地发现隐藏的财宝或矿脉', icon: '💰', rarity: 'epic' },
      { id: 'legendary_shooter', name: '传奇枪手', desc: '你的枪法已是传说，整个西部都在你的阴影下', icon: '🌵', rarity: 'legendary' },
      { id: 'land_king', name: '西部之王', desc: '从现在起，这片土地只属于你一人', icon: '👑', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Wild west world: guns, freedom and frontier spirit.',
    terminology: {
      attrOverclock: '左轮狂热',
      talentSystem: '边疆勋章',
      rerollAction: '重新发牌',
      startAction: '策马奔腾',
      loadingText: '正在装填弹药...',
      initStatusText: '正在搜寻最近的酒馆...',
    }
  },

  noir: {
    type: 'noir',
    title: '黑色电影',
    desc: '霓虹灯下的罪恶',
    color: '#f8fafc',
    attributes: [
      { id: 'hp', name: '生命值', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'stress', name: '压力值', max: 10, icon: '🚬', color: getAttrColor('stress') },
      { id: 'charm', name: '魅力值', max: 10, icon: '🎩', color: getAttrColor('charm') },
      { id: 'cash', name: '现金', max: 10, icon: '💰', color: getAttrColor('cash') },
    ],
    talents: [
      { id: 'smooth_talker', name: '油嘴滑舌', desc: '说谎和掩饰时更难被识破，擅长套近乎', icon: '🗣️', rarity: 'common' },
      { id: 'night_owl', name: '暗夜猫头鹰', desc: '在深夜行动时精神头更足，观察力提升', icon: '🦉', rarity: 'common' },
      { id: 'lockpicker', name: '撬锁专家', desc: '面对绝大多数物理门锁都能轻松破解', icon: '🔓', rarity: 'common' },
      { id: 'street_smart', name: '街头智慧', desc: '能快速识破各种骗局和陷阱', icon: '🕶️', rarity: 'rare' },
      { id: 'shadow_stalker', name: '暗影跟踪者', desc: '跟踪他人时几乎不会引起怀疑', icon: '👣', rarity: 'rare' },
      { id: 'femme_fatale', name: '致命诱惑', desc: '针对异性的魅力检定获得极大优势', icon: '💋', rarity: 'rare' },
      { id: 'private_detective', name: '私家侦探', desc: '调查线索时更有优势，能从微小细节还原真相', icon: '🔎', rarity: 'epic' },
      { id: 'gang_contact', name: '黑帮关系', desc: '更容易获取黑帮情报，在地下世界受保护', icon: '📝', rarity: 'epic' },
      { id: 'crime_lord', name: '犯罪大师', desc: '整个城市的黑暗势力都在你掌控之中', icon: '🎩', rarity: 'legendary' },
      { id: 'shadow_god', name: '暗影之神', desc: '没有人知道你是谁，但所有人都畏惧你', icon: '🌑', rarity: 'legendary' },
    ],
    backstoryPrompt: 'Film noir world: crime hides beneath neon lights, moral ambiguity reigns.',
    terminology: {
      attrOverclock: '冷酷直觉',
      talentSystem: '街头情报',
      rerollAction: '推翻供词',
      startAction: '步入雨夜',
      loadingText: '正在寻找蛛丝马迹...',
      initStatusText: '正在收集秘密档案...',
    }
  },
  custom_world: {
    type: 'custom_world',
    title: '自定义世界',
    desc: '由玩家与模型共同生成的世界',
    color: '#a855f7',
    attributes: [
      { id: 'survival', name: '体力', max: 10, icon: '❤️', color: getAttrColor('hp') },
      { id: 'core', name: '核心', max: 10, icon: '⚡', color: getAttrColor('energy') },
      { id: 'social', name: '声望', max: 10, icon: '✨', color: getAttrColor('charisma') },
      { id: 'resource', name: '资源', max: 10, icon: '💰', color: getAttrColor('credits') },
    ],
    talents: [
      { id: 'adapt', name: '即兴生存', desc: '面对未知设定时，你总能快速抓住生机。', icon: '🧭', rarity: 'common' },
      { id: 'improvise', name: '临场发挥', desc: '资源不足时也能拼出一条路。', icon: '🛠️', rarity: 'rare' },
      { id: 'rewrite', name: '改写设定', desc: '你会在关键节点影响这个新世界的规则。', icon: '🌌', rarity: 'epic' },
    ],
    backstoryPrompt: 'A player-defined setting full of unknown rules, emergent factions, and improvised myth.',
    terminology: {
      attrOverclock: '自定义构筑',
      talentSystem: '世界适配',
      rerollAction: '重写可能性',
      startAction: '踏入新世界',
      loadingText: '正在适配未知设定...',
      initStatusText: '正在生成世界入口...',
    }
  },
};

export function getWorldConfig(worldType: WorldType, customConfig?: CustomWorldConfig | null): WorldConfig {
  if (worldType === 'custom_world' && customConfig) {
    return {
      type: 'custom_world',
      title: customConfig.title,
      desc: customConfig.theme || '自定义世界',
      color: customConfig.attributes.core.color,
      attributes: [
        customConfig.attributes.survival,
        customConfig.attributes.core,
        customConfig.attributes.social,
        customConfig.attributes.resource,
      ],
      talents: customConfig.talentPool.map((talent) => ({
        id: talent.id,
        name: talent.name,
        desc: talent.desc,
        icon: talent.icon || '✨',
        rarity: talent.rarity,
      })),
      backstoryPrompt: customConfig.theme || customConfig.title,
      terminology: {
        attrOverclock: '自定义构筑',
        talentSystem: '世界适配',
        rerollAction: '重写可能性',
        startAction: '踏入新世界',
        loadingText: '正在适配未知设定...',
        initStatusText: '正在生成世界入口...',
      }
    };
  }
  return WORLD_CONFIGS[worldType] || WORLD_CONFIGS.fantasy;
}

export function getAttrRank(val: number) {
  if (val <= 3) return { label: '较弱', color: '#94a3b8' };
  if (val <= 6) return { label: '普通', color: '#10b981' };
  if (val <= 8) return { label: '优秀', color: '#3b82f6' };
  if (val <= 10) return { label: '巅峰', color: '#f59e0b' };
  return { label: '突破', color: '#ef4444' };
}

export function getAttrDesc(name: string, val: number) {
  if (val <= 3) return `当前${name}处于初级阶段，仍需磨炼。`;
  if (val <= 6) return `${name}表现平稳，足以应对日常挑战。`;
  if (val <= 8) return `${name}出类拔萃，已是行业佼佼者。`;
  if (val <= 10) return `${name}已臻化境，凡人难以企及。`;
  return `超越极限的${name}，你已踏入神之领域。`;
}

// 保底系统配置
export const PITY_CONFIG = {
  softPityThreshold: 5,       // 小保底：5次无传说后概率递增
  hardPityThreshold: 10,      // 大保底：10次后必出传说
  baseLegendaryRate: 0.01,    // 基础传说概率 1%
  rateIncreasePerPity: 0.09,  // 每欠一次增加 9%
};

export const RARITY_RATES = {
  common: 0.70,
  rare: 0.20,
  epic: 0.09,
  legendary: 0.01,
};

// 带保底的加权随机抽取
export function drawTalentWithPity(
  allTalents: TalentDef[],
  pityCounter: number,
  excludeIds: string[] = []
): TalentDef | null {
  // 计算当前传说概率
  let legendaryRate = RARITY_RATES.legendary;
  if (pityCounter >= PITY_CONFIG.hardPityThreshold) {
    legendaryRate = 1.0;
  } else if (pityCounter >= PITY_CONFIG.softPityThreshold) {
    legendaryRate = RARITY_RATES.legendary + (pityCounter - PITY_CONFIG.softPityThreshold + 1) * PITY_CONFIG.rateIncreasePerPity;
    legendaryRate = Math.min(legendaryRate, 1.0);
  }

  // 构建带权重的池子
  const talentPool: { talent: TalentDef; weight: number }[] = [];
  let totalWeight = 0;

  for (const talent of allTalents) {
    if (excludeIds.includes(talent.id)) continue;

    let weight: number;
    switch (talent.rarity) {
      case 'legendary':
        weight = legendaryRate;
        break;
      case 'epic':
        weight = RARITY_RATES.epic;
        break;
      case 'rare':
        weight = RARITY_RATES.rare;
        break;
      default:
        weight = RARITY_RATES.common;
    }
    talentPool.push({ talent, weight });
    totalWeight += weight;
  }

  if (talentPool.length === 0) return null;

  // 随机抽取
  let random = Math.random() * totalWeight;
  for (const { talent, weight } of talentPool) {
    random -= weight;
    if (random <= 0) return talent;
  }

  return talentPool[talentPool.length - 1].talent;
}
