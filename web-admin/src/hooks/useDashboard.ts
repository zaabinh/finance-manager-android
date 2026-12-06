
import {
  keepPreviousData,
  useQuery,
} from '@tanstack/react-query'

import { dashboardApi } from '../api/dashboardApi'
import { useAuth } from './useAuth'

import type { DashboardPeriod } from '../types/dashboard'

export function useDashboard(
  period: DashboardPeriod = '7d'
) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: [
      'admin',
      'dashboard',
      user?.id,
      period,
    ],

    queryFn: () => dashboardApi.getDashboard(period),

    enabled:
      isAuthenticated &&
      user?.role === 'ADMIN',

    placeholderData: keepPreviousData,

    staleTime: 30 * 1000,

    gcTime: 5 * 60 * 1000,

    retry: false,

    refetchOnWindowFocus: true,
  })
}
