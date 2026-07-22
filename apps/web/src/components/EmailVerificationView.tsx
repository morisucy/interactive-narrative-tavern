import { useCallback, useEffect, useRef, useState } from 'react';
import { usePlayerAuth } from './PlayerAuthProvider';
import { emailVerificationErrorMessage } from '../services/emailVerification';
import { ApiError } from '../services/apiClient';

type VerificationState = 'missing' | 'verifying' | 'invalid' | 'failed';

export function EmailVerificationView({
  token,
  onVerified,
  onReturn,
}: {
  token: string | null;
  onVerified: () => void;
  onReturn: () => void;
}) {
  const { verifyEmail } = usePlayerAuth();
  const started = useRef(false);
  const [state, setState] = useState<VerificationState>(token ? 'verifying' : 'missing');
  const [message, setMessage] = useState(
    token ? '正在验证邮箱...' : '验证链接缺少必要信息，请重新打开邮件中的完整链接。',
  );

  const submit = useCallback(async () => {
    if (!token) return;
    setState('verifying');
    setMessage('正在验证邮箱...');
    try {
      await verifyEmail(token);
      onVerified();
    } catch (error) {
      setState(error instanceof ApiError && error.code === 'VERIFICATION_TOKEN_INVALID' ? 'invalid' : 'failed');
      setMessage(emailVerificationErrorMessage(error));
    }
  }, [onVerified, token, verifyEmail]);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true;
    void submit();
  }, [submit, token]);

  return (
    <div className="flex min-h-screen w-full items-center justify-center px-4 py-20 sm:px-6">
      <section className="glass-card w-full max-w-md border border-white/10 p-6 text-center sm:p-8" aria-live="polite">
        <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full border border-emerald-300/30 bg-emerald-300/10 text-lg font-semibold text-emerald-100">
          {state === 'verifying' ? '...' : state === 'invalid' || state === 'failed' ? '!' : '?'}
        </div>
        <h1 className="mt-5 text-xl font-semibold text-white">邮箱验证</h1>
        <p className={`mt-3 text-sm leading-6 ${state === 'invalid' || state === 'failed' ? 'text-rose-200' : 'text-gray-300'}`}>
          {message}
        </p>
        {state === 'failed' ? (
          <button
            type="button"
            onClick={() => void submit()}
            className="mt-6 min-h-11 w-full rounded border border-emerald-300/40 bg-emerald-300/10 px-4 py-2 text-sm font-medium text-emerald-100 transition hover:bg-emerald-300/20"
          >
            重新验证
          </button>
        ) : null}
        {state === 'missing' || state === 'invalid' ? (
          <button
            type="button"
            onClick={onReturn}
            className="mt-6 min-h-11 w-full rounded border border-white/15 bg-white/5 px-4 py-2 text-sm font-medium text-white transition hover:bg-white/10"
          >
            返回登录
          </button>
        ) : null}
      </section>
    </div>
  );
}
