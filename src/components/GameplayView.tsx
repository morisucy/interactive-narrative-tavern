import { useRef, useEffect, useState, type CSSProperties } from 'react';
import { motion, AnimatePresence } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';
import { submitAdventureIntent } from '../services/adventureClient';
import { sendToLLM } from '../services/llmService';
import { getWorldConfig, hexToRgbStr } from '../worldConfigs';
import type { LLMResponsePayload, GameEvent } from '../types';
import { EventEngine } from '../services/eventSystem';

interface GameplayViewProps {
  onEndGame: () => void;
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

function buildFallbackOptions(
    sourceText: string,
    talents: string[],
    config: ReturnType<typeof getWorldConfig>
): ChatOption[] {
  const firstTalentId = talents[0];
  const firstTalent = config.talents.find((item) => item.id === firstTalentId);

  const baseOptions: Array<{ text: string; impact?: Record<string, number> }> = [
    {
      text: `重新审视“${sourceText.slice(0, 10)}”引发的变化`,
      impact: {},
    },
    {
      text: '稳住局势，谨慎试探下一步',
      impact: {},
    },
    {
      text: '寻找能改变局面的新线索',
      impact: {},
    },
  ];

  if (firstTalent?.name) {
    baseOptions[0] = {
      text: `[${firstTalent.name}] 借助这份特质强行破局`,
      impact: {},
    };
  }

  return baseOptions.map((opt, idx) => ({
    id: `fallback-opt-${idx}-${Date.now()}`,
    text: opt.text,
    impact: opt.impact,
  }));
}

function buildFallbackStory(actionText: string, config: ReturnType<typeof getWorldConfig>) {
  return `你的选择“${actionText}”已经让局势发生了细微偏转。${config.title}的空气仍在震颤，新的因果尚未完全显形，但前路并没有中断。你必须立刻决定下一步，要么继续逼近真相，要么先稳住自己在这场叙事中的位置。`;
}

export function GameplayView({ onEndGame, onExitToSetup, initialOptions }: GameplayViewProps) {
  const {
    setup,
    attributes,
    talents,
    history,
    roundCount,
    isLoading,
    modelConfig,
    showModelPanel,
    updateAttributes,
    addHistory,
    setLoading,
    setShowModelPanel,
    resetGame,
    customWorldConfig,
    pendingOptions,
    setPendingOptions,
    pendingEvent,
    setPendingEvent,
    characterInfo,
    activeEvent,
    setActiveEvent,
    addEventToHistory,
    setAttributes,
    persistedSessionId,
    applyServerAdventure,
  } = useGameStore();

  const config = getWorldConfig(setup.worldType, customWorldConfig);
  const engineRef = useRef(new EventEngine((config as { events?: GameEvent[] }).events || []));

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
  const chatEndRef = useRef<HTMLDivElement>(null);
  const typingIntervalRef = useRef<ReturnType<typeof setInterval> | null>(null);
  const didMountRef = useRef(false);

  const scrollToBottom = () => {
    chatEndRef.current?.scrollIntoView({ behavior: 'smooth' });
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

  const applyTurnResult = (result: LLMResponsePayload, fallbackSourceText: string) => {
    addHistory({ role: 'assistant', content: result.story_text || buildFallbackStory(fallbackSourceText, config) });
    updateAttributes(result.score_changes || {}, result.breakthrough_flags || {});

    if (result.random_event?.triggered) {
      setCurrentEvent(result.random_event.event_desc);
    }

    const nextOptions =
        result.next_options && result.next_options.length > 0
            ? toChatOptions(result.next_options)
            : buildFallbackOptions(fallbackSourceText, talents, config);

    setOptions(nextOptions);

    if (result.is_dead_end) {
      setTimeout(() => onEndGame(), 3000);
    }
  };

  const applyFallbackTurn = (sourceText: string) => {
    addHistory({
      role: 'assistant',
      content: buildFallbackStory(sourceText, config),
    });
    setOptions(buildFallbackOptions(sourceText, talents, config));
  };

  const handleOptionSelect = async (option: ChatOption) => {
    if (isLoading || isTyping) return;

    if (persistedSessionId && setup.worldRevisionId && option.id) {
      setLoadingMode(getLoadingMode(option));
      setLoading(true);
      try {
        const result = await submitAdventureIntent(persistedSessionId, {
          commandId: crypto.randomUUID(),
          expectedVersion: roundCount,
          choiceId: option.id,
        });
        applyServerAdventure(result.adventure);
        setOptions(toChatOptions(result.adventure.snapshot.choices.map((choice) => ({
          choiceId: choice.choiceId,
          text: choice.text,
          impact: {},
        }))));
        if (result.status !== 'SUCCEEDED') {
          console.error('Server rejected choice intent:', result.failureMessage);
        }
      } catch (error) {
        console.error('Server choice intent failed:', error);
      } finally {
        setLoading(false);
      }
      return;
    }

    const currentSessionId = useGameStore.getState().sessionId;
    setLoadingMode(getLoadingMode(option));
    addHistory({ role: 'user', content: option.text });
    setOptions([]);
    setCurrentEvent('');
    setActiveEvent(null);
    setLoading(true);

    // 独立随机事件引擎评估
    const eventRound = useGameStore.getState().roundCount;
    engineRef.current.setCurrentRound(eventRound);
    const triggeredEvent = engineRef.current.evaluateEvents(eventRound, attributes);
    let eventInjection: string | undefined;
    let currentAttrs = attributes;
    if (triggeredEvent) {
      setActiveEvent(triggeredEvent);
      addEventToHistory(triggeredEvent, eventRound);
      currentAttrs = engineRef.current.applyEvent(triggeredEvent, attributes);
      setAttributes(currentAttrs);
      eventInjection = triggeredEvent.effects.promptInjection;
      setTimeout(() => setActiveEvent(null), 3000);
    }

    try {
      const result = await sendToLLM(
          setup,
          currentAttrs,
          talents,
          history.concat({ role: 'user', content: option.text }),
          `玩家选择了：${option.text}`,
          modelConfig,
          customWorldConfig,
          eventInjection
      );

      if (useGameStore.getState().sessionId !== currentSessionId) return;

      if (result) {
        applyTurnResult(result, option.text);
      } else {
        applyFallbackTurn(option.text);
      }
      setTimeout(() => {
        void useGameStore.getState().saveCurrentToHistory();
      }, 0);
    } catch (error) {
      console.error('Action error:', error);
      applyFallbackTurn(option.text);
      setTimeout(() => {
        void useGameStore.getState().saveCurrentToHistory();
      }, 0);
    } finally {
      setLoading(false);
    }
  };

  const handleCustomSubmit = async () => {
    if (isLoading || isTyping || !customInput.trim()) return;

    const input = customInput.trim();
    if (persistedSessionId && setup.worldRevisionId) {
      setLoadingMode(getLoadingMode(null));
      setCustomInput('');
      setLoading(true);
      try {
        const result = await submitAdventureIntent(persistedSessionId, {
          commandId: crypto.randomUUID(),
          expectedVersion: roundCount,
          freeText: input,
        });
        applyServerAdventure(result.adventure);
        setOptions(toChatOptions(result.adventure.snapshot.choices.map((choice) => ({
          choiceId: choice.choiceId,
          text: choice.text,
          impact: {},
        }))));
        if (result.status !== 'SUCCEEDED') {
          console.error('Server rejected free text intent:', result.failureMessage);
        }
      } catch (error) {
        console.error('Server free text intent failed:', error);
      } finally {
        setLoading(false);
      }
      return;
    }
    const currentSessionId = useGameStore.getState().sessionId;
    setLoadingMode(getLoadingMode(null));
    setCustomInput('');
    addHistory({ role: 'user', content: input });
    setOptions([]);
    setCurrentEvent('');
    setActiveEvent(null);
    setLoading(true);

    // 独立随机事件引擎评估
    const eventRound = useGameStore.getState().roundCount;
    engineRef.current.setCurrentRound(eventRound);
    const triggeredEvent = engineRef.current.evaluateEvents(eventRound, attributes);
    let eventInjection: string | undefined;
    let currentAttrs = attributes;
    if (triggeredEvent) {
      setActiveEvent(triggeredEvent);
      addEventToHistory(triggeredEvent, eventRound);
      currentAttrs = engineRef.current.applyEvent(triggeredEvent, attributes);
      setAttributes(currentAttrs);
      eventInjection = triggeredEvent.effects.promptInjection;
      setTimeout(() => setActiveEvent(null), 3000);
    }

    try {
      const result = await sendToLLM(
          setup,
          currentAttrs,
          talents,
          history.concat({ role: 'user', content: input }),
          input,
          modelConfig,
          customWorldConfig,
          eventInjection
      );

      if (useGameStore.getState().sessionId !== currentSessionId) return;

      if (result) {
        applyTurnResult(result, input);
      } else {
        applyFallbackTurn(input);
      }
      setTimeout(() => {
        void useGameStore.getState().saveCurrentToHistory();
      }, 0);
    } catch (error) {
      console.error('Custom action error:', error);
      applyFallbackTurn(input);
      setTimeout(() => {
        void useGameStore.getState().saveCurrentToHistory();
      }, 0);
    } finally {
      setLoading(false);
    }
  };

  return (
      <div
          className="h-screen w-full flex flex-col relative overflow-hidden bg-gray-950 font-sans selection:bg-purple-500/30 selection:text-white"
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

        {/* 独立随机事件卡片 */}
        <AnimatePresence>
          {activeEvent && (
            <motion.div
                initial={{ opacity: 0, y: -20 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, y: -20 }}
                className={`fixed inset-x-4 top-20 mx-auto max-w-md p-4 rounded-xl border backdrop-blur-md z-50
                  ${activeEvent.severity === 'catastrophic' ? 'bg-red-900/80 border-red-500' :
                    activeEvent.severity === 'major' ? 'bg-orange-900/80 border-orange-500' :
                    activeEvent.severity === 'moderate' ? 'bg-yellow-900/80 border-yellow-500' :
                    'bg-slate-800/80 border-slate-500'}`}
            >
              <div className="font-bold text-lg">{activeEvent.name}</div>
              <div className="text-sm opacity-80 mt-1">{activeEvent.description}</div>
              {activeEvent.effects.attrChanges && (
                <div className="mt-2 text-xs flex gap-3">
                  {Object.entries(activeEvent.effects.attrChanges).map(([id, delta]) => (
                    <span key={id} className={delta > 0 ? 'text-green-400' : 'text-red-400'}>
                      {id}: {delta > 0 ? '+' : ''}{delta}
                    </span>
                  ))}
                </div>
              )}
            </motion.div>
          )}
        </AnimatePresence>

        {/* 顶部状态仪表盘 - 悬浮玻璃设计 */}
        <div className="z-20 px-3 py-4 sm:px-6 pointer-events-none">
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
                <div className="text-[10px] font-mono text-gray-400">
                  ROUND <span className="text-white font-bold">{roundCount}</span>
                </div>
                <div className="flex items-center gap-1.5">
                  <button
                      onClick={() => setShowModelPanel(!showModelPanel)}
                      className="p-1.5 rounded-lg bg-white/5 hover:bg-white/15 text-gray-400 hover:text-white transition-all border border-white/5"
                  >
                    ⚙️
                  </button>
                  <button
                      onClick={() => {
                        if (confirm('确定要放弃本次冒险重开吗？')) {
                          resetGame();
                          onExitToSetup();
                        }
                      }}
                      className="px-2 py-1.5 rounded-lg bg-red-500/10 hover:bg-red-500/20 text-red-400 text-[10px] font-bold border border-red-500/20 transition-all uppercase tracking-tighter"
                  >
                    RESTART
                  </button>
                </div>
              </div>
            </div>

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
          <div className="flex-1 overflow-y-auto px-4 py-2 space-y-6 custom-scrollbar pb-80 sm:pb-64">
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

            <div ref={chatEndRef} />
          </div>

          {/* 底部浮动交互面板 */}
          <div className="absolute bottom-0 left-0 right-0 p-4 sm:p-6 z-30 bg-gradient-to-t from-gray-950 via-gray-950/90 to-transparent">
            <div className="max-w-4xl mx-auto">
              {/* 随机事件 */}
              <AnimatePresence>
                {currentEvent && !isTyping && (
                    <motion.div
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
                    onClick={async () => {
                      if(confirm('确认存档并退出吗？')) {
                        await useGameStore.getState().saveCurrentToHistory();
                        resetGame();
                        onExitToSetup();
                      }
                    }}
                    className="min-h-11 px-2 text-[9px] text-gray-500 hover:text-gray-300 font-bold uppercase tracking-widest transition-all"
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

        {/* 模型配置面板 */}
        <AnimatePresence>
          {showModelPanel && (
              <FloatingModelPanel onClose={() => setShowModelPanel(false)} />
          )}
        </AnimatePresence>

        <AnimatePresence>
          {isLoading && (
              <motion.div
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
                    <div className="min-w-0">
                      <div className={`text-xs font-black uppercase tracking-[0.22em] ${
                          loadingMode === 'talent' ? 'text-amber-300' : 'text-violet-300'
                      }`}>
                        {loadingMode === 'talent' ? 'Talent Sync' : 'Fate Check'}
                      </div>
                      <div className="mt-1 text-sm font-semibold text-white">
                        {loadingMode === 'talent' ? '天赋共鸣中...' : '命运判定中...'}
                      </div>
                      <div className="mt-1 text-xs text-gray-400">
                        {loadingMode === 'talent' ? '剧情正在调取你体内沉睡的特质。' : '世界正在根据你的选择回写后续因果。'}
                      </div>
                    </div>
                  </div>
                </motion.div>
              </motion.div>
          )}
        </AnimatePresence>
      </div>
  );
}

function FloatingModelPanel({ onClose }: { onClose: () => void }) {
  const { modelConfig, setModelConfig, getDefaultModelConfig } = useGameStore();
  const [position, setPosition] = useState({ x: 20, y: 100 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragOffset, setDragOffset] = useState({ x: 0, y: 0 });
  const panelRef = useRef<HTMLDivElement>(null);

  const handleMouseDown = (e: React.MouseEvent) => {
    setIsDragging(true);
    setDragOffset({
      x: e.clientX - position.x,
      y: e.clientY - position.y,
    });
  };

  useEffect(() => {
    if (!isDragging) return;
    const handleMouseMove = (e: MouseEvent) => {
      setPosition({
        x: Math.max(0, Math.min(window.innerWidth - 280, e.clientX - dragOffset.x)),
        y: Math.max(0, Math.min(window.innerHeight - 200, e.clientY - dragOffset.y)),
      });
    };
    const handleMouseUp = () => setIsDragging(false);
    window.addEventListener('mousemove', handleMouseMove);
    window.addEventListener('mouseup', handleMouseUp);
    return () => {
      window.removeEventListener('mousemove', handleMouseMove);
      window.removeEventListener('mouseup', handleMouseUp);
    };
  }, [isDragging, dragOffset]);

  return (
      <motion.div
          ref={panelRef}
          initial={{ opacity: 0, scale: 0.9 }}
          animate={{ opacity: 1, scale: 1 }}
          exit={{ opacity: 0, scale: 0.9 }}
          style={{ left: position.x, top: position.y }}
          className="fixed z-50 glass-card p-4 w-72 cursor-move bg-black/60 backdrop-blur-xl shadow-2xl rounded-2xl border border-white/10"
          onMouseDown={handleMouseDown}
      >
        <div className="flex items-center justify-between mb-3 border-b border-white/5 pb-2">
          <span className="text-xs font-black uppercase tracking-widest text-gray-300">System Config</span>
          <button
              onClick={onClose}
              className="w-5 h-5 flex items-center justify-center rounded bg-white/5 hover:bg-white/10 text-gray-500 transition-all"
          >
            ×
          </button>
        </div>

        <div className="space-y-4">
          <div>
            <label className="text-[10px] text-gray-500 uppercase tracking-widest block mb-1.5">Provider</label>
            <select
                value={modelConfig.provider}
                onChange={(e) => {
                  const newProvider = e.target.value as 'ollama' | 'deepseek' | 'lmstudio';
                  setModelConfig(getDefaultModelConfig(newProvider));
                }}
                className="w-full px-2 py-1.5 rounded-lg bg-gray-900 border border-white/10 text-xs text-white focus:border-purple-500 outline-none transition-all"
            >
              <option value="ollama">Ollama (Local)</option>
              <option value="lmstudio">LM Studio (Local)</option>
              <option value="deepseek">DeepSeek</option>
            </select>
          </div>

          <div>
            <label className="text-[10px] text-gray-500 uppercase tracking-widest block mb-1.5">Model Name</label>
            <input
                type="text"
                value={modelConfig.modelName}
                onChange={(e) => setModelConfig({ modelName: e.target.value })}
                placeholder="e.g. qwen2.5:7b"
                className="w-full px-2 py-1.5 rounded-lg bg-gray-900 border border-white/10 text-xs text-white focus:border-purple-500 outline-none transition-all"
            />
          </div>

          {modelConfig.provider !== 'ollama' && (
              <div className="space-y-4 pt-2 border-t border-white/5">
                <div>
                  <label className="text-[10px] text-gray-500 uppercase tracking-widest block mb-1.5">API Key</label>
                  <input
                      type="password"
                      value={modelConfig.apiKey || ''}
                      onChange={(e) => setModelConfig({ apiKey: e.target.value })}
                      placeholder="sk-..."
                      className="w-full px-2 py-1.5 rounded-lg bg-gray-900 border border-white/10 text-xs text-white focus:border-purple-500 outline-none"
                  />
                </div>
                <div>
                  <label className="text-[10px] text-gray-500 uppercase tracking-widest block mb-1.5">Base URL</label>
                  <input
                      type="text"
                      value={modelConfig.baseUrl || ''}
                      onChange={(e) => setModelConfig({ baseUrl: e.target.value })}
                      placeholder="https://api.xxx.com"
                      className="w-full px-2 py-1.5 rounded-lg bg-gray-900 border border-white/10 text-xs text-white focus:border-purple-500 outline-none"
                  />
                </div>
              </div>
          )}

          {modelConfig.provider === 'ollama' && (
              <div className="pt-2 border-t border-white/5">
                <label className="text-[10px] text-gray-500 uppercase tracking-widest block mb-1.5">Ollama URL</label>
                <input
                    type="text"
                    value={modelConfig.baseUrl || '/api'}
                    onChange={(e) => setModelConfig({ baseUrl: e.target.value })}
                    className="w-full px-2 py-1.5 rounded-lg bg-gray-900 border border-white/10 text-xs text-white focus:border-purple-500 outline-none"
                />
              </div>
          )}
        </div>
      </motion.div>
  );
}
