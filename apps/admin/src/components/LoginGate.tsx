import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
  type FormEvent,
  type ReactNode,
} from 'react'
import { useQueryClient } from '@tanstack/react-query'
import {
  AUTH_EXPIRED_EVENT,
  clearAuthentication,
  loginWithPassword,
  logoutAuthentication,
  refreshAuthentication,
  type AdminAuthentication,
} from '../services/api'

interface AdminAuthContextValue {
  authentication: AdminAuthentication
  hasPermission: (permission: string) => boolean
  logout: () => Promise<void>
}

const AdminAuthContext = createContext<AdminAuthContextValue | null>(null)

export function useAdminAuth(): AdminAuthContextValue {
  const context = useContext(AdminAuthContext)
  if (!context) {
    throw new Error('useAdminAuth must be used inside LoginGate')
  }
  return context
}

export default function LoginGate({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [restoring, setRestoring] = useState(true)
  const [authentication, setAuthentication] = useState<AdminAuthentication | null>(null)

  useEffect(() => {
    let active = true
    refreshAuthentication()
      .then(result => {
        if (active) setAuthentication(result)
      })
      .catch(() => {
        clearAuthentication()
      })
      .finally(() => {
        if (active) setRestoring(false)
      })
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    const expire = () => {
      queryClient.clear()
      setAuthentication(null)
    }
    window.addEventListener(AUTH_EXPIRED_EVENT, expire)
    return () => window.removeEventListener(AUTH_EXPIRED_EVENT, expire)
  }, [queryClient])

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setLoading(true)
    setError('')
    try {
      const result = await loginWithPassword(email.trim(), password)
      queryClient.clear()
      setAuthentication(result)
    } catch {
      setError('邮箱或密码错误')
    } finally {
      setLoading(false)
    }
  }

  const context = useMemo<AdminAuthContextValue | null>(() => {
    if (!authentication) return null
    return {
      authentication,
      hasPermission: permission => authentication.capabilities?.permissionCodes?.includes(permission) ?? false,
      logout: async () => {
        await logoutAuthentication()
        queryClient.clear()
        setAuthentication(null)
      },
    }
  }, [authentication, queryClient])

  if (restoring) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-neutral-950 text-sm text-neutral-300">
        正在恢复会话...
      </div>
    )
  }

  if (context) {
    return <AdminAuthContext.Provider value={context}>{children}</AdminAuthContext.Provider>
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-neutral-950 px-4 py-8 sm:px-6">
      <form onSubmit={handleSubmit} className="w-full max-w-sm space-y-5 rounded-md border border-neutral-800 bg-neutral-900 p-6 shadow-xl sm:p-8">
        <div>
          <p className="text-xs font-semibold uppercase text-emerald-400">Admin Console</p>
          <h1 className="mt-2 text-2xl font-semibold text-white">管理端登录</h1>
        </div>

        {error && (
          <p role="alert" className="rounded border border-red-800 bg-red-950 px-3 py-2 text-sm text-red-200">
            {error}
          </p>
        )}

        <label className="block">
          <span className="mb-1.5 block text-sm text-neutral-300">邮箱</span>
          <input
            className="w-full rounded border border-neutral-700 bg-neutral-950 px-3 py-2.5 text-base text-white outline-none focus:border-emerald-500"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={event => setEmail(event.target.value)}
          />
        </label>

        <label className="block">
          <span className="mb-1.5 block text-sm text-neutral-300">密码</span>
          <input
            className="w-full rounded border border-neutral-700 bg-neutral-950 px-3 py-2.5 text-base text-white outline-none focus:border-emerald-500"
            type="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={event => setPassword(event.target.value)}
          />
        </label>

        <button
          type="submit"
          disabled={loading}
          className="w-full rounded bg-emerald-600 px-4 py-2.5 font-medium text-white hover:bg-emerald-500 disabled:cursor-not-allowed disabled:opacity-50"
        >
          {loading ? '登录中...' : '登录'}
        </button>
      </form>
    </main>
  )
}
