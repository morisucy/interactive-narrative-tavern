import { useRef, useEffect, useState, type CSSProperties } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';
import { useQueryClient } from '@tanstack/react-query';
import {
  submitAdventureIntent,
  getAdventure,
  type PlayerAdventure,
  type SubmitIntentInput,
} from '../services/adventureClient';
import { ApiError } from '../services/apiClient';
import {
  cachePlayerAdventure,
  invalidatePlayerAdventureQueries,
  useChangePlayerAdventureModelProfile,
  usePlayerActiveAttempt,
  usePlayerAdventureOptions,
} from '../services/playerQueries';
import { playerQuotaQueryKey } from '../services/quotaClient';
import {
  recoverGenerationAttempt,
  runGenerationAttempt,
  stopGenerationAttempt,
  type GenerationProgress,
} from '../services/generationAttemptFlow';
import { getWorldConfig, hexToRgbStr } from '../worldConfigs';
import type { LLMResponsePayload } from '../types';

interface GameplayViewProps {
  onEndGame: (adventure: PlayerAdventure) => void;
  onExitToSetup: () => void;
  initialOptions?: LLMResponsePayload['next_options'];
}

interface ChatOption {
  id: string;
  text: string;
  impact?: Record<string, number>;
}

function parseTalentOption(text: string) {
  const match = text.match(/^\[([^\]]+)\]\s*(.+)/);
  if (!match) return null;
  return { tag: match[1], content: match[2] };
}

function getLoadingMode(option: ChatOption | null) {
  if (option && parseTalentOption(option.text)) return 'talent';
  return 'fate';
}

type GenerationErrorKind = 'conflict' | 'quota' | 'degraded' | 'generic';
type GenerationError = { kind: GenerationErrorKind; message: string };

function classifyFailure(code: string, message: string): GenerationError {
  if (code === 'CONFLICT' || code.includes('STALE') || code.includes('VERSION')) {
    return { kind: 'conflict', message: '冒险状态已发生变化，请刷新后继续。' };
  }
  if (code === 'QUOTA_EXCEEDED' || code.includes('QUOTA')) {
    return { kind: 'quota', message: '当前额度不足，刷新额度状态后再继续。' };
  }
  if (code.includes('MODEL') || code.includes('PROVIDER') || code.includes('CAPABILITY') || code.includes('RECOVERY')) {
    return { kind: 'degraded', message: message || '模型服务暂时不可用，请稍后重试。' };
  }
  return { kind: 'generic', message: message || '生成失败，请重试。' };
}

function classifyApiError(error: unknown): GenerationError | null {
  if (!(error instanceof ApiError) || error.status === 0 || error.code === 'NETWORK_ERROR' || error.code === 'TIMEOUT') {
    return null;
  }
  if (error.status === 409) return classifyFailure('CONFLICT', error.message);
  if (error.status === 429) return classifyFailure('QUOTA_EXCEEDED', error.message);
  if (error.status === 503 || error.status >= 500) return classifyFailure('CAPABILITY_UNAVAILABLE', error.message);
  return classifyFailure(error.code, error.message);
}

export function GameplayView({ onEndGame, onExitToSetup, initialOptions }: GameplayViewProps) {
  const queryClient = useQueryClient();
  const adventureOptionsQuery = usePlayerAdventureOptions();
  const modelProfileMutation = useChangePlayerAdventureModelProfile();
  const {
    setup,
    attributes,
    talents,
    history,
    roundCount,
    serverVersion,
    isLoading,
    setLoading,
    resetGame,
    customWorldConfig,
    pendingOptions,
    setPendingOptions,
    pendingEvent,
    setPendingEvent,
    characterInfo,
    persistedSessionId,
    applyServerAdventure,
    activeGeneration,
    setActiveGeneration,
  } = useGameStore();
  const activeAttemptQuery = usePlayerActiveAttempt(persistedSessionId);

  const config = getWorldConfig(setup.worldType, customWorldConfig);

  const toChatOptions = (nextOptions: LLMResponsePayload['next_options']) =>
      nextOptions.map((opt, idx) => ({
        id: opt.choiceId || `opt-${idx}-${Date.now()}`,
        text: opt.text,
        impact: opt.impact,
      }));

  const [options, setOptions] = useState<ChatOption[]>(
      () => toChatOptions(initialOptions && initialOptions.length > 0 ? initialOptions : pendingOptions)
  );
  const [displayedText, setDisplayedText] = useState('');
  const [customInput, setCustomInput] = useState('');
  const [currentEvent, setCurrentEvent] = useState(pendingEvent);
  const [isTyping, setIsTyping] = useState(false);
  const [loadingMode, setLoadingMode] = useState<'talent' | 'fate'>('fate');
  const [generationState, setGenerationState] = useState<
    'idle' | 'generating' | 'recovering' | 'cancelling' | 'disconnected'
  >('idle');
  const chatScrollRef = useRef<HTMLDivElement>(null);
  const typingIntervalRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const didMountRef = useRef(false);
  const [modelProfileError, setModelProfileError] = useState<string | null>(null);
  const [generationError, setGenerationError] = useState<GenerationError | null>(null);
  const [generationProgress, setGenerationProgress] = useState<GenerationProgress | null>(null);
  const [lastIntent, setLastIntent] = useState<SubmitIntentInput | null>(null);

  useEffect(() => {
    const attempt = activeAttemptQuery.data;
    if (attempt?.status === 'STARTED' && !activeGeneration) {
      setActiveGeneration({
        adventureId: attempt.adventure.adventureId,
        commandId: attempt.commandId,
        expectedVersion: attempt.expectedVersion,
        kind: attempt.kind,
      });
    }
  }, [activeAttemptQuery.data, activeGeneration, setActiveGeneration]);

  const modelProfiles = adventureOptionsQuery.data
    ?.find((option) => option.worldRevisionId === setup.worldRevisionId)
    ?.modelProfiles ?? [];

  const handleModelProfileChange = async (modelProfileCode: string) => {
    if (!persistedSessionId || !setup.modelProfileCode || modelProfileCode === setup.modelProfileCode) {
      return;
    }
    setModelProfileError(null);
    try {
      const adventure = await modelProfileMutation.mutateAsync({
        adventureId: persistedSessionId,
        modelProfileCode,
        expectedVersion: serverVersion,
      });
      applyServerAdventure(adventure);
    } catch (error) {
      setModelProfileError(error instanceof Error ? error.message : '模型档位切换失败，请稍后重试。');
    }
  };

  const scrollToBottom = () => {
    const container = chatScrollRef.current;
    if (!container) return;
    container.scrollTo({ top: container.scrollHeight, behavior: 'smooth' });
  };

  useEffect(() => {
    scrollToBottom();
  }, [history, displayedText, options]);

  useEffect(() => {
    if (history.length === 0) return;
    const lastMsg = history[history.length - 1];
    if (lastMsg.role !== 'assistant') return;

    if (!didMountRef.current) {
      didMountRef.current = true;
      setDisplayedText(lastMsg.content);
      return;
    }

    if (typingIntervalRef.current) clearInterval(typingIntervalRef.current);

    const startTyping = setTimeout(() => {
      setDisplayedText('');
      setIsTyping(true);
      let i = 0;
      typingIntervalRef.current = setInterval(() => {
        if (i < lastMsg.content.length) {
          setDisplayedText(lastMsg.content.slice(0, i + 1));
          i++;
        } else {
          setIsTyping(false);
          clearInterval(typingIntervalRef.current!);
        }
      }, 20);
    }, 0);

    return () => {
      clearTimeout(startTyping);
      if (typingIntervalRef.current) clearInterval(typingIntervalRef.current);
    };
  }, [history]);

  useEffect(() => {
    setPendingOptions(
        options.map((opt) => ({
          text: opt.text,
          impact: opt.impact,
        }))
    );
  }, [options, setPendingOptions]);

  useEffect(() => {
    setPendingEvent(currentEvent);
  }, [currentEvent, setPendingEvent]);

  const skipTyping = () => {
    if (!isTyping) return;
    const lastMsg = history[history.length - 1];
    if (lastMsg && lastMsg.role === 'assistant') {
      if (typingIntervalRef.current) clearInterval(typingIntervalRef.current);
      setDisplayedText(lastMsg.content);
      setIsTyping(false);
    }
  };

  const applyServerTurn = (adventure: PlayerAdventure) => {
    cachePlayerAdventure(queryClient, adventure);
    applyServerAdventure(adventure);
    const latestTurn = adventure.turns.at(-1);
    setCurrentEvent(latestTurn?.eventDescription ?? '');
    setOptions(toChatOptions(adventure.snapshot.choices.map((choice) => ({
      choiceId: choice.choiceId,
      text: choice.text,
      impact: {},
    }))));
    if (adventure.status === 'COMPLETED') {
      setTimeout(() => onEndGame(adventure), 0);
    }
  };

  const applyGenerationResult = (result: Awaited<ReturnType<typeof recoverGenerationAttempt>>) => {
    applyServerTurn(result.adventure);
    setGenerationError(
      result.status !== 'SUCCEEDED' && result.status !== 'CANCELLED'
        ? classifyFailure(result.failureCode, result.failureMessage)
        : null,
    );
    const terminal = result.status !== 'STARTED';
    if (terminal) {
      setGenerationProgress(null);
      setActiveGeneration(null);
      setLoading(false);
      setGenerationState('idle');
      void invalidatePlayerAdventureQueries(queryClient, result.adventure.adventureId);
    }
    return terminal;
  };

  const handleOptionSelect = async (option: ChatOption) => {
    if (isLoading || isTyping || activeGeneration) return;

    if (persistedSessionId && setup.worldRevisionId && option.id) {
      setLoadingMode(getLoadingMode(option));
      await runIntent({
        commandId: crypto.randomUUID(),
        expectedVersion: serverVersion,
        choiceId: option.id,
      });
      return;
    }
    console.error('Player Intent requires a Java-backed Adventure.');
  };

  const handleCustomSubmit = async () => {
    if (isLoading || isTyping || activeGeneration || !customInput.trim()) return;

    const input = customInput.trim();
    if (persistedSessionId && setup.worldRevisionId) {
      setLoadingMode(getLoadingMode(null));
      setCustomInput('');
      await runIntent({
        commandId: crypto.randomUUID(),
        expectedVersion: serverVersion,
        freeText: input,
      });
      return;
    }
    console.error('FreeText Intent requires a Java-backed Adventure.');
  };

  const runIntent = async (input: SubmitIntentInput) => {
    if (!persistedSessionId) {
      return;
    }
    setLastIntent(input);
    setGenerationError(null);
    setGenerationProgress(null);
    setActiveGeneration({
      adventureId: persistedSessionId,
      commandId: input.commandId,
      expectedVersion: input.expectedVersion,
      kind: 'INTENT',
      choiceId: input.choiceId,
      freeText: input.freeText,
    });
    setGenerationState('generating');
    setLoading(true);
    let terminal = false;
    try {
      const command = {
        adventureId: persistedSessionId,
        commandId: input.commandId,
        expectedVersion: input.expectedVersion,
        kind: 'INTENT' as const,
        choiceId: input.choiceId,
        freeText: input.freeText,
      };
      const result = await runGenerationAttempt(
        command,
        () => submitAdventureIntent(persistedSessionId, input),
        () => setGenerationState('recovering'),
        setGenerationProgress,
      );
      terminal = applyGenerationResult(result);
      if (result.status !== 'SUCCEEDED' && result.status !== 'CANCELLED') {
        console.error('Server rejected Player Intent:', result.failureMessage);
      }
    } catch (error) {
      const classified = classifyApiError(error);
      if (classified) {
        setActiveGeneration(null);
        setLoading(false);
        setGenerationState('idle');
        setGenerationError(classified);
        void invalidatePlayerAdventureQueries(queryClient, persistedSessionId);
      } else {
        setGenerationState('disconnected');
        setGenerationError({
          kind: 'degraded',
          message: error instanceof Error ? error.message : '生成连接中断，请恢复或重试。',
        });
        console.warn('Player Intent connection was interrupted:', error);
      }
    } finally {
      if (terminal) {
        setGenerationState('idle');
        setLoading(false);
      }
    }
  };

  const stopGeneration = async () => {
    if (!activeGeneration || generationState === 'cancelling') {
      return;
    }
    setGenerationState('cancelling');
    try {
      const result = await stopGenerationAttempt(activeGeneration);
      applyGenerationResult(result);
    } catch (error) {
      setGenerationState('disconnected');
      setGenerationError({
        kind: 'degraded',
        message: error instanceof Error ? error.message : '停止生成失败，请稍后重试。',
      });
      console.error('Failed to stop Generation Attempt:', error);
    }
  };

  const recoverGeneration = async () => {
    if (!activeGeneration) {
      return;
    }
    setGenerationState('recovering');
    setLoading(true);
    setGenerationProgress(null);
    try {
      const result = await recoverGenerationAttempt(activeGeneration, {
        onCommandResolved: setActiveGeneration,
        onProgress: setGenerationProgress,
      });
      applyGenerationResult(result);
    } catch (error) {
      setGenerationState('disconnected');
      setGenerationError({
        kind: 'degraded',
        message: error instanceof Error ? error.message : '生成状态恢复失败，请稍后重试。',
      });
      console.error('Failed to recover Generation Attempt:', error);
    }
  };

  const retryLastIntent = () => {
    if (!lastIntent || activeGeneration || isLoading) return;
    void runIntent({
      ...lastIntent,
      commandId: crypto.randomUUID(),
      expectedVersion: serverVersion,
    });
  };

  const refreshAdventureAfterConflict = async () => {
    if (!persistedSessionId) return;
    try {
      const adventure = await getAdventure(persistedSessionId);
      applyServerTurn(adventure);
      setGenerationError(null);
      void invalidatePlayerAdventureQueries(queryClient, persistedSessionId);
    } catch (error) {
      setGenerationError(classifyApiError(error) ?? { kind: 'degraded', message: '冒险状态刷新失败，请稍后重试。' });
    }
  };

  const refreshQuotaAfterExhaustion = () => {
    void queryClient.invalidateQueries({ queryKey: playerQuotaQueryKey });
  };

  return (
      <div
          data-testid="gameplay-view"
          className="h-dvh min-h-0 w-full flex flex-col relative overflow-hidden bg-gray-950 font-sans selection:bg-purple-500/30 selection:text-white"
          style={{ '--neon-color': hexToRgbStr(config.color) } as CSSProperties}
      >
        <div className="absolute inset-0 pointer-events-none opacity-70">
          <div
              className="absolute inset-x-[-15%] top-[-12%] h-[34%] blur-3xl"
              style={{ background: `radial-gradient(circle at center, rgba(${hexToRgbStr(config.color)}, 0.28) 0%, transparent 70%)` }}
          />
          <div
              className="absolute inset-x-[10%] bottom-[-16%] h-[38%] blur-3xl"
              style={{ background: `radial-gradient(circle at center, rgba(${hexToRgbStr(config.color)}, 0.16) 0%, transparent 72%)` }}
          />
        </div>

        {/* 顶部状态仪表盘 - 悬浮玻璃设计 */}
        <div data-testid="gameplay-dashboard" className="z-20 mt-14 px-3 py-4 sm:px-6 lg:mt-0 pointer-events-none">
          <motion.div
              initial={{ y: -20, opacity: 0 }}
              animate={{ y: 0, opacity: 1 }}
              className="max-w-4xl mx-auto glass-card neon-container border-white/10 p-3 sm:p-4 shadow-[0_15px_35px_rgba(0,0,0,0.4)] pointer-events-auto relative overflow-hidden"
          >
            {/* 背景扫光效果 */}
            <motion.div
                className="absolute top-0 bottom-0 w-[30%] pointer-events-none opacity-20"
                style={{
                  background: 'linear-gradient(90deg, transparent, white, transparent)',
                  skewX: -20,
                  left: 0,
                }}
                animate={{ x: ['-200%', '500%'] }}
                transition={{ repeat: Infinity, duration: 4, ease: "linear" }}
            />

            <div className="flex justify-between items-center mb-3 relative z-10">
              <div className="flex gap-1.5 overflow-x-auto no-scrollbar scroll-smooth pr-4">
                <span className="px-2 py-0.5 rounded bg-white/10 text-white text-[10px] font-bold border border-white/10 whitespace-nowrap">{characterInfo?.playerClass || '冒险者'}</span>
                {characterInfo?.gender && <span className="px-2 py-0.5 rounded bg-white/10 text-gray-300 text-[10px] whitespace-nowrap">{characterInfo.gender}</span>}
                <span className="px-2 py-0.5 rounded bg-purple-500/20 text-purple-300 text-[10px] border border-purple-500/20 whitespace-nowrap font-bold uppercase">{setup.playerName}</span>
              </div>
              <div className="flex items-center gap-3 shrink-0">
                <div className="text-[10px] font-mono text-gray-400" data-testid="adventure-round">
                  ROUND <span className="text-white font-bold">{roundCount}</span>
                </div>
                {modelProfiles.length > 0 && !activeGeneration && (
                  <label className="flex items-center gap-1 text-[10px] text-gray-400">
                    <span className="sr-only">模型档位</span>
                    <select
                      value={setup.modelProfileCode ?? ''}
                      onChange={(event) => void handleModelProfileChange(event.target.value)}
                      className="min-h-9 max-w-32 rounded border border-white/10 bg-black/30 px-2 text-[10px] text-gray-200"
                    >
                      {modelProfiles.map((profile) => (
                        <option key={profile.code} value={profile.code}>{profile.name}</option>
                      ))}
                    </select>
                  </label>
                )}
                <div className="flex items-center gap-1.5">
                  <button
                      disabled={isLoading || Boolean(activeGeneration)}
                      onClick={() => {
                        if (confirm('确定要放弃本次冒险重开吗？')) {
                          resetGame();
                          onExitToSetup();
                        }
                      }}
                      className="px-2 py-1.5 rounded-lg bg-red-500/10 hover:bg-red-500/20 text-red-400 text-[10px] font-bold border border-red-500/20 transition-all uppercase tracking-tighter disabled:cursor-not-allowed disabled:opacity-40"
                  >
                    RESTART
                  </button>
                </div>
              </div>
            </div>
            {modelProfileError && (
              <p role="alert" className="relative z-10 mt-2 text-right text-[10px] text-rose-300">{modelProfileError}</p>
            )}
            {generationError && !activeGeneration && (
              <div role="alert" className="relative z-10 mt-3 flex items-center justify-between gap-3 rounded border border-rose-300/20 bg-rose-400/10 px-3 py-2 text-xs text-rose-100">
                <span>{generationError.message}</span>
                {generationError.kind === 'conflict' && (
                  <button type="button" onClick={() => void refreshAdventureAfterConflict()} className="min-h-9 shrink-0 rounded border border-rose-200/30 px-3 text-[10px]">刷新状态</button>
                )}
                {generationError.kind === 'quota' && (
                  <>
                    <button type="button" onClick={refreshQuotaAfterExhaustion} className="min-h-9 shrink-0 rounded border border-rose-200/30 px-3 text-[10px]">刷新额度</button>
                    {lastIntent && <button type="button" onClick={retryLastIntent} className="min-h-9 shrink-0 rounded border border-rose-200/30 px-3 text-[10px]">重试</button>}
                  </>
                )}
                {generationError.kind !== 'conflict' && generationError.kind !== 'quota' && lastIntent && (
                  <button type="button" onClick={retryLastIntent} className="min-h-9 shrink-0 rounded border border-rose-200/30 px-3 text-[10px]">重试</button>
                )}
              </div>
            )}

            <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 relative z-10">
              {attributes.map((attr) => {
                const def = config.attributes.find(a => a.id === attr.id);
                const val = attr.value;
                const max = def?.max || 10;
                const percentage = (val / max) * 100;
                const color = def?.color || '#a855f7';

                return (
                    <div
                        key={attr.id}
                        className="relative group p-2 rounded-xl bg-black/30 border border-white/5 overflow-hidden"
                        style={{ boxShadow: `inset 0 0 18px rgba(${hexToRgbStr(color)}, 0.08)` }}
                    >
                      <div className="flex justify-between items-center mb-1 relative z-10">
                    <span className="text-[10px] font-bold text-gray-300 flex items-center gap-1.5">
                      {def?.icon} {def?.name}
                    </span>
                        <span className="text-[10px] font-mono text-white opacity-60">{val}/{max}</span>
                      </div>
                      <div className="h-1.5 w-full bg-gray-800 rounded-full overflow-hidden relative">
                        <motion.div
                            initial={{ width: 0 }}
                            animate={{ width: `${percentage}%` }}
                            className="h-full relative z-10 shadow-[0_0_8px_rgba(255,255,255,0.4)]"
                            style={{ backgroundColor: color }}
                        />
                        <div className="absolute inset-0 z-0 opacity-20" style={{ backgroundColor: color }} />
                      </div>
                    </div>
                );
              })}
            </div>

            {talents.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-1.5 pt-2 border-t border-white/5 relative z-10 overflow-x-auto no-scrollbar">
                  <span className="text-[9px] text-gray-500 uppercase tracking-widest mr-1 self-center">ACTIVE TALENTS:</span>
                  {talents.map(id => {
                    const t = config.talents.find(item => item.id === id);
                    return (
                        <span key={id} className="px-1.5 py-0.5 rounded-md bg-purple-500/10 text-purple-300 text-[9px] border border-purple-500/20 shadow-sm whitespace-nowrap">
                    {t?.name}
                  </span>
                    );
                  })}
                </div>
            )}
          </motion.div>
        </div>

        {/* 主交互叙事区 */}
        <div className="flex-1 overflow-hidden relative flex flex-col">
          <div ref={chatScrollRef} className="flex-1 overflow-y-auto px-4 py-2 space-y-6 custom-scrollbar pb-80 sm:pb-64">
            <AnimatePresence mode="popLayout">
              {history.map((msg, idx) => (
                  <motion.div
                      key={idx}
                      initial={{ opacity: 0, y: 15 }}
                      animate={{ opacity: 1, y: 0 }}
                      className={`max-w-4xl mx-auto ${msg.role === 'user' ? 'flex justify-end' : ''}`}
                  >
                    {msg.role === 'user' ? (
                        <div className="relative max-w-[85%] sm:max-w-[78%]">
                          <div className="absolute -inset-1 rounded-[1.35rem] blur-xl opacity-35" style={{ background: `linear-gradient(135deg, rgba(${hexToRgbStr(config.color)}, 0.12), rgba(236,72,153,0.32))` }} />
                          <div className="relative px-5 py-3 rounded-[1.35rem] hdr-panel border border-white/12 text-white text-sm shadow-xl font-medium tracking-wide backdrop-blur-xl">
                            {msg.content}
                          </div>
                        </div>
                    ) : (
                        <div className="w-full">
                          <div
                              onClick={skipTyping}
                              className={`relative neon-container hdr-panel p-5 rounded-[1.35rem] shadow-2xl transition-all ${isTyping && idx === history.length - 1 ? 'cursor-pointer hover:border-white/25' : ''}`}
                          >
                            <div className="absolute inset-0 rounded-[1.35rem] pointer-events-none bg-[linear-gradient(135deg,rgba(255,255,255,0.14),transparent_24%,transparent_76%,rgba(255,255,255,0.05))]" />
                            <motion.div
                                className="absolute top-0 bottom-0 w-[22%] pointer-events-none opacity-10"
                                style={{
                                  background: 'linear-gradient(90deg, transparent, white, transparent)',
                                  skewX: -18,
                                  left: 0,
                                }}
                                animate={{ x: ['-180%', '480%'] }}
                                transition={{ repeat: Infinity, duration: 5.2, ease: 'linear' }}
                            />
                            <div className="text-gray-100 text-sm sm:text-base leading-relaxed whitespace-pre-wrap font-serif tracking-normal">
                              {idx === history.length - 1 ? displayedText : msg.content}
                              {isTyping && idx === history.length - 1 && (
                                  <motion.span
                                      animate={{ opacity: [1, 0] }}
                                      transition={{ repeat: Infinity, duration: 0.8 }}
                                      className="inline-block w-2 h-4 bg-purple-400 ml-1 translate-y-0.5"
                                  />
                              )}
                            </div>

                            {isTyping && idx === history.length - 1 && (
                                <div className="mt-3 text-[10px] text-gray-500 italic flex items-center gap-2">
                                  <span className="animate-pulse">⌛</span> 点击文字可跳过打字机效果...
                                </div>
                            )}
                          </div>
                        </div>
                    )}
                  </motion.div>
              ))}
            </AnimatePresence>

            <div />
          </div>

          {/* 底部浮动交互面板 */}
          <div
              className="absolute bottom-0 left-0 right-0 px-4 pt-4 sm:px-6 sm:pt-6 z-30 bg-gradient-to-t from-gray-950 via-gray-950/90 to-transparent"
              style={{ paddingBottom: 'calc(max(1rem, env(safe-area-inset-bottom)) + 4rem)' }}
          >
            <div className="max-w-4xl mx-auto">
              {/* 随机事件 */}
              <AnimatePresence>
                {currentEvent && !isTyping && (
                    <motion.div
                        data-testid="adventure-event"
                        initial={{ opacity: 0, scale: 0.95, y: 10 }}
                        animate={{ opacity: 1, scale: 1, y: 0 }}
                        exit={{ opacity: 0, scale: 0.95, y: 10 }}
                        className="mb-4 p-4 rounded-xl glass-card border-amber-500/40 shadow-[0_0_25px_rgba(245,158,11,0.2)] overflow-hidden relative"
                    >
                      <div className="absolute top-0 left-0 w-1.5 h-full bg-amber-400" />
                      <div className="text-amber-400 text-xs font-black mb-1.5 flex items-center gap-2 uppercase tracking-[0.2em]">
                        <span className="animate-pulse">⚠️</span> Random Event
                      </div>
                      <div className="text-gray-100 text-sm font-medium leading-relaxed">{currentEvent}</div>
                    </motion.div>
                )}
              </AnimatePresence>

              {/* 选项按钮区 - 采用霓虹设计 */}
              {options.length > 0 && !isTyping && (
                  <motion.div
                      initial={{ opacity: 0, y: 20 }}
                      animate={{ opacity: 1, y: 0 }}
                      className="grid grid-cols-1 gap-2.5 mb-4"
                  >
                    {options.map((opt, idx) => {
                      const talentOption = parseTalentOption(opt.text);
                      const isTalentOption = talentOption !== null;

                      return (
                          <motion.button
                              key={idx}
                              whileHover={{ scale: 1.01, x: 5 }}
                              whileTap={{ scale: 0.98 }}
                              onClick={() => handleOptionSelect(opt)}
                              disabled={isLoading}
                              className={`group w-full p-3.5 rounded-[1.15rem] text-left border relative overflow-hidden transition-all disabled:opacity-50 hdr-option ${
                                  isTalentOption
                                      ? 'bg-purple-900/20 border-purple-500/40 hover:border-purple-300 shadow-[0_0_18px_rgba(168,85,247,0.18)]'
                                      : 'bg-black/40 border-white/10 hover:border-white/25 hover:bg-black/60 shadow-lg'
                              }`}
                              style={{
                                backgroundImage: isTalentOption
                                    ? 'linear-gradient(135deg, rgba(168,85,247,0.18), rgba(255,255,255,0.06) 28%, rgba(15,23,42,0.58) 100%)'
                                    : `linear-gradient(135deg, rgba(${hexToRgbStr(config.color)}, 0.12), rgba(255,255,255,0.06) 26%, rgba(15,23,42,0.58) 100%)`,
                              }}
                          >
                            <div className="absolute inset-0 pointer-events-none bg-[linear-gradient(135deg,rgba(255,255,255,0.18),transparent_26%,transparent_72%,rgba(255,255,255,0.04))]" />
                            <motion.div
                                className="absolute top-0 bottom-0 w-[24%] pointer-events-none opacity-0 group-hover:opacity-25"
                                style={{
                                  background: 'linear-gradient(90deg, transparent, white, transparent)',
                                  skewX: -18,
                                  left: 0,
                                }}
                                animate={{ x: ['-180%', '430%'] }}
                                transition={{ repeat: Infinity, duration: 2.8, ease: 'linear' }}
                            />
                            {isTalentOption && (
                                <div className="absolute top-0 left-0 w-1 h-full bg-purple-500 shadow-[0_0_10px_rgba(168,85,247,0.8)]" />
                            )}

                            <div className="relative z-10 flex justify-between items-center gap-4">
                              <div className="flex-1">
                                {isTalentOption ? (
                                    <div className="flex flex-col">
                              <span className="text-purple-400 font-black text-[9px] uppercase tracking-wider mb-1 flex items-center gap-1.5">
                                <span className="text-xs">✨</span> Talent Resonance: {talentOption.tag}
                              </span>
                                      <span className="text-gray-100 text-sm font-medium tracking-tight">{talentOption.content}</span>
                                    </div>
                                ) : (
                                    <span className="text-gray-200 text-sm font-medium tracking-tight">{opt.text}</span>
                                )}
                              </div>

                              {opt.impact && Object.keys(opt.impact).length > 0 && (
                                  <div className="flex gap-1 shrink-0">
                                    {Object.entries(opt.impact).map(([attr, val]) => {
                                      const attrDef = config.attributes.find(a => a.id === attr);
                                      const isPositive = (val as number) > 0;
                                      return (
                                          <span key={attr} className={`text-[9px] font-bold px-1.5 py-0.5 rounded border ${
                                              isPositive
                                                  ? 'bg-green-500/10 text-green-400 border-green-500/20'
                                                  : 'bg-red-500/10 text-red-400 border-red-500/20'
                                          }`}>
                                  {attrDef?.icon} {isPositive ? '+' : ''}{val as number}
                                </span>
                                      );
                                    })}
                                  </div>
                              )}
                            </div>
                          </motion.button>
                      );
                    })}
                  </motion.div>
              )}

              {/* 输入栏 - 玻璃设计 */}
              <div className="glass-card neon-container hdr-panel bg-black/60 border-white/10 p-2 flex gap-2 items-center shadow-2xl relative z-10 mb-2 overflow-hidden">
                <div className="absolute inset-0 pointer-events-none bg-[linear-gradient(135deg,rgba(255,255,255,0.16),transparent_24%,transparent_75%,rgba(255,255,255,0.03))]" />
                <input
                    aria-label="自由行动"
                    type="text"
                    value={customInput}
                    onChange={(e) => setCustomInput(e.target.value)}
                    onKeyDown={(e) => e.key === 'Enter' && handleCustomSubmit()}
                    placeholder={isLoading ? config.terminology.loadingText : "在此输入你的意志..."}
                    className="relative z-10 flex-1 bg-transparent border-none focus:ring-0 text-white placeholder-gray-500 text-sm px-3 disabled:opacity-50 outline-none"
                    disabled={isLoading}
                />
                <motion.button
                    whileTap={{ scale: 0.95 }}
                    onClick={handleCustomSubmit}
                    disabled={isLoading || !customInput.trim()}
                    className="relative z-10 min-h-11 px-6 rounded-lg bg-gradient-to-r from-purple-600 to-pink-600 text-white text-xs font-black uppercase tracking-widest shadow-lg hover:brightness-110 transition-all disabled:opacity-30 disabled:grayscale"
                >
                  {isLoading ? '...' : 'Send'}
                </motion.button>
              </div>

              <div className="flex justify-between items-center px-2 relative z-10">
                <button
                    disabled={isLoading || Boolean(activeGeneration)}
                    onClick={async () => {
                      if(confirm('确认存档并退出吗？')) {
                        resetGame();
                        onExitToSetup();
                      }
                    }}
                    className="min-h-11 px-2 text-[9px] text-gray-500 hover:text-gray-300 font-bold uppercase tracking-widest transition-all disabled:cursor-not-allowed disabled:opacity-40"
                >
                  💾 Save & Exit
                </button>
                <div className="flex items-center gap-3">
                  <span className="w-1.5 h-1.5 bg-green-500 rounded-full animate-pulse shadow-[0_0_5px_rgba(34,197,94,0.8)]" />
                  <span className="text-[9px] text-gray-600 font-mono tracking-[0.3em] uppercase">{config.title} Node Active</span>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* 服务端生成状态 */}
        <AnimatePresence>
          {(isLoading || activeGeneration) && (
              <motion.div
                  data-testid="generation-overlay"
                  initial={{ opacity: 0 }}
                  animate={{ opacity: 1 }}
                  exit={{ opacity: 0 }}
                  className="pointer-events-none absolute inset-0 z-40 flex items-end justify-center px-4 pb-36 sm:pb-32"
              >
                <motion.div
                    initial={{ y: 20, opacity: 0, scale: 0.96 }}
                    animate={{ y: 0, opacity: 1, scale: 1 }}
                    exit={{ y: 10, opacity: 0, scale: 0.98 }}
                    className={`glass-card neon-container w-full max-w-xl overflow-hidden rounded-[1.4rem] px-5 py-4 ${
                        loadingMode === 'talent'
                            ? 'border-amber-400/35'
                            : 'border-violet-400/30'
                    }`}
                    style={{
                      boxShadow:
                          loadingMode === 'talent'
                              ? '0 0 30px rgba(245,158,11,0.18), inset 0 0 32px rgba(245,158,11,0.08)'
                              : '0 0 30px rgba(139,92,246,0.16), inset 0 0 32px rgba(139,92,246,0.08)',
                    }}
                >
                  <div className="absolute inset-0 pointer-events-none bg-[linear-gradient(135deg,rgba(255,255,255,0.16),transparent_25%,transparent_72%,rgba(255,255,255,0.04))]" />
                  <motion.div
                      className={`absolute inset-0 pointer-events-none ${
                          loadingMode === 'talent'
                              ? 'bg-[radial-gradient(circle_at_center,rgba(251,191,36,0.18),transparent_65%)]'
                              : 'bg-[radial-gradient(circle_at_center,rgba(168,85,247,0.18),transparent_65%)]'
                      }`}
                      animate={{ opacity: [0.5, 0.9, 0.5], scale: [0.98, 1.02, 0.98] }}
                      transition={{ duration: 1.8, repeat: Infinity, ease: 'easeInOut' }}
                  />
                  <div className="relative z-10 flex items-center gap-4">
                    <div className="relative flex h-11 w-11 items-center justify-center">
                      <motion.div
                          className={`absolute inset-0 rounded-full border ${
                              loadingMode === 'talent' ? 'border-amber-300/60' : 'border-violet-300/50'
                          }`}
                          animate={{ scale: [0.82, 1.15, 0.82], opacity: [0.4, 0.95, 0.4] }}
                          transition={{ duration: 1.6, repeat: Infinity, ease: 'easeInOut' }}
                      />
                      <motion.div
                          className={`absolute inset-1 rounded-full border ${
                              loadingMode === 'talent' ? 'border-amber-200/70' : 'border-fuchsia-300/60'
                          }`}
                          animate={{ scale: [1.12, 0.9, 1.12], opacity: [0.95, 0.35, 0.95] }}
                          transition={{ duration: 1.6, repeat: Infinity, ease: 'easeInOut', delay: 0.2 }}
                      />
                      <span className="relative text-lg">{loadingMode === 'talent' ? '✨' : '🔮'}</span>
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className={`text-xs font-black uppercase tracking-[0.22em] ${
                          loadingMode === 'talent' ? 'text-amber-300' : 'text-violet-300'
                      }`}>
                        {loadingMode === 'talent' ? 'Talent Sync' : 'Fate Check'}
                      </div>
                      <div className="mt-1 text-sm font-semibold text-white">
                        {loadingMode === 'talent' ? '天赋共鸣中...' : '命运判定中...'}
                      </div>
                      <div className="mt-1 text-xs text-gray-400">
                        {generationProgress?.narrative
                          ? generationProgress.narrative
                          : generationState === 'recovering'
                          ? '正在恢复服务器上的生成任务...'
                          : generationState === 'disconnected'
                            ? '连接已中断，刷新页面后仍可继续恢复。'
                            : loadingMode === 'talent'
                              ? '剧情正在调取你体内沉睡的特质。'
                              : '世界正在根据你的选择回写后续因果。'}
                      </div>
                    </div>
                    {activeGeneration && (
                      <div className="pointer-events-auto flex shrink-0 gap-2">
                        {generationState === 'disconnected' && (
                          <button
                            type="button"
                            onClick={() => void recoverGeneration()}
                            className="min-h-10 rounded-lg border border-cyan-200/20 bg-cyan-300/10 px-3 text-xs font-semibold text-cyan-50 transition hover:bg-cyan-300/20"
                          >
                            恢复
                          </button>
                        )}
                        <button
                          type="button"
                          onClick={() => void stopGeneration()}
                          disabled={generationState === 'cancelling'}
                          className="min-h-10 rounded-lg border border-rose-300/25 bg-rose-400/10 px-3 text-xs font-semibold text-rose-100 transition hover:bg-rose-400/20 disabled:opacity-50"
                        >
                          {generationState === 'cancelling' ? '停止中' : '停止'}
                        </button>
                      </div>
                    )}
                  </div>
                </motion.div>
              </motion.div>
          )}
        </AnimatePresence>
      </div>
  );
}
