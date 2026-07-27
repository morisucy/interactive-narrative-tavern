import { useState, useRef } from 'react';
import { motion } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';
import { createStructuredPrivateWorld, generatePrivateWorld, uploadPrivateWorld } from '../services/worldClient';
import { MyWorldsPanel } from './MyWorldsPanel';
import type { WorldType } from '../types';

interface ParsingStage {
  text: string;
  progress: string;
}

export function CustomWorldUploadView() {
  const { setWorldType } = useGameStore();
  const [inputText, setInputText] = useState('');
  const [structuredMode, setStructuredMode] = useState(false);
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [isParsing, setIsParsing] = useState(false);
  const [parsingStage, setParsingStage] = useState<ParsingStage | null>(null);
  const [error, setError] = useState('');
  const fileInputRef = useRef<HTMLInputElement>(null);

  const handleFileUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    if (file.size > 1_048_576) {
      setError('文件不能超过 1 MiB');
      return;
    }
    setSelectedFile(file);
    setError('');
  };

  const handleGenerate = async () => {
    if (!structuredMode && !selectedFile && inputText.trim().length < 100) {
      setError('请输入至少100个字符的故事设定');
      return;
    }

    setIsParsing(true);
    setError('');
    setParsingStage({ text: '正在解读世界法则...', progress: '0%' });

    try {
      setParsingStage({ text: structuredMode ? 'Java 正在校验结构化世界...' : 'Java 正在调用模型生成世界规则...', progress: '35%' });
      let result;
      if (structuredMode) {
        let manifest: unknown;
        try {
          manifest = JSON.parse(inputText);
        } catch {
          throw new Error('结构化世界必须是有效 JSON');
        }
        result = await createStructuredPrivateWorld(manifest);
      } else if (selectedFile) {
        result = await uploadPrivateWorld(selectedFile);
      } else {
        result = await generatePrivateWorld(inputText);
      }

      if (result) {
        setParsingStage({ text: '世界已生成！正在跳转...', progress: '100%' });
        await new Promise(resolve => setTimeout(resolve, 1000));

        // 将解析结果注入到 store
        // 这里需要创建一个临时的世界配置并应用
        setWorldType('custom_world' as WorldType);
        // 通知主应用跳转到正常流程
        window.dispatchEvent(new CustomEvent('customWorldReady', {
          detail: { parsedWorld: result.config, worldRevision: result.revision }
        }));
      } else {
        setError('世界解析失败，请尝试更详细的故事设定');
        setIsParsing(false);
        setParsingStage(null);
      }
    } catch {
      setError('解析过程中出错，请重试');
      setIsParsing(false);
      setParsingStage(null);
    }
  };

  const handleBack = () => {
    window.dispatchEvent(new CustomEvent('backToSetup'));
  };

  return (
      <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6">
        <motion.div
            initial={{ opacity: 0, y: 20 }}
            animate={{ opacity: 1, y: 0 }}
            className="glass-card p-4 sm:p-8 w-full max-w-2xl shadow-2xl"
        >
          <button
              onClick={handleBack}
              className="text-gray-400 hover:text-white text-sm mb-4"
          >
            ← 返回
          </button>

          <h1 className="text-xl sm:text-2xl font-bold text-center mb-2 bg-gradient-to-r from-cyan-400 to-purple-400 bg-clip-text text-transparent">
            ✨ 自定义世界
          </h1>
          <p className="text-center text-gray-400 text-xs sm:text-sm mb-6">
            Custom World Weaver — 注入你的故事，开启独特冒险
          </p>

          {!isParsing ? (
              <>
                <div className="mb-4">
                  <div className="flex items-center justify-between mb-2">
                    <label className="block text-xs sm:text-sm font-medium text-gray-300">
                      {structuredMode ? '结构化 World Manifest（JSON）' : '粘贴故事设定或世界观'}
                    </label>
                    <button type="button" onClick={() => { setStructuredMode(!structuredMode); setSelectedFile(null); setError(''); }} className="text-xs text-cyan-300 hover:text-cyan-200">
                      {structuredMode ? '切换文本模式' : '切换 JSON 模式'}
                    </button>
                  </div>
                  <textarea
                      value={inputText}
                      onChange={(e) => setInputText(e.target.value)}
                      placeholder={structuredMode ? '{"worldName":"...","rules":{...}}' : '粘贴你的小说设定、跑团背景、或者任何你想要改编成游戏世界的故事文本...'}
                      rows={10}
                      className="w-full px-3 py-2 rounded-lg bg-gray-800/50 border-transparent focus:bg-gray-800/80 focus:outline-none text-white placeholder-gray-400 text-sm resize-none transition-all shadow-inner"
                  />
                  <div className="text-xs text-gray-500 mt-1">
                    {selectedFile ? `已选择文件：${selectedFile.name}` : `${inputText.length} 字符（建议至少500字以获得最佳效果）`}
                  </div>
                </div>

                <div className="mb-6">
                  <input
                      ref={fileInputRef}
                      type="file"
                      accept=".txt,.md,.text,.json,application/json,text/plain,text/markdown"
                      onChange={handleFileUpload}
                      className="hidden"
                  />
                  {!structuredMode && <motion.button
                      whileTap={{ scale: 0.98 }}
                      onClick={() => fileInputRef.current?.click()}
                      className="w-full py-3 rounded-lg bg-white/5 hover:bg-white/10 text-gray-300 text-sm transition-colors flex items-center justify-center gap-2 shadow-sm"
                  >
                    📁 上传 .txt 或 .md 文件
                  </motion.button>}
                </div>

                {error && (
                    <div className="mb-4 p-3 rounded-lg bg-red-500/10 text-red-400 text-sm shadow-sm">
                      {error}
                    </div>
                )}

                <motion.button
                    whileTap={{ scale: 0.98 }}
                    onClick={handleGenerate}
                    disabled={structuredMode ? inputText.trim().length < 2 : (!selectedFile && inputText.trim().length < 100)}
                    className={`w-full py-3 sm:py-4 rounded-lg font-medium text-sm sm:text-base transition-all ${
                        inputText.trim().length >= 100
                            ? 'bg-gradient-to-r from-cyan-500 to-purple-500 text-white hover:shadow-lg hover:shadow-cyan-500/30'
                            : 'bg-gray-700 text-gray-500 cursor-not-allowed'
                    }`}
                >
                  生成世界规则 ✨
                </motion.button>
              </>
          ) : (
              <div className="text-center py-12">
                <div className="mb-6">
                  <div className="w-20 h-20 mx-auto mb-4 relative">
                    <div className="absolute inset-0 border-4 border-cyan-500/30 rounded-full" />
                    <motion.div
                        className="absolute inset-0 border-4 border-transparent rounded-full"
                        style={{ borderTopColor: '#06b6d4', borderRightColor: '#06b6d4' }}
                        animate={{ rotate: 360 }}
                        transition={{ duration: 1, repeat: Infinity, ease: 'linear' }}
                    />
                    <div className="absolute inset-2 flex items-center justify-center">
                      <span className="text-2xl">🌌</span>
                    </div>
                  </div>
                </div>

                <motion.div
                    initial={{ opacity: 0 }}
                    animate={{ opacity: 1 }}
                    className="space-y-3"
                >
                  <div className="text-lg font-medium text-white">
                    {parsingStage?.text}
                  </div>

                  <div className="w-full bg-gray-700 rounded-full h-2 overflow-hidden">
                    <motion.div
                        className="h-full bg-gradient-to-r from-cyan-500 to-purple-500"
                        initial={{ width: '0%' }}
                        animate={{ width: parsingStage?.progress || '0%' }}
                        transition={{ duration: 0.5 }}
                    />
                  </div>

                  <div className="text-xs text-gray-400">
                    正在解析你的世界设定...
                  </div>
                </motion.div>
              </div>
          )}

          <div className="mt-8 pt-6 shadow-[0_-4px_12px_rgba(0,0,0,0.1)]">
            <div className="text-xs text-gray-500 space-y-1">
              <p>💡 提示：输入越详细的故事设定，生成的世界规则越精准。</p>
              <p>你可以粘贴完整的小说章节、世界观文档、或跑团剧本。</p>
              <p>系统将自动提取世界观、属性体系和天赋池。</p>
            </div>
          </div>

          {!isParsing && <MyWorldsPanel />}
        </motion.div>
      </div>
  );
}
