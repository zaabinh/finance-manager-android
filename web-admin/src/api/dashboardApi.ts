
import axiosClient from './axiosClient'

import { API_ENDPOINTS } from '../config/api'

import type { ApiResponse } from '../types/api'
import type {
  DashboardData,
  DashboardPeriod,
} from '../types/dashboard'

export const dashboardApi = {
  async getDashboard(
    period: DashboardPeriod = '7d'
  ): Promise<DashboardData> {
    const response = await axiosClient.get<
      ApiResponse<DashboardData>
    >(API_ENDPOINTS.ADMIN.DASHBOARD, {
      params: {
        period,
      },
    })

    return response.data.data
  },
}
