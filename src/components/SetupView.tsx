import { useState, useMemo, type CSSProperties } from 'react';
import { motion } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';
import { WORLD_CONFIGS, getWorldConfig, hexToRgbStr } from '../worldConfigs';
import type { ModelConfig, WorldType } from '../types';
import type { AdventureRecord } from '../store/useGameStore';

interface SetupViewProps {
  onLoadHistory?: (record: AdventureRecord) => void;
}

export function SetupView({ onLoadHistory }: SetupViewProps) {
  const { setup, setSetup, setWorldType, modelConfig, setModelConfig, getDefaultModelConfig, adventureHistory, deleteHistory, customWorldConfig } = useGameStore();
  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const [name, setName] = useState(setup.playerName);
  const [selectedClass, setSelectedClass] = useState(setup.playerClass);
  const [isGenerating, setIsGenerating] = useState(false);
  const [isGeneratingName, setIsGeneratingName] = useState(false);
  const [isBioRequired, setIsBioRequired] = useState(true);
  const [customTheme, setCustomTheme] = useState('');
  const [bioMode, setBioMode] = useState<'input' | 'random'>('random');
  const [showModelConfig, setShowModelConfig] = useState(false);
  const [attemptedNext, setAttemptedNext] = useState(false);
  const isCustomWorldActive = setup.worldType === 'custom_world' && Boolean(customWorldConfig);

  const handleRandomName = () => {
    setIsGeneratingName(true);

    const requestBody: Record<string, unknown> = {
      model: modelConfig.modelName,
      messages: [{
        role: 'user',
        content: `请为下面设定的主角生成一个合适的名字（只需要输出名字，不要任何其他废话或符号，字数在2-6个字之间）。
- 职业：${selectedClass || '未知职业'}
- 世界设定：${config.title} (${isCustomWorldActive ? customWorldConfig?.theme || config.desc : config.desc})`
      }],
      stream: false,
      num_predict: 32,
    };

    if (modelConfig.provider === 'deepseek') {
      if (modelConfig.thinkEnabled) {
        requestBody.thinking = { type: 'enabled', budget_tokens: 2048 };
      }
    } else {
      requestBody.think = false;
    }

    let apiUrl = '/api/chat';
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };

    if (modelConfig.provider === 'ollama') {
      requestBody.base_url = modelConfig.baseUrl || '/api';
    } else {
      apiUrl = `${modelConfig.baseUrl}/chat/completions`;
      if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;
    }

    const fallbackNames = ['艾伦', '凯瑟琳', '雷克', '艾拉', '但丁', '娜塔莎', '以西结', '莉莉安', 'V'];

    fetch(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }).then(res => res.json())
        .then(data => {
          let content = data.message?.content || data.choices?.[0]?.message?.content || '';
          content = content.replace(/<think>[\s\S]*?<\/think>/gi, '');
          content = content.replace(/<thinking>[\s\S]*?<\/thinking>/gi, '');
          const cleanContent = content.replace(/```[^]*?```/g, '').replace(/["'「」《》【】]/g, '').trim();
          if (cleanContent && cleanContent.length <= 10) {
            setName(cleanContent);
            setSetup({ playerName: cleanContent });
          } else {
            const fallback = fallbackNames[Math.floor(Math.random() * fallbackNames.length)];
            setName(fallback);
            setSetup({ playerName: fallback });
          }
          setIsGeneratingName(false);
        })
        .catch(() => {
          const fallback = fallbackNames[Math.floor(Math.random() * fallbackNames.length)];
          setName(fallback);
          setSetup({ playerName: fallback });
          setIsGeneratingName(false);
        });
  };

  const handleRandomBio = () => {
    setIsGenerating(true);
    const requestBody: Record<string, unknown> = {
      model: modelConfig.modelName,
      messages: [{
        role: 'user',
        content: `请用 3 到 4 句精炼的文字（约 100 字）描述该角色的背景。包含一个显著的外貌特征或习惯，以及他/她的核心动机。
- 名字：${name || '待定'}
- 职业：${selectedClass || '待定'}
- 世界类型：${config.title}
- 世界背景：${isCustomWorldActive ? customWorldConfig?.theme || config.desc : config.desc}
只输出背景设定文字，不要其他说明。`
      }],
      stream: false,
      num_predict: 512,
    };

    // Add thinking params for DeepSeek
    if (modelConfig.provider === 'deepseek') {
      if (modelConfig.thinkEnabled) {
        requestBody.thinking = { type: 'enabled', budget_tokens: 4096 };
      }
    } else {
      requestBody.think = false;
    }

    let apiUrl = '/api/chat';
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };

    if (modelConfig.provider === 'ollama') {
      requestBody.base_url = modelConfig.baseUrl || '/api';
    } else {
      apiUrl = `${modelConfig.baseUrl}/chat/completions`;
      if (modelConfig.apiKey) headers['Authorization'] = `Bearer ${modelConfig.apiKey}`;
    }

    fetch(apiUrl, {
      method: 'POST',
      headers,
      body: JSON.stringify(requestBody),
    }).then(res => res.json())
        .then(data => {
          let content = data.message?.content || data.choices?.[0]?.message?.content || '';
          // Bug 2 修复：移除思考链
          content = content.replace(/<think>[\s\S]*?<\/think>/gi, '');
          content = content.replace(/<thinking>[\s\S]*?<\/thinking>/gi, '');
          const cleanContent = content.replace(/```[^]*?```/g, '').trim();
          setSetup({ playerBio: cleanContent.slice(0, 200) });
          setIsGenerating(false);
        })
        .catch(() => setIsGenerating(false));
  };



  // 是否准备就绪：如果开启了必填，则必须生成背景故事；否则只需名字和职业即可进入。同时拦截所有生成状态。
  const isReady = Boolean(name.trim() && selectedClass && (!isBioRequired || setup.playerBio) && !isGenerating && !isGeneratingName);
  // 实际职业应该和世界配置分开，这里简化处理
  const worldClasses: Record<WorldType, string[]> = {
    fantasy: ['骑士', '法师', '盗贼', '吟游诗人', '牧师', '德鲁伊'],
    cyberpunk: ['黑客', '企业特工', '街头傢俬', '义体改造者', '信息经纪人', '赛博朋克游侠'],
    wasteland: ['拾荒者', '辐射猎人', '据点守卫', '流浪商贩', '遗迹探险家', '废土医师'],
    scifi: ['星际傤员', '外星外交官', '太空工程师', '战舰舰长', '赏金猎人', '科学研究员'],
    post_apocalyptic: ['据点首领', '商队护卫', '变異人', '遗迹学者', '沙漠向导', '水交易商'],
    urban_fantasy: ['灵媒师', '狼人侦探', '吸血鬼贵族', '女巫集会成员', '天使投资人', '恶魔猎人'],
    steampunk: ['蒸汽技师', '飞艇驾驶员', '机械炼金师', '铁路巡逻员', '齿轮骑士', '蒸汽发明家'],
    horror: ['驱魔人', '调查记者', '幸存者', '灵媒师', '秘密结社成员', '末日准备者'],
    western: ['赏金猎人', '牧场主', '赌徒', '印地安向导', '铁路建筑师', '流亡者'],
    noir: ['私家侦探', '黑帮会计', '腐败警察', '蛇蝎美人', '新闻记者', '匿名线人'],
    custom_world: ['探索者', '见证者', '幸存者', '造物者', '异乡人', '漫游者'],
  };

  const actualClasses = worldClasses[setup.worldType] || worldClasses.fantasy;

  // 生成固定的粒子列表，避免重渲染时位置扑烁
  const particles = useMemo(() => {
    // 小粒子：普通星尘
    const small = Array.from({ length: 40 }, (_, i) => ({
      id: i,
      layer: 'small' as const,
      x: Math.random() * 100,
      y: Math.random() * 100,
      size: 0.8 + Math.random() * 1.6,
      opacity: 0.2 + Math.random() * 0.6,
      duration: 4 + Math.random() * 7,
      delay: Math.random() * 6,
      drift: 5 + Math.random() * 12,
      color: i % 4 === 0 ? config.color
           : i % 6 === 0 ? '#7dd3fc'
           : i % 9 === 0 ? '#f0abfc'
           : '#ffffff',
    }));
    // 中粒子：HDR bloom 核心
    const medium = Array.from({ length: 12 }, (_, i) => ({
      id: 100 + i,
      layer: 'medium' as const,
      x: Math.random() * 100,
      y: Math.random() * 100,
      size: 2.5 + Math.random() * 2.5,
      opacity: 0.5 + Math.random() * 0.5,
      duration: 5 + Math.random() * 5,
      delay: Math.random() * 4,
      drift: 8 + Math.random() * 14,
      color: i % 3 === 0 ? config.color
           : i % 2 === 0 ? '#a5f3fc'
           : '#e879f9',
    }));
    // 大粒子：极亮 HDR 闪光
    const large = Array.from({ length: 5 }, (_, i) => ({
      id: 200 + i,
      layer: 'large' as const,
      x: 10 + Math.random() * 80,
      y: 10 + Math.random() * 80,
      size: 4 + Math.random() * 3,
      opacity: 0.7 + Math.random() * 0.3,
      duration: 6 + Math.random() * 6,
      delay: Math.random() * 3,
      drift: 10 + Math.random() * 15,
      color: i % 2 === 0 ? '#ffffff' : config.color,
    }));
    return [...small, ...medium, ...large];
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [setup.worldType]);

  return (
      <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6">
        <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            className="glass-card neon-container p-4 sm:p-6 w-full max-w-xl"
            style={{ '--neon-color': hexToRgbStr(config.color) } as CSSProperties}
        >
          {/* 粒子星尘层 - HDR 增强多层发光粒子 */}
          <div className="absolute inset-0 overflow-hidden rounded-[1.25rem] pointer-events-none" aria-hidden="true">
            {/* 面板内极光反射光晕 */}
            <div
              className="absolute inset-0 rounded-[1.25rem]"
              style={{
                background: `radial-gradient(ellipse 90% 45% at 50% 0%, rgba(${hexToRgbStr(config.color)}, 0.08) 0%, transparent 70%)`,
                transition: 'background 0.8s ease',
              }}
            />
            {particles.map((p) => {
              const glowMult = p.layer === 'large' ? 6 : p.layer === 'medium' ? 4 : 2.5;
              const glowAlpha = p.layer === 'large' ? 0.9 : p.layer === 'medium' ? 0.7 : 0.5;
              return (
                <motion.span
                  key={p.id}
                  className="absolute rounded-full"
                  style={{
                    left: `${p.x}%`,
                    top: `${p.y}%`,
                    width: p.size,
                    height: p.size,
                    background: p.color,
                    // HDR 多层 glow
                    boxShadow: p.layer === 'large'
                      ? `0 0 ${p.size * 2}px ${p.size * 1.2}px ${p.color},
                         0 0 ${p.size * glowMult}px ${p.size * 2}px ${p.color}cc,
                         0 0 ${p.size * 10}px ${p.size * 4}px ${p.color}55,
                         0 0 ${p.size * 18}px ${p.size * 7}px ${p.color}22`
                      : p.layer === 'medium'
                      ? `0 0 ${p.size * 2}px ${p.size}px ${p.color},
                         0 0 ${p.size * glowMult}px ${p.size * 2}px ${p.color}${Math.round(glowAlpha * 255).toString(16).padStart(2,'0')},
                         0 0 ${p.size * 9}px ${p.size * 3}px ${p.color}44`
                      : `0 0 ${p.size * 2.5}px ${p.size}px ${p.color},
                         0 0 ${p.size * 5}px ${p.size * 1.5}px ${p.color}66`,
                  }}
                  animate={{
                    opacity: [0, p.opacity, p.opacity * 0.3, p.opacity * 0.8, 0],
                    y: [0, -p.drift * 0.5, -p.drift, -p.drift * 0.6, 0],
                    scale: p.layer === 'large'
                      ? [0.6, 1.4, 0.9, 1.6, 0.7]
                      : p.layer === 'medium'
                      ? [0.7, 1.2, 0.85, 1.3, 0.7]
                      : [0.8, 1.15, 0.9, 1.1, 0.8],
                  }}
                  transition={{
                    duration: p.duration,
                    delay: p.delay,
                    repeat: Infinity,
                    ease: 'easeInOut',
                  }}
                />
              );
            })}
          </div>
          <h1 className="text-xl sm:text-2xl font-bold text-center mb-1 bg-gradient-to-r from-purple-400 to-pink-400 bg-clip-text text-transparent">
            {setup.worldType === 'custom_world' ? '自定义世界档案录入' : '交互式叙事酒馆'}
          </h1>
          <p className="text-center text-gray-400 text-xs sm:text-sm mb-4 sm:mb-6">
            {setup.worldType === 'custom_world'
                ? `${customWorldConfig?.title || 'Custom World'} - 为这个新世界设定你的身份`
                : 'Interactive Narrative Tavern'}
          </p>

          {/* 世界类型选择 */}
          <div className="mb-4">
            <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-2 sm:mb-3">你想去往怎样的世界？</label>
            {isCustomWorldActive ? (
                <div className="space-y-3">
                  <div className="glass-card neon-container p-4 border-white/10 overflow-hidden relative">
                    <div className="absolute inset-0 pointer-events-none bg-[linear-gradient(135deg,rgba(255,255,255,0.12),transparent_28%,transparent_76%,rgba(255,255,255,0.03))]" />
                    <div className="relative z-10 flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <div className="text-[10px] uppercase tracking-[0.25em] text-cyan-300/80 mb-1">Current Custom World</div>
                        <div className="text-sm sm:text-base font-bold text-white">{customWorldConfig?.title || '自定义世界'}</div>
                        <p className="mt-2 text-xs text-gray-300 leading-relaxed">
                          {customWorldConfig?.theme || '这个世界已经生成完成，你现在只需要为自己决定身份。'}
                        </p>
                      </div>
                      <div className="shrink-0 rounded-full px-2 py-1 text-[10px] font-semibold text-cyan-200 bg-cyan-500/10 border border-cyan-400/20">
                        已就绪
                      </div>
                    </div>
                  </div>

                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    <button
                        onClick={() => {
                          setSetup({
                            playerName: '',
                            playerClass: '',
                            playerBio: '',
                            worldType: 'fantasy',
                          });
                          setSelectedClass('');
                          setName('');
                          setAttemptedNext(false);
                          window.dispatchEvent(new CustomEvent('backToSetup'));
                        }}
                        className="px-3 py-2.5 rounded-lg bg-cyan-500/10 text-cyan-200 text-xs sm:text-sm border border-cyan-400/20 hover:bg-cyan-500/15 transition-colors"
                    >
                      重新生成自定义世界
                    </button>
                    <button
                        onClick={() => {
                          setWorldType('fantasy');
                          setSelectedClass('');
                          setSetup({ playerBio: '', playerClass: '' });
                          setAttemptedNext(false);
                        }}
                        className="px-3 py-2.5 rounded-lg bg-white/5 text-gray-300 text-xs sm:text-sm border border-white/10 hover:bg-white/10 transition-colors"
                    >
                      切换回预设世界
                    </button>
                  </div>
                </div>
            ) : (
                <>
                  <div className="flex gap-2 mb-3">
                    <input
                        type="text"
                        value={customTheme}
                        onChange={(e) => setCustomTheme(e.target.value)}
                        placeholder="输入自定义主题 (如: 战国末年的蒸汽朋克)..."
                        className="flex-1 px-3 py-2 rounded-lg bg-gray-800/50 border-transparent focus:bg-gray-800/80 focus:outline-none text-white text-xs sm:text-sm transition-all shadow-inner"
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' && customTheme.trim()) {
                            window.dispatchEvent(new CustomEvent('customWorldReady', { detail: customTheme }));
                          }
                        }}
                    />
                    <button
                        onClick={() => {
                          const themes = ['赛博朋克大秦帝国', '深海亚特兰蒂斯末日', '蒸汽朋克风格的西游记', '克苏鲁神话背景的现代职场', '飘浮岛屿上的魔法学院', '荒岛余生式的外星生存'];
                          const randomTheme = themes[Math.floor(Math.random() * themes.length)];
                          setCustomTheme(randomTheme);
                        }}
                        className="px-2 py-2 rounded-lg bg-gray-700 text-gray-300 hover:bg-gray-600 text-xs shadow-sm transition-colors"
                        title="随机灵感"
                    >
                      🎲
                    </button>
                    <button
                        onClick={() => customTheme.trim() && window.dispatchEvent(new CustomEvent('customWorldReady', { detail: customTheme }))}
                        className="px-3 py-2 rounded-lg bg-purple-500/20 text-purple-300 text-xs hover:bg-purple-500/30 transition-colors shadow-sm"
                    >
                      生成
                    </button>
                  </div>

                  <div className="text-[10px] text-gray-500 mb-3 leading-relaxed">
                    也可以直接选择下方预设世界开始。如果想玩专属题材，用一句主题描述快速生成新的世界规则。
                  </div>
                </>
            )}

            <div className="grid grid-cols-2 gap-2 mt-3">
              {Object.values(WORLD_CONFIGS).map((config) => (
                  <motion.button
                      key={config.type}
                      whileTap={{ scale: 0.98 }}
                      onClick={() => {
                        setWorldType(config.type);
                        setSelectedClass('');
                        setSetup({ playerBio: '' });
                        setAttemptedNext(false);
                      }}
                      className={`relative p-2 rounded-lg border-2 transition-colors text-left overflow-hidden ${
                          setup.worldType === config.type
                              ? 'border-transparent'
                              : 'bg-gray-800/20 hover:bg-gray-800/40 shadow-sm'
                      }`}
                  >
                    {/* 剔透发光玻璃杯动效 (Shimmering Glass) */}
                    <motion.div
                        className="absolute inset-0 z-0 rounded-lg overflow-hidden"
                        initial={false}
                        animate={{
                          opacity: setup.worldType === config.type ? 1 : 0,
                          scale: setup.worldType === config.type ? 1 : 0.95
                        }}
                        transition={{ duration: 0.3 }}
                        style={{
                          // 模拟酒杯的玻璃折射与底部酒水沉淀 (提升亮度与色彩饱和度)
                          background: `linear-gradient(135deg, rgba(255,255,255,0.2) 0%, ${config.color}33 40%, ${config.color}cc 100%)`,
                          // 迎光面的高光玻璃杯口
                          borderTop: '1px solid rgba(255,255,255,0.8)',
                          borderLeft: '1px solid rgba(255,255,255,0.4)',
                          borderBottom: `1px solid ${config.color}`,
                          borderRight: `1px solid ${config.color}80`,
                          // 内部液体的深度与透光发光，强化亮度
                          boxShadow: `inset 0 -15px 30px ${config.color}90, inset 0 5px 20px rgba(255,255,255,0.4), 0 0 25px ${config.color}70`,
                        }}
                    >
                      {/* 自动循环的高光扫光效果 */}
                      {setup.worldType === config.type && (
                          <motion.div
                              className="absolute top-0 bottom-0 w-[40%] sm:w-[30%] pointer-events-none"
                              style={{
                                background: 'linear-gradient(90deg, transparent, rgba(255,255,255,0.9), transparent)',
                                skewX: -25,
                                left: 0,
                                willChange: 'transform'
                              }}
                              animate={{ x: ['-200%', '400%'] }}
                              transition={{
                                repeat: Infinity,
                                duration: 2.5,
                                ease: "easeInOut",
                                repeatDelay: 2
                              }}
                          />
                      )}
                    </motion.div>

                    <motion.div
                        className="relative z-10 font-bold text-xs sm:text-sm drop-shadow-[0_0_5px_rgba(255,255,255,0.8)]"
                        initial={false}
                        animate={{ color: setup.worldType === config.type ? '#ffffff' : config.color }}
                        transition={{ duration: 0.4 }}
                    >
                      {config.title}
                    </motion.div>

                    <motion.div
                        className="relative z-10 text-xs hidden sm:block drop-shadow-md"
                        initial={false}
                        animate={{ color: setup.worldType === config.type ? '#e2e8f0' : '#94a3b8' }}
                        transition={{ duration: 0.4 }}
                    >
                      {config.desc}
                    </motion.div>
                  </motion.button>
              ))}
            </div>
          </div>

          {/* 角色基础信息 */}
          <div className="grid grid-cols-2 gap-4 mb-4">
            <div>
              <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-2">你的名字</label>
              <div className="flex gap-2">
                <input
                    type="text"
                    value={name}
                    onChange={(e) => {
                      setName(e.target.value);
                      setSetup({ playerName: e.target.value });
                    }}
                    placeholder="输入或生成..."
                    className={`flex-1 px-3 py-2 sm:py-2.5 rounded-lg bg-gray-800/50 border transition-all text-white placeholder-gray-400 text-sm ${
                        attemptedNext && !name.trim() ? 'bg-red-500/10 shadow-[0_0_10px_rgba(239,68,68,0.3)]' : 'border-transparent focus:bg-gray-800/80 shadow-inner'
                    }`}
                />
                <motion.button
                    whileTap={{ scale: 0.95 }}
                    onClick={handleRandomName}
                    disabled={isGeneratingName}
                    className="px-2.5 py-2 rounded-lg bg-gray-700 hover:bg-gray-600 text-sm text-gray-300 shadow-sm transition-colors"
                >
                  {isGeneratingName ? '...' : '🎲'}
                </motion.button>
              </div>
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div>
                <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-2">年龄</label>
                <input
                    type="text"
                    value={setup.age}
                    onChange={(e) => setSetup({ age: e.target.value })}
                    placeholder="如: 24"
                    className="w-full px-3 py-2 sm:py-2.5 rounded-lg bg-gray-800/50 border border-transparent focus:bg-gray-800/80 shadow-inner text-white text-sm"
                />
              </div>
              <div>
                <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-2">性别</label>
                <input
                    type="text"
                    value={setup.gender}
                    onChange={(e) => setSetup({ gender: e.target.value })}
                    placeholder="如: 男"
                    className="w-full px-3 py-2 sm:py-2.5 rounded-lg bg-gray-800/50 border border-transparent focus:bg-gray-800/80 shadow-inner text-white text-sm"
                />
              </div>
            </div>
          </div>

          {/* 职业选择 */}
          <div className="mb-4 sm:mb-6">
            <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-2 sm:mb-3">选择你的职业</label>
            <div className={`flex flex-wrap gap-1.5 sm:gap-2 p-2 rounded-lg transition-all ${
                attemptedNext && !selectedClass ? 'border border-red-500/50 bg-red-500/5' : ''
            }`}>
              {actualClasses.map((cls) => (
                  <motion.button
                      key={cls}
                      whileTap={{ scale: 0.95 }}
                      onClick={() => {
                        setSelectedClass(cls);
                        setSetup({ playerClass: cls });
                      }}
                      className={`relative px-2 sm:px-3 py-1.5 sm:py-2 rounded-full border-2 transition-colors text-xs sm:text-sm overflow-hidden ${
                          selectedClass === cls
                              ? 'border-transparent font-bold'
                              : 'bg-gray-800/30 hover:bg-gray-800/50 shadow-sm'
                      }`}
                  >
                    {/* 职业选择的剔透发光玻璃杯 */}
                    <motion.div
                        className="absolute inset-0 z-0 rounded-full overflow-hidden"
                        initial={false}
                        animate={{
                          opacity: selectedClass === cls ? 1 : 0,
                          scale: selectedClass === cls ? 1 : 0.9
                        }}
                        transition={{ duration: 0.3 }}
                        style={{
                          background: `linear-gradient(135deg, rgba(255,255,255,0.3) 0%, rgba(251,255,0,0.15) 40%, rgba(251,255,0,0.85) 100%)`,
                          borderTop: '1px solid rgba(255,255,255,1)',
                          borderLeft: '1px solid rgba(255,255,255,0.6)',
                          borderBottom: '1px solid rgba(251,255,0,1)',
                          borderRight: '1px solid rgba(251,255,0,0.6)',
                          boxShadow: 'inset 0 -10px 25px rgba(251,255,0,1), inset 0 5px 20px rgba(255,255,255,0.5), 0 0 30px rgba(251,255,0,0.8)',
                        }}
                    >
                      {/* 自动循环的高光扫光效果 */}
                      {selectedClass === cls && (
                          <motion.div
                              className="absolute top-0 bottom-0 w-[50%] pointer-events-none"
                              style={{
                                background: 'linear-gradient(90deg, transparent, rgba(255,255,255,1), transparent)',
                                skewX: -25,
                                left: 0,
                                willChange: 'transform'
                              }}
                              animate={{ x: ['-150%', '300%'] }}
                              transition={{
                                repeat: Infinity,
                                duration: 2,
                                ease: "easeInOut",
                                repeatDelay: 1.5
                              }}
                          />
                      )}
                    </motion.div>

                    <motion.span
                        className="relative z-10 drop-shadow-[0_0_5px_rgba(255,255,255,0.9)]"
                        initial={false}
                        animate={{ color: selectedClass === cls ? '#ffffff' : '#9ca3af' }}
                        transition={{ duration: 0.4 }}
                    >
                      {cls}
                    </motion.span>
                  </motion.button>
              ))}
            </div>
            {attemptedNext && !selectedClass && (
                <p className="text-[10px] text-red-400 mt-1 ml-1">请选择一个职业以继续</p>
            )}
          </div>

          {/* 角色设定 */}
          <div className="mb-4 sm:mb-6">
            <div className="flex items-center justify-between mb-1">
              <div className="flex items-center gap-3">
                <label className="text-xs sm:text-sm font-medium text-gray-300">角色设定</label>
                <label className="flex items-center gap-1.5 cursor-pointer select-none">
                  <input
                      type="checkbox"
                      checked={isBioRequired}
                      onChange={(e) => setIsBioRequired(e.target.checked)}
                      className="w-3.5 h-3.5 rounded border-gray-600 bg-gray-800/50 text-purple-500 focus:ring-purple-500 focus:ring-offset-gray-900 cursor-pointer"
                  />
                  <span className="text-[10px] sm:text-xs text-gray-500 hover:text-gray-400 transition-colors">必填</span>
                </label>
              </div>
              <div className="flex gap-2 text-xs">
                <button
                    onClick={() => { setBioMode('random'); handleRandomBio(); }}
                    disabled={isGenerating}
                    className={`px-2 py-1 rounded ${bioMode === 'random' ? 'text-purple-300' : 'text-gray-500'}`}
                >
                  随机生成
                </button>
                <button
                    onClick={() => setBioMode('input')}
                    className={`px-2 py-1 rounded ${bioMode === 'input' ? 'text-purple-300' : 'text-gray-500'}`}
                >
                  手动输入
                </button>
              </div>
            </div>

            <div className="text-[10px] text-gray-500 mb-2 leading-relaxed">
              {isBioRequired
                  ? "开启必填后，必须手动输入或由 AI 智能生成角色背景才能进入酒馆。"
                  : "当前为非必填。若留空直接进入游戏，系统将赋予您一个神秘的开局，由 AI 在后续对话中自行推演您的过去。"}
            </div>

            {bioMode === 'input' ? (
                <textarea
                    value={setup.playerBio}
                    onChange={(e) => setSetup({ playerBio: e.target.value })}
                    placeholder="描述你的角色背景、性格、外貌等..."
                    rows={2}
                    className="w-full px-3 py-2 rounded-lg bg-gray-800/50 border-transparent focus:bg-gray-800/80 focus:outline-none text-white placeholder-gray-400 text-sm resize-none transition-all shadow-inner"
                />
            ) : (
                <div className={`p-3 rounded-lg border transition-all text-sm min-h-[60px] ${
                    isGenerating ? 'bg-purple-500/5 border-purple-500/30' : 'bg-gray-800/30 border-gray-700 text-gray-300'
                }`}>
                  {isGenerating ? (
                      <div className="flex flex-col items-center justify-center py-2 gap-2">
                        <div className="flex gap-1">
                          <motion.span animate={{ scale: [1, 1.5, 1] }} transition={{ repeat: Infinity, duration: 1 }} className="w-1.5 h-1.5 bg-purple-400 rounded-full" />
                          <motion.span animate={{ scale: [1, 1.5, 1] }} transition={{ repeat: Infinity, duration: 1, delay: 0.2 }} className="w-1.5 h-1.5 bg-purple-400 rounded-full" />
                          <motion.span animate={{ scale: [1, 1.5, 1] }} transition={{ repeat: Infinity, duration: 1, delay: 0.4 }} className="w-1.5 h-1.5 bg-purple-400 rounded-full" />
                        </div>
                        <span className="text-purple-300 text-xs font-medium animate-pulse">正在编织你的传奇背景...</span>
                      </div>
                  ) : setup.playerBio ? (
                      <div className="leading-relaxed">{setup.playerBio}</div>
                  ) : (
                      <span className="text-gray-500">点击"随机生成"或切换到"手动输入"</span>
                  )}
                </div>
            )}
          </div>

          {/* 模型配置 */}
          <div className="mb-4">
            <button
                onClick={() => setShowModelConfig(!showModelConfig)}
                className="w-full py-2 text-xs text-gray-400 hover:text-white transition-colors flex items-center justify-center gap-1"
            >
              <span>⚙️</span>
              <span>{showModelConfig ? '收起' : '配置模型'}</span>
            </button>

            {showModelConfig && (
                <div className="mt-2 p-3 rounded-lg bg-gray-800/30 border border-gray-700 space-y-2">
                  <div>
                    <label className="text-xs text-gray-400 block mb-1">Provider</label>
                    <select
                        value={modelConfig.provider}
                        onChange={(e) => {
                          const newProvider = e.target.value as 'ollama' | 'deepseek' | 'lmstudio';
                          setModelConfig(getDefaultModelConfig(newProvider));
                        }}
                        className="w-full px-2 py-1.5 rounded bg-gray-800 border border-gray-600 text-sm text-white"
                    >
                      <option value="ollama">Ollama (本地)</option>
                      <option value="lmstudio">LM Studio (本地)</option>
                      <option value="deepseek">DeepSeek</option>
                    </select>
                  </div>

                  <div>
                    <label className="text-xs text-gray-400 block mb-1">模型名称</label>
                    <input
                        type="text"
                        value={modelConfig.modelName}
                        onChange={(e) => setModelConfig({ modelName: e.target.value })}
                        placeholder="如: qwen3.5:9b"
                        className="w-full px-2 py-1.5 rounded bg-gray-800 border border-gray-600 text-sm text-white"
                    />
                  </div>

                  {modelConfig.provider !== 'ollama' && (
                      <>
                        {modelConfig.provider !== 'lmstudio' && (
                        <div>
                          <label className="text-xs text-gray-400 block mb-1">API Key</label>
                          <input
                              type="password"
                              value={modelConfig.apiKey || ''}
                              onChange={(e) => setModelConfig({ apiKey: e.target.value })}
                              placeholder="sk-..."
                              className="w-full px-2 py-1.5 rounded bg-gray-800 border border-gray-600 text-sm text-white"
                          />
                        </div>
                        )}
                        <div>
                          <label className="text-xs text-gray-400 block mb-1">API URL</label>
                          <input
                              type="text"
                              value={modelConfig.baseUrl || ''}
                              onChange={(e) => setModelConfig({ baseUrl: e.target.value })}
                              placeholder={modelConfig.provider === 'lmstudio' ? '/lmstudio/v1' : 'https://api.xxx.com'}
                              className="w-full px-2 py-1.5 rounded bg-gray-800 border border-gray-600 text-sm text-white"
                          />
                        </div>
                      </>
                  )}

                  {modelConfig.provider === 'ollama' && (
                      <div>
                        <label className="text-xs text-gray-400 block mb-1">Ollama URL</label>
                        <input
                            type="text"
                            value={modelConfig.baseUrl || '/api'}
                            onChange={(e) => setModelConfig({ baseUrl: e.target.value })}
                            placeholder="/api"
                            className="w-full px-2 py-1.5 rounded bg-gray-800 border border-gray-600 text-sm text-white"
                        />
                      </div>
                  )}

                  {modelConfig.provider === 'deepseek' && (
                      <div className="space-y-1">
                        <label className="text-xs text-gray-400 block mb-1">深度思考</label>
                        <div className="grid grid-cols-2 gap-2">
                          <button
                              onClick={() => setModelConfig({ thinkEnabled: false })}
                              className={`px-2 py-1.5 text-[10px] rounded border transition-all ${
                                  !modelConfig.thinkEnabled
                                      ? 'bg-emerald-500/20 border-emerald-500/50 text-emerald-300 shadow-[0_0_8px_rgba(16,185,129,0.3)]'
                                      : 'bg-gray-800/50 border-gray-700 text-gray-500 hover:text-gray-300 hover:border-gray-500'
                              }`}
                          >
                            ⚡ 关闭
                          </button>
                          <button
                              onClick={() => setModelConfig({ thinkEnabled: true })}
                              className={`px-2 py-1.5 text-[10px] rounded border transition-all ${
                                  modelConfig.thinkEnabled
                                      ? 'bg-amber-500/20 border-amber-500/50 text-amber-300 shadow-[0_0_8px_rgba(245,158,11,0.3)]'
                                      : 'bg-gray-800/50 border-gray-700 text-gray-500 hover:text-gray-300 hover:border-gray-500'
                              }`}
                          >
                            🧠 开启
                          </button>
                        </div>
                        {modelConfig.thinkEnabled && (
                            <p className="text-[9px] text-amber-400/60 mt-0.5">开启后回复较慢，但推理更深入</p>
                        )}
                      </div>
                  )}

                  <div className="space-y-1">
                    <label className="text-xs text-gray-400 block mb-1">叙事风格</label>
                    <div className="grid grid-cols-3 gap-2">
                      {(['concise', 'balanced', 'detailed'] as NonNullable<ModelConfig['narrativeLength']>[]).map((mode) => (
                          <button
                              key={mode}
                              onClick={() => setModelConfig({ narrativeLength: mode })}
                              className={`px-2 py-1.5 text-[10px] rounded border transition-all ${
                                  modelConfig.narrativeLength === mode
                                      ? 'bg-purple-500/20 border-purple-500/50 text-purple-300 shadow-[0_0_8px_rgba(168,85,247,0.3)]'
                                      : 'bg-gray-800/50 border-gray-700 text-gray-500 hover:text-gray-300 hover:border-gray-500'
                              }`}
                          >
                            {mode === 'concise' ? '⚡ 极速' : mode === 'balanced' ? '⚖️ 均衡' : '📖 沉浸'}
                          </button>
                      ))}
                    </div>
                  </div>
                </div>
            )}
          </div>

          {/* 历史记录回顾 */}
          {adventureHistory.length > 0 && (
              <div className="mb-6">
                <label className="block text-xs sm:text-sm font-medium text-gray-300 mb-3">往期冒险回顾</label>
                <div className="space-y-2 max-h-[300px] overflow-y-auto pr-2 scrollbar-thin">
                  {adventureHistory.map((record) => (
                      <div key={record.id} className="glass-card p-3 bg-white/5 flex flex-col gap-2 relative group shadow-sm border-transparent hover:bg-white/10 transition-colors">
                        <div className="flex justify-between items-start">
                          <div>
                            <div className="text-sm font-bold text-white">{record.setup.playerName}</div>
                            <div className="text-[10px] text-gray-500">{record.date}</div>
                          </div>
                          <div className="flex items-center gap-2">
                            <button
                                onClick={() => onLoadHistory?.(record)}
                                className={`px-2 py-1 text-[10px] rounded transition-colors ${
                                    record.isFinished
                                        ? 'bg-purple-500/20 text-purple-300 hover:bg-purple-500/30'
                                        : 'bg-green-500/20 text-green-300 hover:bg-green-500/30'
                                }`}
                            >
                              {record.isFinished ? '复刻配置' : '继续冒险'}
                            </button>
                            <button
                                onClick={() => deleteHistory(record.id)}
                                className="p-1 text-gray-500 hover:text-red-400 transition-colors"
                            >
                              🗑️
                            </button>
                          </div>
                        </div>
                        <div className="text-xs text-gray-400">
                          <span className="text-blue-400">{record.setup.playerClass}</span> ·
                          <span className="ml-1">{record.isFinished ? (record.finalTitle || '结局') : '未完待续...'}</span>
                        </div>
                        <div className="flex flex-wrap items-center gap-2 text-[10px] text-gray-500">
                          <span>世界：{record.customWorldConfig?.title || getWorldConfig(record.setup.worldType, record.customWorldConfig || null).title}</span>
                          <span>回合：{record.roundCount}</span>
                          {!record.isFinished && (
                              <span>可选项：{record.pendingOptions?.length || 0}</span>
                          )}
                        </div>
                        <div className="text-[10px] text-gray-500 italic line-clamp-1">
                          {record.isFinished
                              ? record.finalComment
                              : record.pendingEvent || record.history.filter((msg) => msg.role === 'assistant').at(-1)?.content || '冒险正在进行中，点击上方继续。'}
                        </div>
                      </div>
                  ))}
                </div>
              </div>
          )}

          {/* 开始按钮 */}
          <div className="flex justify-center w-full mt-6">
            <motion.button
                whileTap={{ scale: 0.98 }}
                onClick={() => {
                  if (isReady) {
                    window.dispatchEvent(new CustomEvent('setupComplete', {
                      detail: { name, playerClass: selectedClass, worldType: setup.worldType, playerBio: setup.playerBio }
                    }));
                  } else {
                    setAttemptedNext(true);
                  }
                }}
                className={`relative w-2/3 sm:w-1/3 md:w-1/4 py-3 sm:py-4 rounded-lg font-bold text-sm sm:text-base transition-all overflow-hidden ${
                    isReady
                        ? 'text-white hover:brightness-125'
                        : 'bg-gray-800/50 text-gray-500 border border-gray-700/50 backdrop-blur-sm'
                }`}
                style={isReady ? {
                  background: `linear-gradient(135deg, rgba(255,255,255,0.3) 0%, rgba(168,85,247,0.4) 40%, rgba(236,72,153,0.9) 100%)`,
                  borderTop: '1px solid rgba(255,255,255,1)',
                  borderLeft: '1px solid rgba(255,255,255,0.6)',
                  borderBottom: '1px solid rgba(236,72,153,1)',
                  borderRight: '1px solid rgba(236,72,153,0.6)',
                  boxShadow: 'inset 0 -10px 25px rgba(236,72,153,1), inset 0 5px 20px rgba(255,255,255,0.5), 0 0 30px rgba(236,72,153,0.8), 0 0 40px rgba(168,85,247,0.5)',
                  backdropFilter: 'blur(12px)',
                  WebkitBackdropFilter: 'blur(12px)',
                } : {}}
                animate={attemptedNext && !isReady ? { x: [-5, 5, -5, 5, 0] } : {}}
                transition={{ duration: 0.4 }}
            >
          <span className="relative z-10 drop-shadow-[0_0_8px_rgba(255,255,255,0.8)]">
            {isReady ? '下一步 →' : '请完善角色信息'}
          </span>
            </motion.button>
          </div>
        </motion.div>
      </div>
  );
}
