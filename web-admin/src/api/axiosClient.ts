
import axios from 'axios'
import type { InternalAxiosRequestConfig } from 'axios'

import { API_CONFIG, API_ENDPOINTS } from '../config/api'
import { tokenStore } from '../auth/tokenStore'

import type { ApiResponse } from '../types/api'
import type { TokenResponse } from '../types/auth'

interface RetryRequestConfig
  extends InternalAxiosRequestConfig {
  _retry?: boolean
  _sessionVersion?: number
  _accessToken?: string | null
}

const clientConfig = {
  baseURL: API_CONFIG.BASE_URL,
  timeout: API_CONFIG.TIMEOUT,
  headers: {
    'Content-Type': 'application/json',
    Accept: 'application/json',
  },
  withCredentials: true,
}

export const publicClient = axios.create(clientConfig)

const axiosClient = axios.create(clientConfig)

let refreshTask: {
  version: number
  promise: Promise<void>
} | null = null

function refreshAccessToken(
  version: number
): Promise<void> {
  if (refreshTask?.version === version) {
    return refreshTask.promise
  }

  const promise: Promise<void> = (async () => {
    try {
      const refreshToken = tokenStore.getRefreshToken()

      if (!refreshToken) {
        throw new Error('Phiên đăng nhập đã hết hạn.')
      }

      const response = await publicClient.post<
        ApiResponse<TokenResponse>
      >(
        API_ENDPOINTS.AUTH.REFRESH,
        { refreshToken }
      )

      const tokens = response.data.data

      const updated = tokenStore.updateTokens(
        version,
        tokens.accessToken,
        tokens.refreshToken
      )

      if (!updated) {
        throw new Error('Phiên đăng nhập đã thay đổi.')
      }
    } catch (error) {
      if (tokenStore.getSessionVersion() === version) {
        tokenStore.clearTokens()
      }

      throw error
    }
  })().finally(() => {
    if (refreshTask?.promise === promise) {
      refreshTask = null
    }
  })

  refreshTask = { version, promise }

  return promise
}

axiosClient.interceptors.request.use((request) => {
  const config = request as RetryRequestConfig
  const version = tokenStore.getSessionVersion()

  if (
    config._sessionVersion !== undefined &&
    config._sessionVersion !== version
  ) {
    throw new Error('Phiên đăng nhập đã thay đổi.')
  }

  const accessToken = tokenStore.getAccessToken()

  config._sessionVersion = version
  config._accessToken = accessToken

  if (accessToken) {
    config.headers.set(
      'Authorization',
      `Bearer ${accessToken}`
    )
  } else {
    config.headers.delete('Authorization')
  }

  return config
})

axiosClient.interceptors.response.use(
  (response) => response,

  async (error: unknown) => {
    if (!axios.isAxiosError(error)) {
      throw error
    }

    const config = error.config as
      | RetryRequestConfig
      | undefined

    if (
      error.response?.status !== 401 ||
      !config ||
      config._retry ||
      !config._accessToken ||
      config._sessionVersion !== tokenStore.getSessionVersion()
    ) {
      throw error
    }

    config._retry = true

    const version = tokenStore.getSessionVersion()

    if (
      config._accessToken === tokenStore.getAccessToken()
    ) {
      await refreshAccessToken(version)
    }

    if (
      version !== tokenStore.getSessionVersion() ||
      !tokenStore.getAccessToken()
    ) {
      throw new Error('Phiên đăng nhập đã hết hạn.')
    }

    return axiosClient(config)
  }
)

export default axiosClient
