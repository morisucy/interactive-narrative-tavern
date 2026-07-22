import { useEffect, useMemo, useRef, useState } from 'react';
import { motion } from 'framer-motion';
import { usePlayerAuth } from './PlayerAuthProvider';

type Mode = 'login' | 'register' | 'forgot';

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
  const {
    clearCredentialError,
    error: authError,
    isLoading,
    loginWithPassword,
    registerUser,
    requestPasswordReset,
  } = usePlayerAuth();
  const [mode, setMode] = useState<Mode>('login');
  const headingRef = useRef<HTMLHeadingElement>(null);

  // Shared fields
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');

  // Register-only fields
  const [confirmPassword, setConfirmPassword] = useState('');
  const [nickname, setNickname] = useState('');

  const [submitting, setSubmitting] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const isLogin = mode === 'login';
  const isRegister = mode === 'register';
  const isForgot = mode === 'forgot';
  const modeChangeDisabled = submitting || isLoading;

  useEffect(() => {
    headingRef.current?.focus();
  }, [mode]);

  const canSubmit = useMemo(() => {
    if (submitting || isLoading) return false;
    if (!email.trim()) return false;
    if (isForgot) return notice === null;
    if (!password) return false;
    if (isLogin) return true;
    if (!confirmPassword || !nickname.trim()) return false;
    if (nickname.trim().length < 2 || nickname.trim().length > 30) return false;
    return true;
  }, [email, password, confirmPassword, nickname, submitting, isLoading, isForgot, isLogin, notice]);

  const switchMode = () => {
    if (modeChangeDisabled) return;
    setMode(isLogin ? 'register' : 'login');
    setPassword('');
    setConfirmPassword('');
    setLocalError(null);
    setNotice(null);
    clearCredentialError();
  };

  const showPasswordReset = () => {
    if (modeChangeDisabled) return;
    setMode('forgot');
    setPassword('');
    setConfirmPassword('');
    setLocalError(null);
    setNotice(null);
    clearCredentialError();
  };

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setLocalError(null);

    const emailErr = validateEmail(email);
    if (emailErr) { setLocalError(emailErr); return; }

    if (!isForgot) {
      const pwErr = validatePassword(password);
      if (pwErr) { setLocalError(pwErr); return; }
    }

    if (isRegister) {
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
      if (isForgot) {
        const accepted = await requestPasswordReset(email.trim());
        if (accepted) {
          setNotice('如果该邮箱存在可恢复账号，我们会发送密码重置邮件。');
        } else {
          setLocalError('暂时无法提交重置请求，请稍后再试。');
        }
      } else if (isLogin) {
        await loginWithPassword(email.trim(), password);
      } else {
        const result = await registerUser(email.trim(), password, nickname.trim());
        if (result === 'verification-required') {
          setNotice('注册成功，请查收验证邮件后再登录。');
        }
      }
    } finally {
      setSubmitting(false);
    }
  };

  const displayError = localError || (isForgot ? null : authError);

  return (
    <div className="flex min-h-screen w-full items-start justify-center px-4 pb-4 pt-40 sm:items-center sm:p-6">
      <motion.div
        initial={{ opacity: 0, y: 24 }}
        animate={{ opacity: 1, y: 0 }}
        className="glass-card neon-container w-full max-w-md overflow-hidden p-6 sm:p-8"
      >
        <div className="text-center">
          <div className="inline-flex items-center gap-2 rounded-full border border-amber-300/20 bg-amber-300/10 px-3 py-1 text-xs uppercase tracking-[0.24em] text-amber-200">
            {isLogin ? 'Sign In' : isRegister ? 'Sign Up' : 'Recovery'}
          </div>
          <h1
            ref={headingRef}
            tabIndex={-1}
            className="mt-4 text-2xl font-black text-white outline-none sm:text-3xl"
          >
            {isLogin ? '进入叙事酒馆' : isRegister ? '创建你的账号' : '找回账号'}
          </h1>
          <p className="mt-2 text-sm text-gray-400">
            {isLogin
              ? '登录后自动加载你的能力配置与历史存档'
              : isRegister
                ? '完成邮箱验证后即可开始你的冒险旅程'
                : '我们会向可恢复账号发送一次性重置链接'}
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
              required
              className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
              placeholder="your@email.com"
            />
          </label>

          {!isForgot ? (
            <label className="block">
              <div className="mb-1.5 text-sm font-medium text-gray-300">密码</div>
              <input
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                type="password"
                autoComplete={isLogin ? 'current-password' : 'new-password'}
                required
                className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                placeholder="至少 8 位"
              />
            </label>
          ) : null}

          {isRegister && (
            <>
              <label className="block">
                <div className="mb-1.5 text-sm font-medium text-gray-300">确认密码</div>
                <input
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  type="password"
                  autoComplete="new-password"
                  required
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
                  required
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="2-30 个字符"
                />
              </label>

            </>
          )}

          {displayError ? (
            <div id="auth-error" role="alert" className="rounded-2xl border border-rose-400/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100">
              {displayError}
            </div>
          ) : null}

          {notice ? (
            <div role="status" className="rounded-2xl border border-emerald-400/20 bg-emerald-400/10 px-4 py-3 text-sm text-emerald-100">
              {notice}
            </div>
          ) : null}

          <button
            type="submit"
            disabled={!canSubmit}
            className="w-full rounded-2xl bg-gradient-to-r from-cyan-400 to-emerald-400 px-4 py-3 font-semibold text-slate-950 transition disabled:cursor-not-allowed disabled:opacity-50"
          >
            {submitting
              ? (isLogin ? '正在验证身份...' : isRegister ? '正在注册...' : '正在提交...')
              : (isLogin ? '登录并进入酒馆' : isRegister ? '创建账号' : notice ? '请求已受理' : '发送重置邮件')}
          </button>
        </form>

        <div className="mt-5 flex flex-col items-center gap-3 text-center">
          <button
            type="button"
            onClick={switchMode}
            disabled={modeChangeDisabled}
            className="inline-flex min-h-11 items-center justify-center px-2 text-sm text-cyan-300 transition hover:text-cyan-200 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {isLogin ? '没有账号？注册' : '返回登录'}
          </button>
          {isLogin ? (
            <button
              type="button"
              onClick={showPasswordReset}
              disabled={modeChangeDisabled}
              className="inline-flex min-h-11 items-center justify-center px-2 text-sm text-gray-400 transition hover:text-white disabled:cursor-not-allowed disabled:opacity-50"
            >
              忘记密码？
            </button>
          ) : null}
        </div>
      </motion.div>
    </div>
  );
}
