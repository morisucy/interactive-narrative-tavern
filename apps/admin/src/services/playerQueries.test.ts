import { QueryClient } from '@tanstack/react-query'
import { describe, expect, it } from 'vitest'
import type { AuthMeResponse, UserCapabilities } from '../../../../src/types'
import {
  clearPlayerAuthentication,
  playerAuthQueryKey,
  projectPlayerMenus,
  setPlayerAuthentication,
} from '../../../../src/services/playerQueries'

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
})
