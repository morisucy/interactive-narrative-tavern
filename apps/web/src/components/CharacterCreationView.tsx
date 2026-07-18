import { useState, type CSSProperties } from 'react';
import { motion } from 'framer-motion';
import type { WorldType, CharacterInfo } from '../types';
import { getWorldConfig, drawTalentWithPity, hexToRgbStr, getAttrRank, getAttrDesc, type TalentDef, type TalentRarity, RARITY_CONFIG, PITY_CONFIG } from '../worldConfigs';
import { useGameStore } from '../store/useGameStore';
import type { AdventureAttributeOption, AdventureTalentOption } from '../services/adventureClient';

interface SetupData {
  name: string;
  worldType: WorldType;
  backstory: string;
}

interface CharacterCreationViewProps {
  setupData: SetupData;
  characterInfo: CharacterInfo | null;
  onConfirm: (attributes: { id: string; value: number }[], talentIds: string[]) => void;
  onBack: () => void;
  legacyMode?: boolean;
  authoritativeAttributes?: AdventureAttributeOption[];
  authoritativeTalents?: AdventureTalentOption[];
}

const TOTAL_POINTS = 8; // 可自由分配的点数
const INITIAL_PER_ATTR = 3; // 每项初始3点（普通水平）
const MAX_LOCKS = 2;

function getRarityLabel(rarity: TalentRarity) {
  return RARITY_CONFIG[rarity].label;
}

export function CharacterCreationView({
  setupData,
  characterInfo,
  onConfirm,
  onBack,
  legacyMode = false,
  authoritativeAttributes,
  authoritativeTalents,
}: CharacterCreationViewProps) {
  const { customWorldConfig, isLoading, setCharacterInfo } = useGameStore();

  const config = getWorldConfig(setupData.worldType, customWorldConfig);

  const attributeDefinitions = authoritativeAttributes?.length
    ? authoritativeAttributes.map((attribute) => ({
        id: attribute.id,
        name: attribute.id.replace(/[-_]+/g, ' ').replace(/\b\w/g, (letter) => letter.toUpperCase()),
        max: attribute.maximum,
        icon: '◆',
        color: getAttrRank(attribute.initialValue).color,
        initialValue: attribute.initialValue,
        minimum: attribute.minimum,
      }))
    : config.attributes.map((attribute) => ({
        ...attribute,
        initialValue: INITIAL_PER_ATTR,
        minimum: INITIAL_PER_ATTR,
      }));
  const baselineValues = Object.fromEntries(
    attributeDefinitions.map((attribute) => [attribute.id, attribute.initialValue]),
  );
  const fullTalentPool: TalentDef[] = authoritativeTalents
    ? authoritativeTalents.map((talent) => ({
        id: talent.id,
        name: talent.name,
        desc: talent.description,
        icon: '✦',
        rarity: 'common',
      }))
    : config.talents;

  // Character info local state
  const [playerClass, setPlayerClass] = useState(characterInfo?.playerClass || '');
  const [appearance, setAppearance] = useState(characterInfo?.appearance || '');
  const [gender, setGender] = useState(characterInfo?.gender || '');

  const [attributeValues, setAttributeValues] = useState<Record<string, number>>(
      baselineValues
  );

  const [pityCounter, setPityCounter] = useState(0);
  const initialTalents = () => {
    const talents: TalentDef[] = [];
    const excludeIds: string[] = [];
    for (let i = 0; i < 3; i++) {
      const drawn = drawTalentWithPity(fullTalentPool, 0, excludeIds);
      if (drawn) {
        talents.push(drawn);
        excludeIds.push(drawn.id);
      }
    }
    return talents;
  };

  const [selectedTalents, setSelectedTalents] = useState<TalentDef[]>(initialTalents);
  const [activeTalentIds, setActiveTalentIds] = useState<Set<string>>(
      () => new Set(selectedTalents.map((talent) => talent.id))
  );
  const [lockedSlots, setLockedSlots] = useState<boolean[]>([false, false, false]);

  const baselineTotal = Object.values(baselineValues).reduce((sum, value) => sum + value, 0);
  const usedPoints = Object.values(attributeValues).reduce((a, b) => a + b, 0) - baselineTotal;

  const adjustAttribute = (attrId: string, delta: number) => {
    setAttributeValues(prev => {
      const newVal = prev[attrId] + delta;
      // 不能低于初始值，不能超过max
      const attrDef = attributeDefinitions.find(a => a.id === attrId);
      if (newVal < (attrDef?.minimum ?? 0)) return prev;
      if (newVal > (attrDef?.max || 100)) return prev;
      // 检查剩余可分配点数
      const currentUsed = Object.values(prev).reduce((a, b) => a + b, 0) - baselineTotal;
      if (delta > 0 && currentUsed + delta > TOTAL_POINTS) return prev;
      if (delta < 0 && currentUsed + delta < 0) return prev;
      return { ...prev, [attrId]: newVal };
    });
  };

  const handleToggleLock = (index: number) => {
    const talent = selectedTalents[index];

    setLockedSlots(prev => {
      const newLocked = [...prev];
      const isLocking = !newLocked[index];

      if (isLocking) {
        // 锁定时检查：最多2个，如果当前是传说则检查是否已达2个传说锁定
        const currentLockedCount = newLocked.filter(Boolean).length;
        if (currentLockedCount >= MAX_LOCKS) return prev;

        const lockedTalents = newLocked.map((locked, i) => locked ? selectedTalents[i] : null).filter(Boolean) as TalentDef[];
        const legendaryLocks = lockedTalents.filter(t => t.rarity === 'legendary').length;
        if (talent.rarity === 'legendary' && legendaryLocks >= 2) return prev;
      }

      newLocked[index] = !newLocked[index];
      return newLocked;
    });
  };

  const handleRerollTalents = async () => {
    const talents: TalentDef[] = [];
    const excludeIds: string[] = [];

    // 保留锁定槽位的ID
    for (let i = 0; i < 3; i++) {
      if (lockedSlots[i] && selectedTalents[i]) {
        excludeIds.push(selectedTalents[i].id);
      }
    }

    // 计算新的保底计数（如果全部重新抽则增加）
    const allLocked = lockedSlots.every(Boolean);
    let newPity = pityCounter;
    if (!allLocked) {
      newPity = pityCounter + 1;
      if (newPity >= PITY_CONFIG.hardPityThreshold) {
        newPity = 0; // 大保底触发，重置
      }
    }
    setPityCounter(newPity);

    // 抽选新天赋
    for (let i = 0; i < 3; i++) {
      if (lockedSlots[i] && selectedTalents[i]) {
        talents.push(selectedTalents[i]);
      } else {
        const drawn = drawTalentWithPity(fullTalentPool, newPity, excludeIds);
        if (drawn) {
          talents.push(drawn);
          excludeIds.push(drawn.id);
        }
      }
    }
    setSelectedTalents(talents);

    // 逻辑修正：新抽到的默认选中，之前锁定且选中的保持选中
    setActiveTalentIds(prev => {
      const next = new Set<string>();
      talents.forEach(t => {
        // 如果是之前就锁定的，保留其选择状态
        const isLocked = lockedSlots.some((locked, idx) => locked && selectedTalents[idx]?.id === t.id);
        if (isLocked) {
          if (prev.has(t.id)) next.add(t.id);
        } else {
          // 新抽到的默认选中
          next.add(t.id);
        }
      });
      return next;
    });
  };

  const toggleTalentSelection = (id: string) => {
    setActiveTalentIds(prev => {
      const next = new Set(prev);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  };

  const handleConfirm = () => {
    const attrs = attributeDefinitions.map(attr => ({
      id: attr.id,
      value: attributeValues[attr.id],
    }));
    setCharacterInfo({ playerClass, appearance, gender });
    onConfirm(attrs, Array.from(activeTalentIds));
  };

  const lockedCount = lockedSlots.filter(Boolean).length;
  const pityProgress = pityCounter >= PITY_CONFIG.softPityThreshold
      ? `⚡${pityCounter}/${PITY_CONFIG.hardPityThreshold}`
      : pityCounter > 0
          ? `${pityCounter}/${PITY_CONFIG.softPityThreshold}`
          : '';

  return (
      <div className="min-h-screen w-full flex items-center justify-center px-4 pb-24 pt-4 sm:p-6">
        <div
            className="glass-card neon-container w-full max-w-xl bg-black/40 backdrop-blur-md p-4 sm:p-8 flex flex-col relative z-10 shadow-2xl"
            style={{ '--neon-color': hexToRgbStr(config.color) } as CSSProperties}
        >

          {/* 顶部信息 */}
          <div className="mb-6 pb-4 text-center shadow-[0_4px_12px_rgba(0,0,0,0.1)]">
            <div className="text-xl sm:text-2xl font-black text-transparent bg-clip-text bg-gradient-to-r from-purple-400 to-pink-400 drop-shadow-[0_0_10px_rgba(236,72,153,0.5)]">
              {setupData.name}
            </div>
            <div className="text-xs sm:text-sm text-gray-400 mt-2 tracking-widest uppercase">
              <span className="text-blue-400">{playerClass || '未设置职业'}</span>
              <span className="mx-2 text-gray-600">|</span>
              <span className="text-purple-400">{config.title}</span>
            </div>
          </div>

          {/* 角色信息 */}
          <div className="mb-6 grid grid-cols-3 gap-3">
            <div>
              <label className="block text-[10px] sm:text-xs font-medium text-gray-400 mb-1">职业</label>
              <input
                  type="text"
                  value={playerClass}
                  onChange={(e) => setPlayerClass(e.target.value)}
                  placeholder="如：骑士"
                  className="w-full px-2 py-1.5 rounded-lg bg-gray-800/50 border border-transparent focus:bg-gray-800/80 focus:outline-none text-white text-xs sm:text-sm transition-all shadow-inner"
              />
            </div>
            <div>
              <label className="block text-[10px] sm:text-xs font-medium text-gray-400 mb-1">性别</label>
              <input
                  type="text"
                  value={gender}
                  onChange={(e) => setGender(e.target.value)}
                  placeholder="如：男"
                  className="w-full px-2 py-1.5 rounded-lg bg-gray-800/50 border border-transparent focus:bg-gray-800/80 focus:outline-none text-white text-xs sm:text-sm transition-all shadow-inner"
              />
            </div>
            <div>
              <label className="block text-[10px] sm:text-xs font-medium text-gray-400 mb-1">外貌</label>
              <input
                  type="text"
                  value={appearance}
                  onChange={(e) => setAppearance(e.target.value)}
                  placeholder="如：身材高大..."
                  className="w-full px-2 py-1.5 rounded-lg bg-gray-800/50 border border-transparent focus:bg-gray-800/80 focus:outline-none text-white text-xs sm:text-sm transition-all shadow-inner"
              />
            </div>
          </div>

          {legacyMode && (
            <div className="mb-6 rounded-lg border border-amber-400/30 bg-amber-400/10 px-3 py-2 text-sm text-amber-100">
              属性与继承加成将在创建传承角色时由服务器规则确定。
            </div>
          )}

          {!legacyMode && <>
          {/* 属性点分配 */}
          <div className="mb-6">
            <div className="flex items-center justify-between mb-4">
              <span className="text-sm font-bold text-gray-300 tracking-wider">{config.terminology.attrOverclock}</span>
              <div className="flex items-center gap-2">
                <button
                    onClick={() => setAttributeValues(baselineValues)}
                    className="px-2 py-1 text-[11px] rounded border border-gray-600 bg-gray-800/50 text-gray-400 hover:text-white hover:border-gray-400 transition-all"
                >
                  🎲 逆天改命
                </button>
                <span className="text-xs font-mono px-2 py-1 rounded bg-blue-500/20 text-blue-300 border border-blue-500/30 shadow-[0_0_10px_rgba(59,130,246,0.2)]">
                剩余分配点数 {TOTAL_POINTS - usedPoints}
              </span>
              </div>
            </div>
            <div className="space-y-3">
              {attributeDefinitions.map(attr => {
                const val = attributeValues[attr.id];
                const rank = getAttrRank(val);
                const canDecrease = val > attr.initialValue;
                const canIncrease = val < (attr.max || 100) && usedPoints < TOTAL_POINTS;
                return (
                    <div key={attr.id} className="p-3 rounded-xl bg-white/5 border border-white/5 hover:bg-white/10 transition-all group">
                      <div className="flex items-center justify-between mb-2">
                        <div className="flex flex-col">
                          <div className="flex items-center gap-2 mb-0.5">
                            <span className="text-lg">{attr.icon}</span>
                            <span className="text-sm font-bold text-gray-200">{attr.name}</span>
                            <span
                                className="text-[9px] px-1 rounded-sm font-black uppercase tracking-tighter"
                                style={{ backgroundColor: `${rank.color}20`, color: rank.color }}
                            >
                          {rank.label}
                        </span>
                          </div>
                          <div className="text-[10px] text-gray-500 leading-tight group-hover:text-gray-400 transition-colors">
                            {getAttrDesc(attr.name, val)}
                          </div>
                        </div>
                        <div className="flex items-center gap-3">
                          <button
                              onClick={() => adjustAttribute(attr.id, -1)}
                              disabled={!canDecrease}
                              className={`w-7 h-7 rounded bg-gray-800/80 border transition-all flex items-center justify-center font-bold ${
                                  canDecrease
                                      ? 'text-gray-400 border-white/10 hover:border-blue-500 hover:text-blue-400 active:scale-90'
                                      : 'text-gray-600 border-transparent opacity-50 cursor-not-allowed'
                              }`}
                          >
                            -
                          </button>
                          <span className="w-6 text-center text-sm font-mono font-black text-white">
                        {val}
                      </span>
                          <button
                              onClick={() => adjustAttribute(attr.id, 1)}
                              disabled={!canIncrease}
                              className={`w-7 h-7 rounded bg-gray-800/80 border transition-all flex items-center justify-center font-bold ${
                                  canIncrease
                                      ? 'text-gray-400 border-white/10 hover:border-pink-500 hover:text-pink-400 active:scale-90'
                                      : 'text-gray-600 border-transparent opacity-50 cursor-not-allowed'
                              }`}
                          >
                            +
                          </button>
                        </div>
                      </div>
                      <div className="h-1 w-full bg-black/40 rounded-full overflow-hidden">
                        <motion.div
                            animate={{ width: `${(val / attr.max) * 100}%` }}
                            className="h-full"
                            style={{
                              background: `linear-gradient(90deg, ${attr.color}88, ${attr.color})`,
                              boxShadow: `0 0 8px ${attr.color}88`
                            }}
                        />
                      </div>
                    </div>
                );
              })}
            </div>
          </div>

          {/* 天赋抽取 */}
          <div className="mb-6">
            <div className="flex items-center justify-between mb-4">
              <div className="flex items-center gap-2">
                <span className="text-sm font-bold text-gray-300 tracking-wider">{config.terminology.talentSystem}</span>
                {pityProgress && (
                    <span className="text-[10px] px-1.5 py-0.5 rounded bg-pink-500/20 text-pink-300 border border-pink-500/30">
                  {pityProgress}
                </span>
                )}
              </div>
              <div className="flex items-center gap-3">
              <span className="text-xs font-mono text-yellow-500/80">
                🔒 槽位 {lockedCount}/{MAX_LOCKS}
              </span>
                <button
                    onClick={handleRerollTalents}
                    className="px-3 py-1.5 text-xs rounded-lg font-medium flex items-center gap-1 transition-all bg-cyan-500/20 text-cyan-300 border-cyan-500/40 hover:bg-cyan-500/30 shadow-[0_0_10px_rgba(6,182,212,0.2)]"
                >
                  🎲 {config.terminology.rerollAction}
                </button>
              </div>
            </div>
            <div className="space-y-3">
              {selectedTalents.map((talent, index) => {
                const isSelected = activeTalentIds.has(talent.id);
                const isLocked = lockedSlots[index];
                const hexColor = RARITY_CONFIG[talent.rarity].color;

                return (
                    <div
                        key={`${talent.id}-${index}`}
                        onClick={() => toggleTalentSelection(talent.id)}
                        className={`p-3 rounded-lg border text-sm transition-all cursor-pointer relative overflow-hidden group ${isSelected ? 'opacity-100' : 'opacity-50 grayscale-[0.5] scale-[0.98]'
                        }`}
                        style={isSelected ? {
                          background: `linear-gradient(135deg, rgba(255,255,255,0.1) 0%, ${hexColor}20 40%, ${hexColor}40 100%)`,
                          borderTop: '1px solid rgba(255,255,255,0.6)',
                          borderLeft: '1px solid rgba(255,255,255,0.3)',
                          borderBottom: `1px solid ${hexColor}`,
                          borderRight: `1px solid ${hexColor}80`,
                          boxShadow: `inset 0 -10px 20px ${hexColor}40, inset 0 5px 15px rgba(255,255,255,0.1), 0 0 15px ${hexColor}30`,
                          backdropFilter: 'blur(8px)',
                          WebkitBackdropFilter: 'blur(8px)',
                        } : {
                          background: 'rgba(30, 41, 59, 0.4)',
                          borderColor: 'transparent',
                          boxShadow: 'none'
                        }}
                    >
                      {/* 选中指示器 */}
                      {isSelected && (
                          <div className="absolute top-0 right-0 px-2 py-0.5 bg-gradient-to-bl from-green-400 to-emerald-600 rounded-bl-lg shadow-[0_0_10px_rgba(16,185,129,0.5)] z-10">
                            <span className="text-[10px] text-white font-bold drop-shadow-md">已搭载</span>
                          </div>
                      )}

                      <div className="flex items-center justify-between mb-1">
                        <div className="flex items-center gap-2">
                          <button
                              onClick={(e) => {
                                e.stopPropagation();
                                handleToggleLock(index);
                              }}
                              className={`w-6 h-6 rounded flex items-center justify-center text-xs transition-colors z-20 relative ${isLocked
                                  ? 'bg-yellow-500/20 text-yellow-300 border border-yellow-500/50 shadow-[0_0_10px_rgba(234,179,8,0.3)]'
                                  : 'bg-black/30 text-gray-500 border border-white/10 hover:border-white/30'
                              }`}
                          >
                            {isLocked ? '🔒' : '🔓'}
                          </button>
                          <span className="text-lg">{talent.icon}</span>
                          <span className={`font-bold tracking-wide ${isSelected ? 'text-white drop-shadow-[0_0_5px_rgba(255,255,255,0.5)]' : 'text-gray-400'}`}>
                        {talent.name}
                      </span>
                        </div>
                        <span
                            className="text-[10px] px-2 py-0.5 rounded font-black tracking-wider"
                            style={{
                              backgroundColor: isSelected ? `${hexColor}30` : '#1f2937',
                              color: isSelected ? hexColor : '#4b5563',
                              border: isSelected ? `1px solid ${hexColor}50` : '1px solid transparent'
                            }}
                        >
                      {getRarityLabel(talent.rarity)}
                    </span>
                      </div>
                      <div className={`text-xs ml-8 mt-1 leading-relaxed ${isSelected ? 'text-gray-200' : 'text-gray-500'}`}>
                        {talent.desc}
                      </div>
                    </div>
                );
              })}
            </div>
          </div>
          </>}

          {/* 操作按钮 */}
          <div className="flex gap-4 mt-10 mb-2">
            <motion.button
                whileTap={{ scale: 0.98 }}
                onClick={onBack}
                className="flex-1 py-3 sm:py-4 rounded-lg bg-gray-800/50 text-gray-400 backdrop-blur-sm text-sm sm:text-base font-medium hover:text-white hover:bg-gray-700/50 transition-all"
            >
              ← 上一步
            </motion.button>
            <motion.button
                whileTap={!isLoading ? { scale: 0.98 } : {}}
                onClick={handleConfirm}
                disabled={isLoading}
                className={`flex-[2] py-3 sm:py-4 rounded-lg font-bold text-sm sm:text-base transition-all overflow-hidden text-white shadow-[0_0_8px_rgba(255,255,255,0.8)] text-shadow ${
                    isLoading ? 'opacity-50 cursor-wait brightness-75' : 'hover:brightness-125'
                }`}
                style={{
                  background: `linear-gradient(135deg, rgba(255,255,255,0.3) 0%, rgba(168,85,247,0.4) 40%, rgba(236,72,153,0.9) 100%)`,
                  borderTop: '1px solid rgba(255,255,255,1)',
                  borderLeft: '1px solid rgba(255,255,255,0.6)',
                  borderBottom: '1px solid rgba(236,72,153,1)',
                  borderRight: '1px solid rgba(236,72,153,0.6)',
                  boxShadow: 'inset 0 -10px 25px rgba(236,72,153,1), inset 0 5px 20px rgba(255,255,255,0.5), 0 0 30px rgba(236,72,153,0.8), 0 0 40px rgba(168,85,247,0.5)',
                  backdropFilter: 'blur(12px)',
                  WebkitBackdropFilter: 'blur(12px)',
                }}
            >
            <span className="relative z-10 drop-shadow-[0_0_8px_rgba(255,255,255,0.8)]">
              {isLoading ? '正在构思开场...' : `${config.terminology.startAction} →`}
            </span>
            </motion.button>
          </div>
        </div>
      </div>
  );
}
