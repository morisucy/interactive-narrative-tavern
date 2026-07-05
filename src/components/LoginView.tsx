import { useMemo, useState } from 'react';
import { motion } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';

type Mode = 'login' | 'register';

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function validateEmail(email: string): string | null {
  if (!email.trim()) return '请输入邮箱';
  if (!EMAIL_RE.test(email.trim())) return '邮箱格式不正确';
  return null;
}

function validatePassword(password: string): string | null {
  if (!password) return '请输入密码';
  if (password.length < 8) return '密码至少 8 位';
  return null;
}

export function LoginView() {
  const { loginWithPassword, registerUser, authError, isLoading } = useGameStore();
  const [mode, setMode] = useState<Mode>('login');

  // Shared fields
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  // Register-only fields
  const [confirmPassword, setConfirmPassword] = useState('');
  const [nickname, setNickname] = useState('');
  const [gender, setGender] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const isLogin = mode === 'login';

  const canSubmit = useMemo(() => {
    if (submitting || isLoading) return false;
    if (!email.trim() || !password) return false;
    if (isLogin) return true;
    if (!confirmPassword || !nickname.trim()) return false;
    if (nickname.trim().length < 2 || nickname.trim().length > 30) return false;
    return true;
  }, [email, password, confirmPassword, nickname, submitting, isLoading, isLogin]);

  const switchMode = () => {
    setMode(isLogin ? 'register' : 'login');
    setLocalError(null);
  };

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setLocalError(null);

    const emailErr = validateEmail(email);
    if (emailErr) { setLocalError(emailErr); return; }

    const pwErr = validatePassword(password);
    if (pwErr) { setLocalError(pwErr); return; }

    if (!isLogin) {
      if (password !== confirmPassword) {
        setLocalError('两次输入的密码不一致');
        return;
      }
      const trimmedNick = nickname.trim();
      if (trimmedNick.length < 2 || trimmedNick.length > 30) {
        setLocalError('昵称需要 2-30 个字符');
        return;
      }
    }

    setSubmitting(true);
    try {
      if (isLogin) {
        await loginWithPassword(email.trim(), password);
      } else {
        await registerUser(email.trim(), password, nickname.trim(), gender.trim() || undefined);
      }
    } finally {
      setSubmitting(false);
    }
  };

  const displayError = localError || authError;

  return (
    <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6">
      <motion.div
        initial={{ opacity: 0, y: 24 }}
        animate={{ opacity: 1, y: 0 }}
        className="glass-card neon-container w-full max-w-md overflow-hidden p-6 sm:p-8"
      >
        <div className="text-center">
          <div className="inline-flex items-center gap-2 rounded-full border border-amber-300/20 bg-amber-300/10 px-3 py-1 text-xs uppercase tracking-[0.24em] text-amber-200">
            {isLogin ? 'Sign In' : 'Sign Up'}
          </div>
          <h1 className="mt-4 text-2xl sm:text-3xl font-black text-white">
            {isLogin ? '进入叙事酒馆' : '创建你的账号'}
          </h1>
          <p className="mt-2 text-sm text-gray-400">
            {isLogin
              ? '登录后自动加载你的能力配置与历史存档'
              : '注册后即可开始你的冒险旅程'}
          </p>
        </div>

        <form className="mt-6 space-y-4" onSubmit={handleSubmit}>
          <label className="block">
            <div className="mb-1.5 text-sm font-medium text-gray-300">邮箱</div>
            <input
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              type="email"
              autoComplete="email"
              className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
              placeholder="your@email.com"
            />
          </label>

          <label className="block">
            <div className="mb-1.5 text-sm font-medium text-gray-300">密码</div>
            <input
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              type="password"
              autoComplete={isLogin ? 'current-password' : 'new-password'}
              className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
              placeholder="至少 8 位"
            />
          </label>

          {!isLogin && (
            <>
              <label className="block">
                <div className="mb-1.5 text-sm font-medium text-gray-300">确认密码</div>
                <input
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  type="password"
                  autoComplete="new-password"
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="再次输入密码"
                />
              </label>

              <label className="block">
                <div className="mb-1.5 text-sm font-medium text-gray-300">昵称</div>
                <input
                  value={nickname}
                  onChange={(e) => setNickname(e.target.value)}
                  type="text"
                  autoComplete="nickname"
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="2-30 个字符"
                />
              </label>

              <label className="block">
                <div className="mb-1.5 text-sm font-medium text-gray-300">性别 <span className="text-gray-500 font-normal">(选填)</span></div>
                <input
                  value={gender}
                  onChange={(e) => setGender(e.target.value)}
                  type="text"
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="如：男 / 女 / 其他"
                />
              </label>
            </>
          )}

          {displayError ? (
            <div className="rounded-2xl border border-rose-400/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100">
              {displayError}
            </div>
          ) : null}

          <button
            type="submit"
            disabled={!canSubmit}
            className="w-full rounded-2xl bg-gradient-to-r from-cyan-400 to-emerald-400 px-4 py-3 font-semibold text-slate-950 transition disabled:cursor-not-allowed disabled:opacity-50"
          >
            {submitting
              ? (isLogin ? '正在验证身份...' : '正在注册...')
              : (isLogin ? '登录并进入酒馆' : '注册并进入酒馆')}
          </button>
        </form>

        <div className="mt-5 text-center">
          <button
            type="button"
            onClick={switchMode}
            className="text-sm text-cyan-300 hover:text-cyan-200 transition"
          >
            {isLogin ? '没有账号？注册' : '已有账号？登录'}
          </button>
        </div>
      </motion.div>
    </div>
  );
}
