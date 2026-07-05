import { motion } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';
import { generateEnding } from '../services/llmService';
import { useEffect, useState } from 'react';
import { getWorldConfig } from '../worldConfigs';
import { ENDING_CONFIGS, determineEndingRoute } from '../services/endingService';
import type { EndingRoute } from '../types';

export function EndgameView({ onRestart }: { onRestart?: () => void }) {
  const { setup, attributes, talents, resetGame, startNewCycle, ngPlus, finalTitle, finalComment, endingRoute, setFinalResult, modelConfig, customWorldConfig } = useGameStore();
  const [isGenerating, setIsGenerating] = useState(!finalTitle);
  const [title, setTitle] = useState(finalTitle);
  const [comment, setComment] = useState(finalComment);

  const route: EndingRoute = endingRoute || determineEndingRoute(attributes);
  const routeConfig = ENDING_CONFIGS[route];

  const config = getWorldConfig(setup.worldType, customWorldConfig);

  useEffect(() => {
    if (!finalTitle) {
      generateEnding(setup, attributes, talents, [], modelConfig, customWorldConfig, route).then((result) => {
        if (result) {
          setTitle(result.title);
          setComment(result.comment);
          setFinalResult(result.title, result.comment);
          // 保存到历史记录
          void useGameStore.getState().saveCurrentToHistory();
        }
        setIsGenerating(false);
      });
    }
  }, [attributes, customWorldConfig, finalTitle, modelConfig, setFinalResult, setup, talents]);

  // Bug 6 修复：重置 store 状态后，通过 onRestart 通知 App.tsx 重置 setupPhase
  const handleRestart = () => {
    resetGame();
    if (onRestart) {
      onRestart();
    }
  };

  // 动态计算总分 (0-100)
  const totalScorePercent = attributes.reduce((sum, attr) => {
    const def = config.attributes.find(a => a.id === attr.id);
    const max = def?.max || 100;
    return sum + (attr.value / max);
  }, 0) / config.attributes.length * 100;

  const maxScore = 100;
  const scorePercent = Math.round(totalScorePercent);

  const getGrade = (percent: number) => {
    if (percent >= 90) return { grade: 'S', color: '#ffd700' };
    if (percent >= 80) return { grade: 'A', color: '#10b981' };
    if (percent >= 70) return { grade: 'B', color: '#3b82f6' };
    if (percent >= 60) return { grade: 'C', color: '#f59e0b' };
    return { grade: 'D', color: '#ef4444' };
  };

  const { grade, color } = getGrade(scorePercent);

  // 获取天赋名称
  const talentNames = talents.map(id => {
    const talent = config.talents.find(t => t.id === id);
    return talent?.name || id;
  });

  return (
      <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6">
        <motion.div
            initial={{ opacity: 0, scale: 0.9 }}
            animate={{ opacity: 1, scale: 1 }}
            className="glass-card p-4 sm:p-6 w-full max-w-md mx-auto text-center shadow-2xl"
        >
          <motion.div
              initial={{ scale: 0 }}
              animate={{ scale: 1 }}
              transition={{ delay: 0.2, type: 'spring' }}
              className="text-6xl sm:text-8xl mb-3"
          >
            {grade}
          </motion.div>

          <h2 className="text-xl sm:text-2xl font-bold mb-2">冒险结束</h2>

          <div className={`mb-3 ${routeConfig.color}`}>
            <div className="text-2xl sm:text-3xl font-bold mb-1">
              {routeConfig.icon} {routeConfig.title}之路
            </div>
            <p className="text-xs sm:text-sm opacity-80">{routeConfig.description}</p>
          </div>

          {isGenerating ? (
              <p className="text-gray-400 animate-pulse text-sm">命运结算中...</p>
          ) : (
              <>
                <p className="text-base sm:text-lg mb-1" style={{ color }}>
                  {title || '冒险家'}
                </p>
                <p className="text-gray-400 text-xs sm:text-sm mb-4 sm:mb-6">{comment || '你的旅程到此结束。'}</p>
              </>
          )}

          {/* 天赋展示 */}
          {talentNames.length > 0 && (
              <div className="mb-4">
                <div className="text-xs text-gray-400 mb-1">天赋</div>
                <div className="flex flex-wrap justify-center gap-1">
                  {talentNames.map((name, idx) => (
                      <span key={idx} className="px-2 py-1 rounded-full bg-purple-500/20 text-purple-300 text-xs">
                  {name}
                </span>
                  ))}
                </div>
              </div>
          )}

          {/* 属性展示 */}
          <div className="grid grid-cols-2 gap-2 sm:gap-3 mb-4 sm:mb-6">
            {config.attributes.map((attr) => {
              const attrValue = attributes.find(a => a.id === attr.id)?.value || 0;
              return (
                  <div key={attr.id} className="glass-card p-2 sm:p-3 shadow-md border-transparent">
                    <div className="text-xs text-gray-400 mb-0.5 flex items-center gap-1 justify-center">
                      <span>{attr.icon}</span>
                      <span>{attr.name}</span>
                    </div>
                    <div className="text-xl sm:text-2xl font-bold" style={{ color: attr.color }}>
                      {attrValue}
                    </div>
                  </div>
              );
            })}
          </div>

          {/* 总分 */}
          <div className="mb-4 sm:mb-6">
            <div className="text-xs sm:text-sm text-gray-400 mb-1">综合评分</div>
            <div className="text-3xl sm:text-4xl font-bold">
              {scorePercent} <span className="text-base sm:text-lg text-gray-500">/ {maxScore}</span>
            </div>
          </div>

          {/* 周目信息 */}
          {ngPlus.cycleCount > 0 && (
            <div className="mb-3 text-amber-400 text-sm font-medium">
              ✨ 第 {ngPlus.cycleCount} 周目完成
            </div>
          )}

          <motion.button
              whileTap={{ scale: 0.98 }}
              onClick={() => { startNewCycle(); }}
              className="w-full py-3 sm:py-4 rounded-lg bg-gradient-to-r from-amber-500 to-yellow-500 font-medium text-sm sm:text-base hover:shadow-lg hover:shadow-amber-500/30 transition-all mb-2 text-black"
          >
            ✨ 开始新周目 (NG+)
          </motion.button>

          <motion.button
              whileTap={{ scale: 0.98 }}
              onClick={handleRestart}
              className="w-full py-3 sm:py-4 rounded-lg bg-gradient-to-r from-purple-500 to-pink-500 font-medium text-sm sm:text-base hover:shadow-lg hover:shadow-purple-500/30 transition-all"
          >
            🔄 完全重新开始
          </motion.button>
        </motion.div>
      </div>
  );
}
