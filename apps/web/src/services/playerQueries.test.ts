import { QueryClient } from '@tanstack/react-query'
import { describe, expect, it } from 'vitest'
import type { AuthMeResponse, UserCapabilities } from '../types'
import {
  clearPlayerAuthentication,
  PLAYER_ROUTE_PATHS,
  playerAuthQueryKey,
  playerAdventuresQueryKey,
  projectPlayerMenus,
  resetPlayerAccountQueries,
  resolvePlayerRoute,
  setPlayerAuthentication,
} from './playerQueries'

const authentication: AuthMeResponse = {
  authenticated: true,
  session: { sessionId: 'session-1', expiresAt: '2026-07-16T10:00:00Z' },
  user: { userId: 'account-1', nickname: 'Player', status: 'ACTIVE' },
  capabilities: {
    roles: ['USER'],
    permissionCodes: ['auth.me.read'],
    featureFlags: { 'gameplay.core': true },
    enabledFeatures: ['gameplay.core'],
    currentQuota: null,
    menus: [],
  },
}

describe('Player authentication query state', () => {
  it('stores and clears Account state only in the Query cache', () => {
    const client = new QueryClient()

    setPlayerAuthentication(client, authentication)
    expect(client.getQueryData(playerAuthQueryKey)).toEqual(authentication)

    clearPlayerAuthentication(client)
    expect(client.getQueryData(playerAuthQueryKey)).toBeNull()
  })

  it('removes all Account-bound Player queries before an Account switch', async () => {
    const client = new QueryClient()
    client.setQueryData(playerAuthQueryKey, authentication)
    client.setQueryData(playerAdventuresQueryKey, [{ id: 'adventure-from-old-account' }])
    client.setQueryData(['unrelated'], 'preserved')

    await resetPlayerAccountQueries(client)

    expect(client.getQueryData(playerAuthQueryKey)).toBeUndefined()
    expect(client.getQueryData(playerAdventuresQueryKey)).toBeUndefined()
    expect(client.getQueryData(['unrelated'])).toBe('preserved')
  })

  it('projects only ordered Player Web page grants into navigation', () => {
    const capabilities: UserCapabilities = {
      ...authentication.capabilities,
      menus: [
        { clientApplicationCode: 'ADMIN_CONSOLE', code: 'accounts', name: '账号管理', path: '/accounts', menuType: 'PAGE', sortNo: 1 },
        { clientApplicationCode: 'PLAYER_WEB', code: 'account', name: '账号', path: '/account', menuType: 'PAGE', sortNo: 20 },
        { clientApplicationCode: 'PLAYER_WEB', code: 'adventures', name: '冒险', path: '/', menuType: 'PAGE', sortNo: 10 },
        { clientApplicationCode: 'PLAYER_WEB', code: 'hidden-action', name: '动作', path: '/action', menuType: 'ACTION', sortNo: 5 },
      ],
    }

    expect(projectPlayerMenus(capabilities)).toEqual([
      { code: 'adventures', label: '冒险', path: '/' },
      { code: 'account', label: '账号', path: '/account' },
    ])
  })

  it('makes every dynamic menu destination explicit', () => {
    expect(resolvePlayerRoute(PLAYER_ROUTE_PATHS.account)).toBe('account')
    expect(resolvePlayerRoute(PLAYER_ROUTE_PATHS.adventures)).toBe('adventures')
    expect(resolvePlayerRoute('/unknown')).toBe('adventures')
  })
})
