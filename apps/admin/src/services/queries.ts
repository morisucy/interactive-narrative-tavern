import {
  queryOptions,
  useMutation,
  useQuery,
  useQueryClient,
  type QueryClient,
} from '@tanstack/react-query'
import {
  assignAccountRole,
  getAccounts,
  getAdventures,
  revokeAccountRole,
} from './api'

export const adminQueryKeys = {
  accounts: ['admin', 'accounts'] as const,
  adventures: ['admin', 'adventures'] as const,
}

export function accountsQueryOptions(page = 1, limit = 20) {
  return queryOptions({
    queryKey: [...adminQueryKeys.accounts, page, limit],
    queryFn: () => getAccounts(page, limit),
  })
}

export function adventuresQueryOptions(page = 1, limit = 20) {
  return queryOptions({
    queryKey: [...adminQueryKeys.adventures, page, limit],
    queryFn: () => getAdventures(page, limit),
  })
}

export function invalidateAccountQueries(queryClient: QueryClient) {
  return queryClient.invalidateQueries({ queryKey: adminQueryKeys.accounts })
}

export function useAccountsQuery(page = 1, limit = 20) {
  return useQuery(accountsQueryOptions(page, limit))
}

export function useAdventuresQuery(page = 1, limit = 20) {
  return useQuery(adventuresQueryOptions(page, limit))
}

export function useAssignAccountRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, roleCode }: { accountId: string; roleCode: string }) =>
      assignAccountRole(accountId, roleCode),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}

export function useRevokeAccountRoleMutation() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ accountId, roleCode }: { accountId: string; roleCode: string }) =>
      revokeAccountRole(accountId, roleCode),
    onSuccess: () => invalidateAccountQueries(queryClient),
  })
}
