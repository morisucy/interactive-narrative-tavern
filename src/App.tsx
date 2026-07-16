import { AnimatePresence, motion, useMotionValue, useTransform, animate, type PanInfo } from 'framer-motion';
import { useEffect, useState, useRef } from 'react';
import { useGameStore } from './store/useGameStore';
import { SetupView } from './components/SetupView';
import { CharacterCreationView } from './components/CharacterCreationView';
import { GameplayView } from './components/GameplayView';
import { EndgameView } from './components/EndgameView';
import { CustomWorldUploadView } from './components/CustomWorldUploadView';
import { FLUID_BACKGROUND_PRESET_OPTIONS, FluidBackground, type FluidBackgroundPreset } from './components/FluidBackground';
import { LoginView } from './components/LoginView';
import { usePlayerAuth } from './components/PlayerAuthProvider';
import { parseCustomWorld, generateOpening } from './services/llmService';
import { projectPlayerMenus, type PlayerMenuItem } from './services/playerQueries';
import type { AdventureRecord, WorldType, DynamicAttribute, LLMResponsePayload } from './types';

export type SetupPhase = 'setup' | 'creation' | 'playing' | 'endgame' | 'custom';

const BACKGROUND_PRESET_STORAGE_KEY = 'interactive-narrative-tavern.background-preset';

function getInitialBackgroundPreset(): FluidBackgroundPreset {
  if (typeof window === 'undefined') {
    return 'verdantMist';
  }

  const savedPreset = window.localStorage.getItem(BACKGROUND_PRESET_STORAGE_KEY);
  return FLUID_BACKGROUND_PRESET_OPTIONS.some((option) => option.value === savedPreset)
    ? (savedPreset as FluidBackgroundPreset)
    : 'verdantMist';
}

function App() {
  const {
    setup,
    addHistory,
    setSetup,
    setAttributes,
    setTalents,
    initAttributesForWorld,
    modelConfig,
    setLoading,
    loadFromHistory,
    setCustomWorldConfig,
    customWorldConfig,
    setPendingOptions,
    endGame,
    refreshAdventureHistory,
    characterInfo,
    setCharacterInfo
  } = useGameStore();
  const { authentication, isReady: isAuthReady, logout } = usePlayerAuth();
  const [setupPhase, setSetupPhase] = useState<SetupPhase>('setup');
  const [backgroundPreset, setBackgroundPreset] = useState<FluidBackgroundPreset>(getInitialBackgroundPreset);
  const [isBackgroundPreview, setIsBackgroundPreview] = useState(false);

  const [mode, setMode] = useState<'preset' | 'custom'>('preset');
  const [setupData, setSetupData] = useState({ name: '', worldType: 'fantasy' as WorldType, backstory: '' });
  // 开场白生成阶段的初始选项（生成完开场白后自动生成）
  const [openingInitialOptions, setOpeningInitialOptions] = useState<LLMResponsePayload['next_options']>([]);
  const [activePath, setActivePath] = useState(() => window.location.pathname || '/');
  const isCustomModeReady = mode === 'custom' && Boolean(customWorldConfig);
  const currentUser = authentication?.user ?? null;
  const capabilities = authentication?.capabilities ?? null;
  const playerMenus = capabilities ? projectPlayerMenus(capabilities) : [];
  const isAuthenticated = Boolean(currentUser?.userId);
  const authUser = currentUser;
  const canPlay = currentUser?.status === 'ACTIVE' && capabilities?.featureFlags?.['gameplay.core'] === true;
  const canUseCustomWorld = Boolean(capabilities?.featureFlags?.['gameplay.custom-world']);

  useEffect(() => {
    if (!canPlay) {
      return;
    }
    void refreshAdventureHistory();
  }, [canPlay, refreshAdventureHistory]);

  useEffect(() => {
    if (!canUseCustomWorld && mode === 'custom') {
      setMode('preset');
    }
  }, [canUseCustomWorld, mode]);

  useEffect(() => {
    const handleNavigation = () => setActivePath(window.location.pathname || '/');
    window.addEventListener('popstate', handleNavigation);
    return () => window.removeEventListener('popstate', handleNavigation);
  }, []);

  const navigate = (path: string) => {
    window.history.pushState({}, '', path);
    setActivePath(path);
  };

  useEffect(() => {
    window.localStorage.setItem(BACKGROUND_PRESET_STORAGE_KEY, backgroundPreset);
  }, [backgroundPreset]);

  useEffect(() => {
    // 仅当 preset 模式下 worldType 已变为 custom_world（如加载历史记录）时，自动同步切换到 custom 模式
    if (mode === 'preset' && setup.worldType === 'custom_world' && customWorldConfig) {
      const timer = setTimeout(() => setMode('custom'), 0);
      return () => clearTimeout(timer);
    }
  }, [customWorldConfig, mode, setup.worldType]);

  useEffect(() => {
    const handleSetupComplete = (event: Event) => {
      const e = event as CustomEvent<typeof setupData & { characterInfo?: { playerClass: string; appearance: string; gender: string } }>;
      setSetupData({ name: e.detail.name, worldType: e.detail.worldType, backstory: e.detail.backstory });
      setSetup({
        playerName: e.detail.name,
        worldType: e.detail.worldType,
        backstory: e.detail.backstory,
      });
      if (e.detail.characterInfo) {
        setCharacterInfo(e.detail.characterInfo);
      }
      initAttributesForWorld(e.detail.worldType);
      setSetupPhase('creation');
    };
    window.addEventListener('setupComplete', handleSetupComplete);

    const handleBackToSetup = () => {
      setCustomWorldConfig(null);
      setMode('preset');
      setSetupPhase('setup');
    };
    window.addEventListener('backToSetup', handleBackToSetup as EventListener);

    // Bug 5 修复：监听自定义世界解析完成事件
    const handleCustomWorldReady = async (event: Event) => {
      const e = event as CustomEvent<string | { parsedWorld: Awaited<ReturnType<typeof parseCustomWorld>> }>;
      const detail = e.detail;

      if (typeof detail === 'object' && detail !== null && 'parsedWorld' in detail && detail.parsedWorld) {
        const { parsedWorld } = detail;
        setCustomWorldConfig(parsedWorld);
        setSetup({
          playerName: '',
          backstory: '',
          worldType: 'custom_world' as WorldType,
        });
        setSetupData({ name: '', backstory: '', worldType: 'custom_world' as WorldType });
        setMode('custom');
        setSetupPhase('setup');
        setOpeningInitialOptions([]);
        setPendingOptions([]);
      }
      else if (typeof detail === 'string') {
        setLoading(true);
        try {
          const parsed = await parseCustomWorld(detail, useGameStore.getState().modelConfig);
          if (parsed) {
            setCustomWorldConfig(parsed);
            setSetup({
              playerName: '',
              backstory: '',
              worldType: 'custom_world' as WorldType,
            });
            setSetupData({ name: '', backstory: '', worldType: 'custom_world' as WorldType });
            setMode('custom');
            setSetupPhase('setup');
            setOpeningInitialOptions([]);
            setPendingOptions([]);
          }
        } finally {
          setLoading(false);
        }
      }
    };
    window.addEventListener('customWorldReady', handleCustomWorldReady);

    return () => {
      window.removeEventListener('setupComplete', handleSetupComplete);
      window.removeEventListener('backToSetup', handleBackToSetup);
      window.removeEventListener('customWorldReady', handleCustomWorldReady);
    };
  }, [initAttributesForWorld, setCustomWorldConfig, setLoading, setPendingOptions, setSetup, setCharacterInfo, setupData]);
  const handleConfirmCreation = async (attrs: { id: string; value: number }[], talentIds: string[]) => {
    const dynamicAttrs: DynamicAttribute[] = attrs.map(a => ({ id: a.id, value: a.value }));
    setAttributes(dynamicAttrs);
    setTalents(talentIds);

    // 先清理旧数据，防止题材串扰
    useGameStore.getState().clearHistory();
    setOpeningInitialOptions([]);
    setPendingOptions([]);
    setLoading(true);
    setSetupPhase('playing'); // 立即跳转到游戏界面展示 loading

    try {
      const currentSessionId = useGameStore.getState().sessionId;
      const openingRes = await generateOpening(useGameStore.getState().setup, customWorldConfig, modelConfig);

      if (useGameStore.getState().sessionId !== currentSessionId) {
        console.log('Detected stale opening session, skipping.');
        return;
      }

      if (openingRes) {
        addHistory({ role: 'assistant', content: openingRes.story_text });
        setOpeningInitialOptions(openingRes.next_options);
        setPendingOptions(openingRes.next_options);
      } else {
        // 降级处理
        const fallbackText = `${setupData.name}来到了${setupData.worldType === 'custom_world' ? '未知' : setupData.worldType}的世界，旅程即将开始...`;
        addHistory({ role: 'assistant', content: fallbackText });
        const fallbackOptions = [
          { text: '小心翼翼地观察四周', impact: {} },
          { text: '试图大声呼救', impact: {} },
          { text: '检查身上的随身物品', impact: {} },
        ];
        setOpeningInitialOptions(fallbackOptions);
        setPendingOptions(fallbackOptions);
      }

      // 确保在切换到 playing 前保存一次初始状态
      setTimeout(() => {
        void useGameStore.getState().saveCurrentToHistory();
      }, 100);
    } catch (error) {
      console.error('Failed to generate opening:', error);
      // 降级处理
      addHistory({ role: 'assistant', content: '命运的开篇似乎由于虚空的干扰而变得模糊...但你的脚步并未停歇。' });
      const fallbackOptions = [
        { text: '环顾四周', impact: {} },
        { text: '检查行囊', impact: {} },
        { text: '大声呼喊', impact: {} },
      ];
      setOpeningInitialOptions(fallbackOptions);
      setPendingOptions(fallbackOptions);
    } finally {
      setLoading(false);
    }
  };

  const handleBackToSetup = () => {
    setMode('preset');
    setSetupPhase('setup');
    setOpeningInitialOptions([]);
  };

  const handleEndGame = () => {
    // 先由 store 判定结局路线并进入终局状态
    endGame();
    // Bug 3 修复：只用 setupPhase 控制视图，不再设置 store phase
    setSetupPhase('endgame');
  };

  // Bug 6 修复：提供 onRestart 回调，重置本地 setupPhase
  const handleRestart = () => {
    setMode('preset');
    setSetupPhase('setup');
    setOpeningInitialOptions([]);
    setSetupData({ name: '', worldType: 'fantasy', backstory: '' });
    setCustomWorldConfig(null);
  };

  const handleLoadHistory = async (record: AdventureRecord) => {
    await loadFromHistory(record);
    const nextRecord = useGameStore.getState().adventureHistory.find((item) => item.id === record.id) || record;
    setOpeningInitialOptions(nextRecord.pendingOptions || []);
    setSetupData({
      name: nextRecord.setup.playerName,
      worldType: nextRecord.setup.worldType,
      backstory: nextRecord.setup.backstory,
    });
    setMode(nextRecord.setup.worldType === 'custom_world' ? 'custom' : 'preset');

    if (!nextRecord.isFinished) {
      setSetupPhase('playing');
    } else {
      setSetupPhase('setup');
    }
  };

  return (
      <AnimatePresence mode="wait">
        <div className="app-container">
          {/* 极致流畅的纯 CSS 流体背景 */}
          <FluidBackground preset={backgroundPreset} />

          <div className="fixed left-4 top-4 z-50 hidden max-w-[calc(100vw-2rem)] rounded-2xl border border-white/10 bg-slate-950/60 px-3 py-3 shadow-[0_12px_40px_rgba(0,0,0,0.35)] backdrop-blur-xl sm:block">
            <div className="mb-2 text-[11px] uppercase tracking-[0.24em] text-cyan-200/90">Background</div>
            <div className="flex flex-wrap gap-2">
              {FLUID_BACKGROUND_PRESET_OPTIONS.map((option) => {
                const isActive = option.value === backgroundPreset;
                return (
                  <button
                    key={option.value}
                    type="button"
                    onClick={() => setBackgroundPreset(option.value)}
                    className={`rounded-full border px-3 py-2 text-left text-xs transition ${
                      isActive
                        ? 'border-cyan-300/50 bg-cyan-300/18 text-cyan-100 shadow-[0_0_20px_rgba(56,189,248,0.15)]'
                        : 'border-white/10 bg-white/5 text-gray-300 hover:border-cyan-300/30 hover:bg-cyan-300/10'
                    }`}
                    title={option.description}
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
            <button
              type="button"
              onClick={() => setIsBackgroundPreview((value) => !value)}
              className={`mt-3 w-full rounded-full border px-3 py-2 text-xs transition ${
                isBackgroundPreview
                  ? 'border-emerald-300/60 bg-emerald-300/18 text-emerald-100 shadow-[0_0_24px_rgba(52,211,153,0.18)]'
                  : 'border-white/10 bg-white/5 text-gray-300 hover:border-emerald-300/30 hover:bg-emerald-300/10'
              }`}
            >
              {isBackgroundPreview ? '恢复界面' : '只看背景'}
            </button>
          </div>

          {isBackgroundPreview ? null : !isAuthReady ? (
            <div className="min-h-screen w-full flex items-center justify-center">
              <div className="glass-card px-6 py-5 text-sm text-gray-300">正在恢复登录状态...</div>
            </div>
          ) : !isAuthenticated ? (
            <LoginView />
          ) : !canPlay ? (
            <AccountAccessStatus
              email={authUser?.email}
              pendingVerification={authUser?.status === 'PENDING_VERIFICATION'}
              onLogout={() => void logout()}
            />
          ) : (
            <>
              <PlayerMenuNavigation items={playerMenus} activePath={activePath} onNavigate={navigate} />
              {activePath === '/account' ? (
                <PlayerAccountView
                  email={authUser?.email}
                  nickname={authUser?.profile?.displayName || authUser?.nickname || 'Player'}
                  roles={capabilities?.roles ?? []}
                  quotaName={capabilities?.currentQuota?.planName}
                  onLogout={() => void logout()}
                />
              ) : (
                <>
              <div className="fixed right-3 top-3 z-50 flex items-center gap-3 sm:right-4 sm:top-4">
            <div className="glass-card hidden px-4 py-3 text-xs sm:block sm:text-sm">
              <div className="text-white font-semibold">{authUser?.profile?.displayName || authUser?.nickname}</div>
              <div className="mt-1 text-gray-400">
                {(authUser?.role || capabilities?.roles?.[0] || 'USER')} · {authUser?.email}
              </div>
            </div>
            <button
              type="button"
              onClick={() => {
                void logout();
              }}
              className="glass-card min-h-10 px-3 py-2 text-xs text-rose-100 transition hover:bg-rose-400/10 sm:px-4 sm:py-3 sm:text-sm"
            >
              退出登录
            </button>
          </div>

          {/* 仿 iOS 液态玻璃拖拽切换按钮 */}
          {setupPhase === 'setup' && (
              <div className="fixed left-1/2 top-20 z-50 -translate-x-1/2 sm:top-6">
                <LiquidToggle mode={mode} setMode={setMode} canUseCustomWorld={canUseCustomWorld} />
              </div>
          )}

          {setupPhase === 'setup' && (
              <div className="w-full overflow-hidden pt-36 sm:pt-20">
                <AnimatePresence mode="popLayout">
                  {mode === 'custom' && !isCustomModeReady ? (
                      <motion.div
                          key="custom"
                          initial={{ opacity: 0, x: 20 }}
                          animate={{ opacity: 1, x: 0 }}
                          exit={{ opacity: 0, x: -20 }}
                          transition={{ type: "spring", stiffness: 300, damping: 30 }}
                      >
                        <CustomWorldUploadView />
                      </motion.div>
                  ) : (
                      <motion.div
                          key={isCustomModeReady ? 'custom-setup' : 'preset'}
                          initial={{ opacity: 0, x: -20 }}
                          animate={{ opacity: 1, x: 0 }}
                          exit={{ opacity: 0, x: 20 }}
                          transition={{ type: "spring", stiffness: 300, damping: 30 }}
                      >
                        <SetupView
                            key={`setup-${setupData.name}-${setupData.worldType}-${setupData.backstory}`}
                            onLoadHistory={handleLoadHistory}
                        />
                      </motion.div>
                  )}
                </AnimatePresence>
              </div>
          )}

          {setupPhase === 'creation' && (
              <motion.div key="creation" initial={{ opacity: 0 }} animate={{ opacity: 1 }}>
                <CharacterCreationView
                    setupData={setupData}
                    characterInfo={characterInfo}
                    onConfirm={handleConfirmCreation}
                    onBack={handleBackToSetup}
                />
              </motion.div>
          )}

          {/* Bug 3 修复：只用 setupPhase 控制，避免 playing 和 endgame 同时渲染 */}
          {setupPhase === 'playing' && (
              <motion.div key="playing" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }}>
                <GameplayView
                    key={`playing-${openingInitialOptions.map((opt) => opt.text).join('|')}`}
                    onEndGame={handleEndGame}
                    onExitToSetup={handleRestart}
                    initialOptions={openingInitialOptions}
                />
              </motion.div>
          )}

          {setupPhase === 'endgame' && (
              <motion.div key="endgame" initial={{ opacity: 0 }} animate={{ opacity: 1 }}>
                <EndgameView onRestart={handleRestart} />
              </motion.div>
          )}
                </>
              )}
            </>
          )}
        </div>
      </AnimatePresence>
  );
}

function PlayerMenuNavigation({
  items,
  activePath,
  onNavigate,
}: {
  items: PlayerMenuItem[];
  activePath: string;
  onNavigate: (path: string) => void;
}) {
  if (items.length === 0) return null;

  return (
    <nav aria-label="玩家导航" className="fixed bottom-4 left-1/2 z-50 flex max-w-[calc(100vw-2rem)] -translate-x-1/2 gap-1 rounded-xl border border-white/10 bg-slate-950/85 p-1 shadow-2xl backdrop-blur-xl">
      {items.map(item => (
        <button
          key={item.code}
          type="button"
          onClick={() => onNavigate(item.path)}
          className={`min-h-10 whitespace-nowrap rounded-lg px-4 text-sm transition ${
            activePath === item.path
              ? 'bg-cyan-300 text-slate-950'
              : 'text-gray-200 hover:bg-white/10'
          }`}
        >
          {item.label}
        </button>
      ))}
    </nav>
  );
}

function PlayerAccountView({
  email,
  nickname,
  roles,
  quotaName,
  onLogout,
}: {
  email?: string | null;
  nickname: string;
  roles: string[];
  quotaName?: string;
  onLogout: () => void;
}) {
  return (
    <main className="flex min-h-screen w-full items-center justify-center px-4 pb-24 pt-40 sm:p-6 sm:pb-24">
      <section className="glass-card neon-container w-full max-w-lg p-6 sm:p-8">
        <p className="text-xs font-semibold uppercase tracking-[0.2em] text-cyan-200">Account</p>
        <h1 className="mt-4 text-2xl font-bold text-white">{nickname}</h1>
        <dl className="mt-6 space-y-4 text-sm">
          <div>
            <dt className="text-gray-500">邮箱</dt>
            <dd className="mt-1 break-all text-gray-100">{email || '-'}</dd>
          </div>
          <div>
            <dt className="text-gray-500">角色</dt>
            <dd className="mt-1 text-gray-100">{roles.join(', ') || '-'}</dd>
          </div>
          <div>
            <dt className="text-gray-500">配额方案</dt>
            <dd className="mt-1 text-gray-100">{quotaName || '-'}</dd>
          </div>
        </dl>
        <button
          type="button"
          onClick={onLogout}
          className="mt-8 min-h-11 w-full rounded-xl border border-rose-300/20 bg-rose-400/10 px-4 text-sm font-semibold text-rose-100 transition hover:bg-rose-400/20"
        >
          退出登录
        </button>
      </section>
    </main>
  );
}

function AccountAccessStatus({
  email,
  pendingVerification,
  onLogout,
}: {
  email?: string | null;
  pendingVerification: boolean;
  onLogout: () => void;
}) {
  return (
    <main className="flex min-h-screen w-full items-center justify-center p-4 sm:p-6">
      <section className="glass-card neon-container w-full max-w-md p-6 text-center sm:p-8">
        <p className="text-xs font-semibold uppercase tracking-[0.2em] text-amber-200">Account Status</p>
        <h1 className="mt-4 text-2xl font-bold text-white">
          {pendingVerification ? '请验证邮箱' : '暂不可开始冒险'}
        </h1>
        <p className="mt-3 text-sm leading-6 text-gray-300">
          {pendingVerification
            ? `验证邮件已发送至 ${email ?? '你的邮箱'}。验证完成后重新登录即可继续。`
            : '当前账号尚未获得冒险权限。'}
        </p>
        <button
          type="button"
          onClick={onLogout}
          className="mt-6 rounded-xl border border-white/15 px-4 py-2.5 text-sm text-white transition hover:bg-white/10"
        >
          退出登录
        </button>
      </section>
    </main>
  );
}

interface LiquidToggleProps {
  mode: 'preset' | 'custom';
  setMode: (mode: 'preset' | 'custom') => void;
  canUseCustomWorld: boolean;
}

function LiquidToggle({ mode, setMode, canUseCustomWorld }: LiquidToggleProps) {
  const containerWidth = 240;
  const pillWidth = 120;
  const maxDrag = containerWidth - pillWidth;

  const x = useMotionValue(mode === 'preset' ? 0 : maxDrag);
  const containerRef = useRef<HTMLDivElement>(null);

  // 模拟液态拉伸效果：拖动时横向拉伸
  const scaleX = useTransform(x, [0, maxDrag / 2, maxDrag], [1, 1.25, 1]);
  const scale = useMotionValue(1);

  // 文字缩放与透明度跟随指示器位置 - 提高非激活状态亮度
  const opacityPreset = useTransform(x, [0, maxDrag], [1, 0.7]);
  const opacityCustom = useTransform(x, [0, maxDrag], [0.7, 1]);
  const scalePreset = useTransform(x, [0, maxDrag], [1.1, 0.9]);
  const scaleCustom = useTransform(x, [0, maxDrag], [0.9, 1.1]);

  useEffect(() => {
    const target = mode === 'preset' ? 0 : maxDrag;
    if (x.get() !== target) {
      animate(x, target, {
        type: "spring",
        stiffness: 400,
        damping: 30
      });
    }
  }, [mode, x, maxDrag]);

  if (!canUseCustomWorld) {
    return (
      <div className="glass-card px-5 py-3 text-xs sm:text-sm text-gray-200">
        当前账号只开放预设世界冒险
      </div>
    );
  }

  const handlePressStart = () => {
    scale.set(1.05); // 按压缩放更克制
  };

  const handlePressEnd = () => {
    scale.set(1);
  };

  const handleDragEnd = (_: MouseEvent | TouchEvent | PointerEvent, info: PanInfo) => {
    handlePressEnd();
    const currentX = x.get();
    const threshold = maxDrag / 2;

    // 快速划动切换
    if (Math.abs(info.velocity.x) > 400) {
      const nextMode = info.velocity.x > 0 ? 'custom' : 'preset';
      setMode(nextMode);
      x.set(nextMode === 'preset' ? 0 : maxDrag);
      return;
    }

    if (currentX > threshold) {
      setMode('custom');
      x.set(maxDrag);
    } else {
      setMode('preset');
      x.set(0);
    }
  };

  return (
      <div
          ref={containerRef}
          className="relative w-[240px] h-[52px] rounded-full flex items-center select-none overflow-visible"
      >
        {/* 液态玻璃背景层：lens + refraction + caustic + HDR glow */}
        <div className="absolute inset-0 rounded-full liquid-glass-bg pointer-events-none overflow-hidden" />
        
        {/* iOS 轨道槽感 - 纯净无边框 */}
        <div className="absolute inset-0 rounded-full bg-black/10 pointer-events-none" />

        {/* 核心玻璃滑块层 - 纯白边缘 */}
        <div className="absolute inset-0 pointer-events-none overflow-visible z-10">
          <motion.div
              style={{ x, scaleX, scale }}
              className="absolute left-0 top-0 bottom-0 w-1/2 rounded-full bg-white/20 backdrop-blur-md border-[1.5px] border-white shadow-[0_0_20px_rgba(255,255,255,0.4),inset_0_0_10px_rgba(255,255,255,0.8)]"
          />
        </div>

        {/* 补充：为了增强 iOS 的“灵动感”，我们给指示器加一个极其微弱的光晕 */}
        <motion.div
            style={{ x, scale }}
            className="absolute left-0 top-0 bottom-0 w-1/2 rounded-full bg-gradient-to-r from-indigo-500/20 via-purple-500/20 to-pink-500/20 pointer-events-none z-10"
        />

        {/* 核心交互层 */}
        <motion.div
            drag="x"
            dragConstraints={{ left: 0, right: maxDrag }}
            dragElastic={0.1}
            dragMomentum={false}
            onPointerDown={handlePressStart}
            onPointerUp={handlePressEnd}
            onPointerCancel={handlePressEnd}
            onDragEnd={handleDragEnd}
            onTap={() => setMode(mode === 'preset' ? 'custom' : 'preset')}
            style={{ x }}
            className="absolute left-0 top-0 bottom-0 w-1/2 rounded-full cursor-grab active:cursor-grabbing z-30"
        />

        {/* 文字标签层 */}
        <div className="relative z-20 w-full flex h-full pointer-events-none">
          <div className="flex-1 flex items-center justify-center">
            <motion.span
                style={{ opacity: opacityPreset, scale: scalePreset }}
                className="text-[12px] font-black tracking-wider text-white drop-shadow-md"
            >
              🎯 预设世界
            </motion.span>
          </div>
          <div className="flex-1 flex items-center justify-center">
            <motion.span
                style={{ opacity: opacityCustom, scale: scaleCustom }}
                className="text-[12px] font-black tracking-wider text-white drop-shadow-md"
            >
              ✨ 自定义
            </motion.span>
          </div>
        </div>

        {/* 底部快速点击区域 */}
        <div className="absolute inset-0 flex z-10">
          <div className="flex-1" onClick={() => setMode('preset')} />
          <div className="flex-1" onClick={() => setMode('custom')} />
        </div>
      </div>
  );
}

export default App;
