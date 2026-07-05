const BASE_URL = '/api'

function getToken(): string | null {
  return localStorage.getItem('accessToken')
}

export function setToken(token: string): void {
  localStorage.setItem('accessToken', token)
}

export function clearToken(): void {
  localStorage.removeItem('accessToken')
}

export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const token = getToken()
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(init?.headers as Record<string, string> || {})
  }
  if (token) {
    headers['Authorization'] = `Bearer ${token}`
  }
  const res = await fetch(`${BASE_URL}${path}`, { ...init, headers })
  if (res.status === 401) {
    clearToken()
    window.location.reload()
    throw new Error('Unauthorized')
  }
  if (!res.ok) {
    throw new Error(`API error: ${res.status}`)
  }
  return res.json()
}

export async function login(username: string, password: string): Promise<string> {
  const res = await fetch(`${BASE_URL}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password })
  })
  if (!res.ok) throw new Error('登录失败')
  const data = await res.json()
  const token = data.accessToken ?? data.token ?? data.access_token
  if (!token) throw new Error('未获取到 token')
  setToken(token)
  return token
}

// ops-console
export const getOverview = () => apiFetch<Record<string, unknown>>('/ops-console/overview')
export const getPipelines = () => apiFetch<unknown[]>('/ops-console/pipelines')
export const getReleases = () => apiFetch<unknown[]>('/ops-console/releases')
export const getDeployments = () => apiFetch<unknown[]>('/ops-console/deployments')

// admin
export const getUsers = () => apiFetch<unknown[]>('/admin/users')
export const updateUserRole = (id: string, role: string) =>
  apiFetch<unknown>(`/admin/users/${id}/role`, { method: 'PATCH', body: JSON.stringify({ role }) })
export const getSessions = () => apiFetch<unknown[]>('/admin/sessions')
export const deleteSession = (id: string) =>
  apiFetch<unknown>(`/admin/sessions/${id}`, { method: 'DELETE' })
