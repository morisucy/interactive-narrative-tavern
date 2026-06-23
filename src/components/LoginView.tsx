import { useMemo, useState } from 'react';
import { motion } from 'framer-motion';
import { useGameStore } from '../store/useGameStore';

const presetAccounts = [
  {
    label: '超管账号',
    email: 'admin@example.com',
    password: 'Admin123456!',
    description: '拥有全部后台与游戏能力'
  },
  {
    label: '测试账号',
    email: 'tester@example.com',
    password: 'Tester123456!',
    description: '开放所有玩法与大部分内部能力'
  },
  {
    label: '普通用户',
    email: 'user@example.com',
    password: 'User123456!',
    description: '只开放基础冒险流程'
  }
];

export function LoginView() {
  const { loginWithPassword, authError, isLoading } = useGameStore();
  const [email, setEmail] = useState('tester@example.com');
  const [password, setPassword] = useState('Tester123456!');
  const [submitting, setSubmitting] = useState(false);

  const canSubmit = useMemo(
    () => Boolean(email.trim() && password.trim() && !submitting && !isLoading),
    [email, isLoading, password, submitting]
  );

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!canSubmit) {
      return;
    }

    setSubmitting(true);
    try {
      await loginWithPassword(email.trim(), password);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="min-h-screen w-full flex items-center justify-center p-4 sm:p-6">
      <motion.div
        initial={{ opacity: 0, y: 24 }}
        animate={{ opacity: 1, y: 0 }}
        className="glass-card neon-container w-full max-w-5xl overflow-hidden"
      >
        <div className="grid lg:grid-cols-[1.05fr_0.95fr]">
          <section className="p-6 sm:p-8 lg:p-10 border-b lg:border-b-0 lg:border-r border-white/10">
            <div className="inline-flex items-center gap-2 rounded-full border border-amber-300/20 bg-amber-300/10 px-3 py-1 text-xs uppercase tracking-[0.24em] text-amber-200">
              Local Auth MVP
            </div>
            <h1 className="mt-5 text-3xl sm:text-4xl font-black text-white leading-tight">
              先登录，再进入这间可持久化的叙事酒馆
            </h1>
            <p className="mt-4 text-sm sm:text-base text-gray-300 leading-7">
              现在这套前端已经开始切换到真实账号体系。登录后会自动加载你的能力配置、配额和历史存档，
              不同账号会看到不同的功能开放范围。
            </p>

            <div className="mt-8 grid gap-3">
              {presetAccounts.map((account) => (
                <button
                  key={account.email}
                  type="button"
                  onClick={() => {
                    setEmail(account.email);
                    setPassword(account.password);
                  }}
                  className="text-left rounded-2xl border border-white/10 bg-white/5 px-4 py-4 transition hover:border-cyan-300/30 hover:bg-cyan-300/10"
                >
                  <div className="flex items-center justify-between gap-3">
                    <div>
                      <div className="text-sm font-semibold text-white">{account.label}</div>
                      <div className="mt-1 text-xs text-gray-400">{account.description}</div>
                    </div>
                    <div className="text-right text-xs text-cyan-200">
                      <div>{account.email}</div>
                      <div className="mt-1 opacity-80">{account.password}</div>
                    </div>
                  </div>
                </button>
              ))}
            </div>
          </section>

          <section className="p-6 sm:p-8 lg:p-10 bg-black/10">
            <div className="text-xs uppercase tracking-[0.28em] text-cyan-200">Sign In</div>
            <h2 className="mt-4 text-2xl font-bold text-white">进入当前本地版本</h2>
            <p className="mt-2 text-sm text-gray-400">
              当前还是本地部署形态，所以这里使用的是初始化种子账号，不走短信或第三方登录。
            </p>

            <form className="mt-8 space-y-4" onSubmit={handleSubmit}>
              <label className="block">
                <div className="mb-2 text-sm font-medium text-gray-300">邮箱</div>
                <input
                  value={email}
                  onChange={(event) => setEmail(event.target.value)}
                  type="email"
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="tester@example.com"
                />
              </label>

              <label className="block">
                <div className="mb-2 text-sm font-medium text-gray-300">密码</div>
                <input
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  type="password"
                  className="w-full rounded-2xl border border-white/10 bg-white/5 px-4 py-3 text-white outline-none transition focus:border-cyan-300/40 focus:bg-white/10"
                  placeholder="Tester123456!"
                />
              </label>

              {authError ? (
                <div className="rounded-2xl border border-rose-400/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-100">
                  {authError}
                </div>
              ) : null}

              <button
                type="submit"
                disabled={!canSubmit}
                className="w-full rounded-2xl bg-gradient-to-r from-cyan-400 to-emerald-400 px-4 py-3 font-semibold text-slate-950 transition disabled:cursor-not-allowed disabled:opacity-50"
              >
                {submitting ? '正在验证身份...' : '登录并进入酒馆'}
              </button>
            </form>
          </section>
        </div>
      </motion.div>
    </div>
  );
}
