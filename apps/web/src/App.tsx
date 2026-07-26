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
import { EmailVerificationView } from './components/EmailVerificationView';
import { PasswordResetView } from './components/PasswordResetView';
import {
  clearCapturedEmailVerificationToken,
  readCapturedEmailVerificationToken,
} from './services/emailVerification';
import {
  clearCapturedPasswordResetToken,
  readCapturedPasswordResetToken,
} from './services/passwordReset';
import { usePlayerAuth } from './components/PlayerAuthProvider';
import { generatePrivateWorld } from './services/worldClient';
import { projectPlayerMenus, resolvePlayerRoute, type PlayerMenuItem } from './services/playerQueries';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getMyQuota, playerQuotaQueryKey } from './services/quotaClient';
import {
  cachePlayerAdventure,
  invalidatePlayerAdventureQueries,
  playerActiveAttemptQueryOptions,
  playerAdventureQueryOptions,
  playerQueryClient,
} from './services/playerQueries';
import {
  createDraftAdventure,
  createLegacySuccessor,
  mapAdventureToRecord,
  startOpeningAttempt,
  type AdventureAttributeOption,
  type AdventureTalentOption,
  type GenerationAttempt,
  type PlayerAdventure,
} from './services/adventureClient';
import {
  recoverGenerationAttempt,
  runGenerationAttempt,
  stopGenerationAttempt,
} from './services/generationAttemptFlow';
import {
  beginLegacySetup,
  clearLegacySetup,
  readLegacySetupForAccount,
  type LegacySetupState,
} from './services/legacySetup';
import type { AdventureRecord, WorldType, DynamicAttribute, GameSetup, LLMResponsePayload } from './types';

export type SetupPhase = 'setup' | 'creation' | 'opening' | 'playing' | 'endgame' | 'custom';

// v2: the key changed when the default moved to the low-power video preset.
// The v1 key was written implicitly on every visit, so honoring it would keep
// old visitors on the heavy shader they never actually chose.
const BACKGROUND_PRESET_STORAGE_KEY = 'interactive-narrative-tavern.background-preset.v2';

function getInitialBackgroundPreset(): FluidBackgroundPreset {
  if (typeof window === 'undefined') {
    return 'auroraExperiment';
  }

  const savedPreset = window.localStorage.getItem(BACKGROUND_PRESET_STORAGE_KEY);
  return FLUID_BACKGROUND_PRESET_OPTIONS.some((option) => option.value === savedPreset)
    ? (savedPreset as FluidBackgroundPreset)
    : 'auroraExperiment';
}

function App() {
  const {
    setup,
    setSetup,
    setAttributes,
    setTalents,
    initAttributesForWorld,
    isLoading,
    setLoading,
    setCustomWorldConfig,
    customWorldConfig,
    persistedSessionId,
    setPendingOptions,
    endGame,
    characterInfo,
    setCharacterInfo,
    applyServerAdventure,
    activeGeneration,
    setActiveGeneration,
  } = useGameStore();
  const { authentication, isReady: isAuthReady, logout, resendVerificationEmail } = usePlayerAuth();
  const queryClient = useQueryClient();
  const [setupPhase, setSetupPhase] = useState<SetupPhase>('setup');
  const [backgroundPreset, setBackgroundPreset] = useState<FluidBackgroundPreset>(getInitialBackgroundPreset);
  const [isBackgroundPreview, setIsBackgroundPreview] = useState(false);

  const [mode, setMode] = useState<'preset' | 'custom'>('preset');
  const [setupData, setSetupData] = useState<GameSetup>({
    playerName: '',
    worldType: 'fantasy',
    backstory: '',
  });
  // 开场白生成阶段的初始选项（生成完开场白后自动生成）
  const [openingInitialOptions, setOpeningInitialOptions] = useState<LLMResponsePayload['next_options']>([]);
  const [activePath, setActivePath] = useState(() => window.location.pathname || '/');
  const isEmailVerificationRoute = activePath === '/verify-email';
  const isPasswordResetRoute = activePath === '/reset-password';
  const [emailVerificationToken, setEmailVerificationToken] = useState(
    readCapturedEmailVerificationToken,
  );
  const [passwordResetToken, setPasswordResetToken] = useState(readCapturedPasswordResetToken);
  const [openingDraft, setOpeningDraft] = useState<PlayerAdventure | null>(null);
  const [creationWorldRules, setCreationWorldRules] = useState<{
    attributes: AdventureAttributeOption[];
    talents: AdventureTalentOption[];
  } | null>(null);
  const [legacySetup, setLegacySetup] = useState<LegacySetupState | null>(null);
  const [openingError, setOpeningError] = useState<string | null>(null);
  const [isCancellingGeneration, setIsCancellingGeneration] = useState(false);
  const initialGenerationRecovery = useRef(activeGeneration);
  const idleAdventureRestore = useRef<string | null>(null);
  const setupPhaseRef = useRef(setupPhase);
  const isCustomModeReady = mode === 'custom' && Boolean(customWorldConfig);
  const currentUser = authentication?.user ?? null;
  const capabilities = authentication?.capabilities ?? null;
  const playerMenus = capabilities ? projectPlayerMenus(capabilities) : [];
  const isAuthenticated = Boolean(currentUser?.userId);
  const authUser = currentUser;
  const canPlay = currentUser?.status === 'ACTIVE' && capabilities?.featureFlags?.['gameplay.core'] === true;
  const canUseCustomWorld = Boolean(capabilities?.featureFlags?.['gameplay.custom-world']);

  useEffect(() => {
    if (!isAuthReady) return;
    const accountId = currentUser?.userId;
    if (!accountId) {
      clearLegacySetup();
      setLegacySetup(null);
      return;
    }
    const stored = readLegacySetupForAccount(accountId);
    if (stored) {
      setLegacySetup(stored);
      return;
    }
    setLegacySetup(null);
  }, [currentUser?.userId, isAuthReady]);

  useEffect(() => {
    const command = initialGenerationRecovery.current;
    if (!canPlay || !command) {
      return;
    }
    initialGenerationRecovery.current = null;
    let disposed = false;
    setLoading(true);
    setOpeningError(null);
    setSetupPhase('opening');
    void (async () => {
      try {
        const attempt = await recoverGenerationAttempt(command, {
          onCommandResolved: setActiveGeneration,
        });
        if (!disposed) {
          applyRecoveredAttempt(attempt, command.kind);
        }
      } catch (error) {
        if (!disposed) {
          setOpeningError(error instanceof Error ? error.message : '生成状态恢复失败，请稍后重试。');
        }
      } finally {
        if (!disposed) {
          setLoading(false);
        }
      }
    })();
    return () => {
      disposed = true;
    };
  }, [canPlay]);

  useEffect(() => {
    setupPhaseRef.current = setupPhase;
  }, [setupPhase]);

  useEffect(() => {
    if (!canPlay || !persistedSessionId || activeGeneration || setupPhaseRef.current !== 'setup') {
      return;
    }
    if (idleAdventureRestore.current === persistedSessionId) {
      return;
    }
    idleAdventureRestore.current = persistedSessionId;
    let disposed = false;
    setLoading(true);
    void queryClient.fetchQuery(playerAdventureQueryOptions(persistedSessionId))
      .then((adventure) => {
        if (disposed) return;
        cachePlayerAdventure(queryClient, adventure);
        setOpeningDraft(adventure);
        applyServerAdventure(adventure);
        const record = mapAdventureToRecord(adventure);
        setSetupData(record.setup);
        setOpeningInitialOptions(record.pendingOptions ?? []);
        setMode(record.setup.worldType === 'custom_world' ? 'custom' : 'preset');
        setSetupPhase(adventure.status === 'COMPLETED' ? 'endgame' : 'playing');
      })
      .catch((error) => {
        if (!disposed) {
          setOpeningError(error instanceof Error ? error.message : '冒险恢复失败，请从列表重新打开。');
        }
      })
      .finally(() => {
        if (!disposed) setLoading(false);
      });
    return () => {
      disposed = true;
    };
  }, [activeGeneration, applyServerAdventure, canPlay, persistedSessionId, queryClient, setLoading]);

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

  const navigate = (path: string, replace = false) => {
    window.history[replace ? 'replaceState' : 'pushState']({}, '', path);
    setActivePath(path);
  };

  const leaveEmailVerification = () => {
    clearCapturedEmailVerificationToken();
    setEmailVerificationToken(null);
    navigate('/', true);
  };

  const consumePasswordResetToken = () => {
    clearCapturedPasswordResetToken();
    setPasswordResetToken(null);
  };

  const leavePasswordReset = () => {
    consumePasswordResetToken();
    navigate('/', true);
  };

  useEffect(() => {
    // 仅当 preset 模式下 worldType 已变为 custom_world（如加载历史记录）时，自动同步切换到 custom 模式
    if (mode === 'preset' && setup.worldType === 'custom_world' && customWorldConfig) {
      const timer = setTimeout(() => setMode('custom'), 0);
      return () => clearTimeout(timer);
    }
  }, [customWorldConfig, mode, setup.worldType]);

  useEffect(() => {
    const handleSetupComplete = (event: Event) => {
      const e = event as CustomEvent<{
        name: string;
        worldType: WorldType;
        backstory: string;
        worldRevisionId?: string;
        worldCode?: string;
        modelProfileCode?: string;
        attributes?: AdventureAttributeOption[];
        talents?: AdventureTalentOption[];
        characterInfo?: { playerClass: string; appearance: string; gender: string };
      }>;
      setSetupData({
        playerName: e.detail.name,
        worldType: e.detail.worldType,
        backstory: e.detail.backstory,
        worldRevisionId: e.detail.worldRevisionId,
        worldCode: e.detail.worldCode,
        modelProfileCode: e.detail.modelProfileCode,
      });
      setSetup({
        playerName: e.detail.name,
        worldType: e.detail.worldType,
        backstory: e.detail.backstory,
        worldRevisionId: e.detail.worldRevisionId,
        worldCode: e.detail.worldCode,
        modelProfileCode: e.detail.modelProfileCode,
      });
      if (!e.detail.worldRevisionId || !e.detail.modelProfileCode) {
        setOpeningError('当前世界尚未发布到服务器，暂时无法开始服务器冒险。');
        setSetupPhase('setup');
        return;
      }
      if (e.detail.characterInfo) {
        setCharacterInfo(e.detail.characterInfo);
      }
      setCreationWorldRules(
        e.detail.attributes?.length
          ? { attributes: e.detail.attributes, talents: e.detail.talents ?? [] }
          : null,
      );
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
      const e = event as CustomEvent<string | {
        parsedWorld: Awaited<ReturnType<typeof generatePrivateWorld>>['config'];
        worldRevision?: Awaited<ReturnType<typeof generatePrivateWorld>>['revision'];
      }>;
      const detail = e.detail;

      if (typeof detail === 'object' && detail !== null && 'parsedWorld' in detail && detail.parsedWorld) {
        const { parsedWorld } = detail;
        setCustomWorldConfig(parsedWorld);
        setSetup({
          playerName: '',
          backstory: '',
          worldType: 'custom_world' as WorldType,
          worldRevisionId: detail.worldRevision?.worldRevisionId,
          modelProfileCode: 'STANDARD_LOCAL',
        });
        setSetupData({ playerName: '', backstory: '', worldType: 'custom_world' as WorldType });
        setMode('custom');
        setSetupPhase('setup');
        setOpeningInitialOptions([]);
        setPendingOptions([]);
      }
      else if (typeof detail === 'string') {
        setLoading(true);
        try {
          const generated = await generatePrivateWorld(detail);
          if (generated) {
            setCustomWorldConfig(generated.config);
            setSetup({
              playerName: '',
              backstory: '',
              worldType: 'custom_world' as WorldType,
              worldRevisionId: generated.revision.worldRevisionId,
              modelProfileCode: 'STANDARD_LOCAL',
            });
            setSetupData({ playerName: '', backstory: '', worldType: 'custom_world' as WorldType });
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
  }, [initAttributesForWorld, setCustomWorldConfig, setLoading, setPendingOptions, setSetup, setCharacterInfo]);

  const runOpeningAttempt = async (draft: PlayerAdventure) => {
    setOpeningDraft(draft);
    setOpeningError(null);
    setLoading(true);
    setSetupPhase('opening');
    const commandId = crypto.randomUUID();
    setActiveGeneration({
      adventureId: draft.adventureId,
      commandId,
      expectedVersion: draft.version,
      kind: 'OPENING',
    });
    try {
      const result = await runGenerationAttempt(
        {
          adventureId: draft.adventureId,
          commandId,
          expectedVersion: draft.version,
          kind: 'OPENING',
        },
        () => startOpeningAttempt(draft.adventureId, commandId, draft.version),
      );
      applyRecoveredAttempt(result, 'OPENING');
      if (result.status !== 'SUCCEEDED') {
        setOpeningError(result.failureMessage || '开场生成未完成，请重试。');
        return;
      }
    } catch (error) {
      console.error('Failed to start Adventure opening:', error);
      setOpeningError(error instanceof Error ? error.message : '开场生成失败，请重试。');
    } finally {
      setLoading(false);
    }
  };

  function applyRecoveredAttempt(
    result: GenerationAttempt,
    commandKind: 'OPENING' | 'INTENT',
  ) {
    setOpeningDraft(result.adventure);
    cachePlayerAdventure(queryClient, result.adventure);
    applyServerAdventure(result.adventure);
    const choices = result.adventure.snapshot.choices.map((choice) => ({
      choiceId: choice.choiceId,
      text: choice.text,
      impact: {},
    }));
    setOpeningInitialOptions(choices);
    setPendingOptions(choices);
    if (result.status !== 'STARTED') {
      setActiveGeneration(null);
      void Promise.all([
        playerQueryClient.invalidateQueries({ queryKey: playerQuotaQueryKey }),
        invalidatePlayerAdventureQueries(queryClient, result.adventure.adventureId),
      ]);
    }
    if (result.status === 'SUCCEEDED' || (commandKind === 'INTENT' && result.status !== 'STARTED')) {
      setSetupPhase(result.adventure.status === 'COMPLETED' ? 'endgame' : 'playing');
    } else if (result.status === 'CANCELLED') {
      setOpeningError('本次生成已停止，Adventure 状态未发生变化。');
    } else if (result.status !== 'STARTED') {
      setOpeningError(result.failureMessage || '生成失败，请重试。');
    }
  }

  const stopActiveGeneration = async () => {
    if (!activeGeneration || isCancellingGeneration) {
      return;
    }
    setIsCancellingGeneration(true);
    try {
      const result = await stopGenerationAttempt(activeGeneration);
      applyRecoveredAttempt(result, activeGeneration.kind);
    } catch (error) {
      setOpeningError(error instanceof Error ? error.message : '停止生成失败，请重试。');
    } finally {
      setIsCancellingGeneration(false);
    }
  };

  const resumeActiveGeneration = async () => {
    if (!activeGeneration) {
      return;
    }
    setOpeningError(null);
    setLoading(true);
    try {
      const result = await recoverGenerationAttempt(activeGeneration, {
        onCommandResolved: setActiveGeneration,
      });
      applyRecoveredAttempt(result, activeGeneration.kind);
    } catch (error) {
      setOpeningError(error instanceof Error ? error.message : '生成状态恢复失败，请稍后重试。');
    } finally {
      setLoading(false);
    }
  };

  const handleConfirmCreation = async (attrs: { id: string; value: number }[], talentIds: string[]) => {
    const dynamicAttrs: DynamicAttribute[] = attrs.map(a => ({ id: a.id, value: a.value }));
    if (!legacySetup) {
      setAttributes(dynamicAttrs);
      setTalents(talentIds);
    }

    // 先清理旧数据，防止题材串扰
    useGameStore.getState().clearHistory();
    setOpeningInitialOptions([]);
    setPendingOptions([]);
    setOpeningDraft(null);
    setOpeningError(null);
    setLoading(true);
    setSetupPhase('opening');

    try {
      const currentSetup = useGameStore.getState().setup;
      const currentCharacter = useGameStore.getState().characterInfo;
      if (!currentSetup.worldRevisionId || !currentSetup.modelProfileCode) {
        throw new Error('当前没有可用的世界版本或模型档位。');
      }
      const bio = [currentSetup.backstory, currentCharacter?.appearance]
        .filter(Boolean)
        .join('\n');
      const character = {
        name: currentSetup.playerName,
        className: currentCharacter?.playerClass.trim() || 'Adventurer',
        bio,
        gender: currentCharacter?.gender || undefined,
      };
      const draft = legacySetup
        ? await createLegacySuccessor(legacySetup.predecessorAdventureId, {
            commandId: legacySetup.commandId,
            worldRevisionId: currentSetup.worldRevisionId,
            modelProfileCode: currentSetup.modelProfileCode,
            character,
          })
        : await createDraftAdventure({
            worldRevisionId: currentSetup.worldRevisionId,
            modelProfileCode: currentSetup.modelProfileCode,
            character: {
              ...character,
              attributes: currentSetup.worldType === 'custom_world'
                ? {
                    resolve: attrs.find((attribute) => attribute.id === 'core')?.value ?? 3,
                    insight: attrs.find((attribute) => attribute.id === 'social')?.value ?? 3,
                    vitality: attrs.find((attribute) => attribute.id === 'survival')?.value ?? 3,
                  }
                : Object.fromEntries(attrs.map((attribute) => [attribute.id, attribute.value])),
              talentIds,
            },
          });
      if (legacySetup) {
        clearLegacySetup();
        setLegacySetup(null);
      }
      cachePlayerAdventure(queryClient, draft);
      setOpeningDraft(draft);
      applyServerAdventure(draft);
      await runOpeningAttempt(draft);
    } catch (error) {
      console.error('Failed to create Draft Adventure:', error);
      setOpeningError(error instanceof Error ? error.message : '草稿冒险创建失败，请重试。');
    } finally {
      setLoading(false);
    }
  };

  const handleBackToSetup = () => {
    useGameStore.getState().resetGame();
    setMode('preset');
    setSetupPhase('setup');
    setCreationWorldRules(null);
    setOpeningInitialOptions([]);
    setOpeningDraft(null);
    setOpeningError(null);
  };

  const handleEndGame = (completedAdventure: PlayerAdventure) => {
    setOpeningDraft(completedAdventure);
    // 先由 store 判定结局路线并进入终局状态
    endGame();
    // Bug 3 修复：只用 setupPhase 控制视图，不再设置 store phase
    setSetupPhase('endgame');
  };

  // Bug 6 修复：提供 onRestart 回调，重置本地 setupPhase
  const handleRestart = () => {
    useGameStore.getState().resetGame();
    setMode('preset');
    setSetupPhase('setup');
    setOpeningInitialOptions([]);
    setSetupData({ playerName: '', worldType: 'fantasy', backstory: '' });
    setCustomWorldConfig(null);
    setOpeningDraft(null);
    setOpeningError(null);
    clearLegacySetup();
    setLegacySetup(null);
  };

  const handleNewGamePlus = () => {
    if (!openingDraft?.legacy.newGamePlusAvailable) {
      setOpeningError('当前已完成的冒险不具备新周目资格。');
      return;
    }
    if (!currentUser?.userId) {
      setOpeningError('登录状态已失效，请重新登录。');
      return;
    }
    const next = beginLegacySetup(openingDraft, currentUser.userId);
    setLegacySetup(next);
    useGameStore.getState().resetGame();
    setMode('preset');
    setSetupPhase('setup');
    setOpeningInitialOptions([]);
    setSetupData({ playerName: '', worldType: 'fantasy', backstory: '' });
    setCustomWorldConfig(null);
    setOpeningDraft(null);
    setOpeningError(null);
  };

  const handleLoadHistory = async (record: AdventureRecord) => {
    const adventure = await queryClient.fetchQuery(playerAdventureQueryOptions(record.id));
    cachePlayerAdventure(queryClient, adventure);
    setOpeningDraft(adventure);
    applyServerAdventure(adventure);
    const nextRecord = mapAdventureToRecord(adventure);
    setOpeningInitialOptions(nextRecord.pendingOptions || []);
    setSetupData({ ...nextRecord.setup });
    setMode(nextRecord.setup.worldType === 'custom_world' ? 'custom' : 'preset');

    const activeAttempt = await queryClient.fetchQuery(
      playerActiveAttemptQueryOptions(adventure.adventureId),
    );
    const serverCommand = activeAttempt ? {
      adventureId: adventure.adventureId,
      commandId: activeAttempt.commandId,
      expectedVersion: activeAttempt.expectedVersion,
      kind: activeAttempt.kind,
    } : null;
    if (serverCommand) {
      setActiveGeneration(serverCommand);
      setOpeningDraft(adventure);
      setSetupPhase(serverCommand.kind === 'OPENING' ? 'opening' : 'playing');
      setLoading(true);
      try {
        const result = await recoverGenerationAttempt(serverCommand, {
          onCommandResolved: setActiveGeneration,
        });
        applyRecoveredAttempt(result, serverCommand.kind);
      } catch (error) {
        setOpeningError(error instanceof Error ? error.message : '生成状态恢复失败，请稍后重试。');
      } finally {
        setLoading(false);
      }
      return;
    }

    if (adventure.status === 'DRAFT') {
      setOpeningDraft(adventure);
      setOpeningError('这个草稿的开场尚未完成，可以继续重试。');
      setSetupPhase('opening');
    } else if (!nextRecord.isFinished) {
      setOpeningDraft(null);
      setOpeningError(null);
      setSetupPhase('playing');
    } else {
      setSetupPhase('endgame');
    }
  };

  return (
      <AnimatePresence mode="wait">
        <div className="app-container">
          {/* 背景：默认为硬解码视频，shader 预设降分辨率限帧渲染 */}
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
                    onClick={() => {
                      setBackgroundPreset(option.value);
                      // Persist only explicit choices so the default can evolve
                      // for visitors who never touched the picker.
                      window.localStorage.setItem(BACKGROUND_PRESET_STORAGE_KEY, option.value);
                    }}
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

          {isEmailVerificationRoute ? (
            <EmailVerificationView
              token={emailVerificationToken}
              onVerified={leaveEmailVerification}
              onReturn={leaveEmailVerification}
            />
          ) : isPasswordResetRoute ? (
            <PasswordResetView
              token={passwordResetToken}
              onTokenConsumed={consumePasswordResetToken}
              onReturn={leavePasswordReset}
            />
          ) : isBackgroundPreview ? null : !isAuthReady ? (
            <div className="min-h-screen w-full flex items-center justify-center">
              <div className="glass-card px-6 py-5 text-sm text-gray-300">正在恢复登录状态...</div>
            </div>
          ) : !isAuthenticated ? (
            <LoginView />
          ) : !canPlay ? (
            <AccountAccessStatus
              email={authUser?.email}
              pendingVerification={authUser?.status === 'PENDING_VERIFICATION'}
              onResendVerification={resendVerificationEmail}
              onLogout={() => void logout()}
            />
          ) : (
            <>
              <PlayerMenuNavigation items={playerMenus} activePath={activePath} onNavigate={navigate} />
              {resolvePlayerRoute(activePath) === 'account' ? (
                <PlayerAccountView
                  email={authUser?.email}
                  nickname={authUser?.profile?.displayName || authUser?.nickname || 'Player'}
                  roles={capabilities?.roles ?? []}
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
              className="glass-card min-h-11 px-3 py-2 text-xs text-rose-100 transition hover:bg-rose-400/10 sm:px-4 sm:py-3 sm:text-sm"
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
                            key={`setup-${setupData.playerName}-${setupData.worldType}-${setupData.backstory}`}
                            onLoadHistory={handleLoadHistory}
                            legacyCycleNo={legacySetup?.nextCycleNo}
                        />
                      </motion.div>
                  )}
                </AnimatePresence>
              </div>
          )}

          {setupPhase === 'creation' && (
              <motion.div key="creation" initial={{ opacity: 0 }} animate={{ opacity: 1 }}>
                <CharacterCreationView
                    setupData={{
                      name: setupData.playerName,
                      worldType: setupData.worldType,
                      backstory: setupData.backstory,
                    }}
                    authoritativeAttributes={creationWorldRules?.attributes}
                    authoritativeTalents={creationWorldRules?.talents}
                    characterInfo={characterInfo}
                    onConfirm={handleConfirmCreation}
                    onBack={handleBackToSetup}
                    legacyMode={Boolean(legacySetup)}
                />
              </motion.div>
          )}

          {setupPhase === 'opening' && (
            <motion.div
              key="opening"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="flex min-h-screen w-full items-center justify-center px-4 py-24"
            >
              <div className="glass-card w-full max-w-lg rounded-lg border border-white/10 p-5 text-center sm:p-7">
                <div className="text-xs text-cyan-200/80">
                  {openingDraft?.worldName || setupData.worldCode || 'Adventure'}
                </div>
                <h2 className="mt-2 text-xl font-semibold text-white sm:text-2xl">
                  {openingDraft ? `${openingDraft.character.name} 的开场` : '正在保存草稿冒险'}
                </h2>
                {isLoading && !openingError ? (
                  <div className="mt-6">
                    <div className="mx-auto h-9 w-9 animate-spin rounded-full border-2 border-white/15 border-t-cyan-300" />
                    <p className="mt-4 text-sm text-gray-300">叙事正在生成，草稿已经安全保存。</p>
                    {activeGeneration && (
                      <button
                        type="button"
                        disabled={isCancellingGeneration}
                        onClick={() => void stopActiveGeneration()}
                        className="mt-5 min-h-11 rounded-lg border border-rose-300/25 bg-rose-400/10 px-4 py-2 text-sm font-medium text-rose-100 transition hover:bg-rose-400/20 disabled:opacity-50"
                      >
                        {isCancellingGeneration ? '正在停止...' : '停止生成'}
                      </button>
                    )}
                  </div>
                ) : openingError ? (
                  <div className="mt-6">
                    <p className="rounded-lg border border-rose-300/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100">
                      {openingError}
                    </p>
                    <div className="mt-5 flex flex-col gap-2 sm:flex-row">
                      <button
                        type="button"
                        disabled={isLoading}
                        onClick={() => {
                          if (activeGeneration) {
                            void resumeActiveGeneration();
                            return;
                          }
                          if (openingDraft) {
                            void runOpeningAttempt(openingDraft);
                            return;
                          }
                          const state = useGameStore.getState();
                          void handleConfirmCreation(
                            state.attributes.map(({ id, value }) => ({ id, value })),
                            state.talents,
                          );
                        }}
                        className="min-h-11 flex-1 rounded-lg bg-cyan-300/20 px-4 py-2 text-sm font-medium text-cyan-50 transition hover:bg-cyan-300/30 disabled:opacity-50"
                      >
                        {activeGeneration ? '恢复状态' : '重试'}
                      </button>
                      <button
                        type="button"
                        disabled={isLoading || isCancellingGeneration}
                        onClick={() => {
                          if (activeGeneration) {
                            void stopActiveGeneration();
                            return;
                          }
                          handleBackToSetup();
                        }}
                        className="min-h-11 flex-1 rounded-lg border border-white/10 bg-white/5 px-4 py-2 text-sm text-gray-200 transition hover:bg-white/10 disabled:opacity-50"
                      >
                        {activeGeneration
                          ? (isCancellingGeneration ? '正在停止...' : '停止生成')
                          : '返回设置'}
                      </button>
                    </div>
                  </div>
                ) : null}
              </div>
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
                <EndgameView
                  onRestart={handleRestart}
                  onNewGamePlus={handleNewGamePlus}
                  cycleNo={openingDraft?.legacy.cycleNo}
                  newGamePlusAvailable={openingDraft?.legacy.newGamePlusAvailable}
                  successorAdventureId={openingDraft?.legacy.successorAdventureId}
                />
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
    <nav
      aria-label="玩家导航"
      className="fixed left-1/2 z-50 flex max-w-[calc(100vw-2rem)] -translate-x-1/2 gap-1 rounded-xl border border-white/10 bg-slate-950/85 p-1 shadow-2xl backdrop-blur-xl lg:left-auto lg:right-4 lg:translate-x-0"
      style={{ bottom: 'max(1rem, env(safe-area-inset-bottom))' }}
    >
      {items.map(item => (
        <button
          key={item.code}
          type="button"
          onClick={() => onNavigate(item.path)}
          className={`min-h-11 whitespace-nowrap rounded-lg px-4 text-sm transition ${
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
  onLogout,
}: {
  email?: string | null;
  nickname: string;
  roles: string[];
  onLogout: () => void;
}) {
  const quotaQuery = useQuery({ queryKey: playerQuotaQueryKey, queryFn: getMyQuota });
  const quota = quotaQuery.data;
  return (
    <main className="flex min-h-screen w-full items-center justify-center px-4 pb-24 pt-16 sm:p-6 sm:pb-24">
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
            <dd className="mt-1 text-gray-100">{quota?.planName || '-'}</dd>
          </div>
        </dl>
        <div className="mt-6 border-t border-white/10 pt-5">
          <div className="flex items-center justify-between gap-3">
            <h2 className="text-sm font-semibold text-white">当前额度</h2>
            {quotaQuery.isFetching && <span className="text-xs text-gray-500">更新中...</span>}
          </div>
          {quotaQuery.isError && <p className="mt-3 text-sm text-rose-200">额度加载失败，请稍后重试。</p>}
          <div className="mt-3 divide-y divide-white/10">
            {(quota?.meters ?? []).map(meter => (
              <div key={`${meter.metric}-${meter.windowUnit}-${meter.windowSize}`} className="py-2 sm:py-3">
                <div className="flex items-baseline justify-between gap-4">
                  <span className="text-sm text-gray-200">
                    {quotaMetricLabel(meter.metric, meter.windowUnit, meter.windowSize)}
                  </span>
                  <span className="font-mono text-sm text-cyan-100">
                    {meter.remaining ?? 0} / {(meter.limit ?? 0) + (meter.adjustment ?? 0)}
                  </span>
                </div>
                <div className="mt-1 flex flex-wrap gap-x-4 gap-y-1 text-xs text-gray-500">
                  <span>已用 {meter.consumed ?? 0}</span>
                  <span>预占 {meter.reserved ?? 0}</span>
                  {meter.resetAt && <span>重置 {formatQuotaReset(meter.resetAt)}</span>}
                </div>
              </div>
            ))}
          </div>
        </div>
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

function quotaMetricLabel(metric?: string, windowUnit?: string, windowSize = 1): string {
  const metricName = metric === 'GENERATION_COUNT'
    ? '生成次数'
    : metric === 'TOKEN_COUNT'
      ? 'Token'
      : metric === 'CONCURRENT_ATTEMPTS'
        ? '并发生成'
        : metric || '额度';
  const windowName = windowUnit === 'DAY'
    ? windowSize === 1 ? '日额度' : `${windowSize} 日额度`
    : windowUnit === 'WEEK'
      ? windowSize === 1 ? '周额度' : `${windowSize} 周额度`
      : '实时';
  return `${metricName}（${windowName}）`;
}

function formatQuotaReset(value: string): string {
  return new Intl.DateTimeFormat('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  }).format(new Date(value));
}

function AccountAccessStatus({
  email,
  pendingVerification,
  onResendVerification,
  onLogout,
}: {
  email?: string | null;
  pendingVerification: boolean;
  onResendVerification: () => Promise<void>;
  onLogout: () => void;
}) {
  const [resendState, setResendState] = useState<'idle' | 'sending' | 'sent' | 'failed'>('idle');

  const resend = async () => {
    setResendState('sending');
    try {
      await onResendVerification();
      setResendState('sent');
    } catch {
      setResendState('failed');
    }
  };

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
        {pendingVerification ? (
          <div className="mt-5">
            <button
              type="button"
              onClick={() => void resend()}
              disabled={resendState === 'sending' || resendState === 'sent'}
              className="rounded-xl bg-cyan-300 px-4 py-2.5 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {resendState === 'sending'
                ? '正在发送...'
                : resendState === 'sent'
                  ? '已发送'
                  : '重新发送验证邮件'}
            </button>
            <div aria-live="polite">
              {resendState === 'sent' ? (
                <p className="mt-3 text-sm text-emerald-200">新的验证邮件已加入发送队列，请检查收件箱。</p>
              ) : null}
              {resendState === 'failed' ? (
                <p className="mt-3 text-sm text-rose-200">暂时无法重新发送，请稍后再试。</p>
              ) : null}
            </div>
          </div>
        ) : null}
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
