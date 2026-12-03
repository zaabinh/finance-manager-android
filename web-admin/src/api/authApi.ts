
import axiosClient, { publicClient } from './axiosClient'
import { API_ENDPOINTS } from '../config/api'

import type { ApiResponse } from '../types/api'

import type {
  LoginRequest,
  LoginResponse,
  TokenResponse,
  RefreshTokenRequest,
  UserProfile,
  ChangePasswordRequest,
} from '../types/auth'

export const authApi = {
  async login(
    credentials: LoginRequest
  ): Promise<LoginResponse> {
    const response = await publicClient.post<
      ApiResponse<LoginResponse>
    >(
      API_ENDPOINTS.AUTH.LOGIN,
      credentials
    )

    return response.data.data
  },

  async getMe(): Promise<UserProfile> {
    const response = await axiosClient.get<
      ApiResponse<UserProfile>
    >(
      API_ENDPOINTS.USERS.ME
    )

    return response.data.data
  },

  async changePassword(data: ChangePasswordRequest): Promise<TokenResponse> {
  const response = await axiosClient.post<ApiResponse<TokenResponse>>(
    API_ENDPOINTS.AUTH.CHANGE_PASSWORD,
    data
  )
  return response.data.data
},

  async refresh(
    refreshToken: string | null
  ): Promise<TokenResponse> {
    const body: RefreshTokenRequest | undefined =
      refreshToken ? { refreshToken } : undefined

    const response = await publicClient.post<
      ApiResponse<TokenResponse>
    >(
      API_ENDPOINTS.AUTH.REFRESH,
      body
    )

    return response.data.data
  },

  async logout(
    refreshToken: string | null
  ): Promise<void> {
    const body: RefreshTokenRequest | undefined =
      refreshToken ? { refreshToken } : undefined

    await publicClient.post(
      API_ENDPOINTS.AUTH.LOGOUT,
      body
    )
  },
}
