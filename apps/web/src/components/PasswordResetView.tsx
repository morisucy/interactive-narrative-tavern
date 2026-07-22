import { useEffect, useRef, useState } from 'react';
import { usePlayerAuth } from './PlayerAuthProvider';
import { passwordResetFailure } from '../services/passwordReset';

type ResetState = 'ready' | 'missing' | 'submitting' | 'success' | 'invalid' | 'failed';

export function PasswordResetView({
  token,
  onTokenConsumed,
  onReturn,
}: {
  token: string | null;
  onTokenConsumed: () => void;
  onReturn: () => void;
}) {
  const { confirmPasswordReset } = usePlayerAuth();
  const returnButtonRef = useRef<HTMLButtonElement>(null);
  const [password, setPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const [state, setState] = useState<ResetState>(token ? 'ready' : 'missing');
  const [message, setMessage] = useState(
    token ? null : '重置链接缺少必要信息，请重新申请。',
  );

  useEffect(() => {
    if (state === 'success' || state === 'invalid') {
      returnButtonRef.current?.focus();
    }
  }, [state]);

  const submit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!token || state === 'submitting' || state === 'success' || state === 'invalid') return;
    if (password.length < 8 || password.length > 120) {
      setState('failed');
      setMessage('新密码需要 8-120 个字符。');
      return;
    }
    if (password !== confirmation) {
      setState('failed');
      setMessage('两次输入的密码不一致。');
      return;
    }

    setState('submitting');
    setMessage(null);
    try {
      await confirmPasswordReset(token, password);
      setPassword('');
      setConfirmation('');
      setState('success');
      setMessage('密码已更新，所有旧登录会话均已失效。');
      onTokenConsumed();
    } catch (error) {
      const failure = passwordResetFailure(error);
      setState(failure.state);
      setMessage(failure.message);
      if (failure.state === 'invalid') {
        setPassword('');
        setConfirmation('');
        onTokenConsumed();
      }
    }
  };

  return (
    <div className="flex min-h-screen w-full items-start justify-center px-4 pb-6 pt-28 sm:items-center sm:p-6">
      <section className="glass-card w-full max-w-md border border-white/10 p-6 sm:p-8">
        <div className="text-center">
          <p className="text-xs font-semibold uppercase tracking-[0.2em] text-amber-200">Account Recovery</p>
          <h1 className="mt-4 text-2xl font-bold text-white">重置密码</h1>
        </div>

        {token && state !== 'success' && state !== 'invalid' ? (
          <form className="mt-6 space-y-4" onSubmit={submit}>
            <label className="block">
              <span className="mb-1.5 block text-sm font-medium text-gray-300">新密码</span>
              <input
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={120}
                required
                className="w-full rounded-xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
              />
            </label>
            <label className="block">
              <span className="mb-1.5 block text-sm font-medium text-gray-300">确认新密码</span>
              <input
                value={confirmation}
                onChange={(event) => setConfirmation(event.target.value)}
                type="password"
                autoComplete="new-password"
                minLength={8}
                maxLength={120}
                required
                className="w-full rounded-xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
              />
            </label>
            <button
              type="submit"
              disabled={state === 'submitting'}
              className="min-h-11 w-full rounded-xl bg-cyan-300 px-4 py-2.5 text-sm font-semibold text-slate-950 transition hover:bg-cyan-200 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {state === 'submitting' ? '正在更新...' : '更新密码'}
            </button>
          </form>
        ) : null}

        <div>
          {message ? (
            <p
              id="password-reset-message"
              role={state === 'success' ? 'status' : 'alert'}
              className={`mt-5 text-center text-sm leading-6 ${state === 'success' ? 'text-emerald-200' : 'text-rose-200'}`}
            >
              {message}
            </p>
          ) : null}
        </div>

        {state === 'missing' || state === 'success' || state === 'invalid' ? (
          <button
            ref={returnButtonRef}
            type="button"
            onClick={onReturn}
            className="mt-6 min-h-11 w-full rounded-xl border border-white/15 bg-white/5 px-4 py-2 text-sm font-medium text-white transition hover:bg-white/10"
          >
            返回登录
          </button>
        ) : null}
      </section>
    </div>
  );
}
