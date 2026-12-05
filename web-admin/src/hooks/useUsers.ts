
import { useQuery } from '@tanstack/react-query'

import { userApi } from '../api/userApi'
import { useAuth } from './useAuth'

import type { UserListParams } from '../types/user'

export function useUsers(params: UserListParams) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: [
      'admin',
      'users',
      user?.id,
      params,
    ],

    queryFn: () => userApi.getUsers(params),

    enabled:
      isAuthenticated &&
      user?.role === 'ADMIN',

    staleTime: 30 * 1000,

    gcTime: 5 * 60 * 1000,

    retry: false,

    refetchOnWindowFocus: true,
  })
}
