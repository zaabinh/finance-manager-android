
import axiosClient from './axiosClient'

import { API_ENDPOINTS } from '../config/api'

import type { ApiResponse } from '../types/api'

import type {
  AdminUserListResponse,
  AdminUserDetail,
  AdminUserActivity,
  UserListParams,
} from '../types/user'

export const userApi = {
  async getUsers(
    params: UserListParams
  ): Promise<AdminUserListResponse> {
    const response = await axiosClient.get<
      ApiResponse<AdminUserListResponse>
    >(API_ENDPOINTS.ADMIN.USERS, {
      params,
    })

    return response.data.data
  },

  async getUserById(
    userId: string
  ): Promise<AdminUserDetail> {
    const response = await axiosClient.get<
      ApiResponse<AdminUserDetail>
    >(`${API_ENDPOINTS.ADMIN.USERS}/${encodeURIComponent(userId)}`)

    return response.data.data
  },


  async getRecentActivities(
    userId: string
  ): Promise<AdminUserActivity[]> {
    const response = await axiosClient.get<
      ApiResponse<AdminUserActivity[]>
    >(
      `${API_ENDPOINTS.ADMIN.USERS}/${encodeURIComponent(userId)}/activities`
    )

    return response.data.data
  },
}
