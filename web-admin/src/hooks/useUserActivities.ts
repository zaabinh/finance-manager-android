
import { useQuery } from '@tanstack/react-query'

import { userApi } from '../api/userApi'
import { useAuth } from './useAuth'

export function useUserActivities(userId: string) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: [
      'admin',
      'users',
      user?.id,
      'activities',
      userId,
    ],

    queryFn: () =>
      userApi.getRecentActivities(userId),

    enabled:
      isAuthenticated &&
      user?.role === 'ADMIN' &&
      Boolean(userId),

    staleTime: 30 * 1000,

    gcTime: 5 * 60 * 1000,

    retry: false,

    refetchOnWindowFocus: true,
  })
}
