import { queryClient } from '../config/queryClient'
import { useEffect, useState } from 'react'
import type { ReactNode } from 'react'

import { AuthContext } from './AuthContext'
import { tokenStore } from './tokenStore'
import { authApi } from '../api/authApi'

import type {
  LoginRequest,
  UserProfile,
  ChangePasswordRequest,
} from '../types/auth'

interface AuthProviderProps {
  children: ReactNode
}

let restoreTask: Promise<UserProfile | null> | null = null

function restoreSession(): Promise<UserProfile | null> {
  if (restoreTask) {
    return restoreTask
  }

  restoreTask = (async () => {
    const refreshToken = tokenStore.getRefreshToken()

    if (!refreshToken) {
      return null
    }

    const version = tokenStore.getSessionVersion()

    try {
      const tokens = await authApi.refresh(refreshToken)

      const updated = tokenStore.updateTokens(
        version,
        tokens.accessToken,
        tokens.refreshToken
      )

      if (!updated) {
        return null
      }

      const profile = await authApi.getMe()

      if (version !== tokenStore.getSessionVersion()) {
        return null
      }

      if (
        profile.role !== 'ADMIN' ||
        profile.status !== 'ACTIVE'
      ) {
        await authApi
          .logout(tokenStore.getRefreshToken())
          .catch(() => undefined)

        throw new Error('Tài khoản không có quyền truy cập.')
      }

      return profile
    } catch {
      if (version === tokenStore.getSessionVersion()) {
        tokenStore.clearTokens()
      }

      return null
    }
  })().finally(() => {
    restoreTask = null
  })

  return restoreTask
}

export default function AuthProvider({
  children,
}: AuthProviderProps) {
  const [user, setUser] =
    useState<UserProfile | null>(null)

  const [isInitializing, setIsInitializing] =
    useState(true)

  useEffect(() => {
    let active = true

    const unsubscribe = tokenStore.subscribe(() => {
      queryClient.clear()
      setUser(null)
    })

    restoreSession().then((profile) => {
      if (active) {
        setUser(profile)
        setIsInitializing(false)
      }
    })

    return () => {
      active = false
      unsubscribe()
    }
  }, [])

  async function login(
    credentials: LoginRequest
  ): Promise<void> {
    const response = await authApi.login(credentials)

    tokenStore.setTokens(
      response.token.accessToken,
      response.token.refreshToken
    )

    const version = tokenStore.getSessionVersion()

    try {
      const profile = await authApi.getMe()

      if (version !== tokenStore.getSessionVersion()) {
        throw new Error('Phiên đăng nhập đã thay đổi.')
      }

      if (profile.role !== 'ADMIN') {
        throw new Error(
          'Tài khoản không có quyền truy cập hệ thống quản trị.'
        )
      }

      if (profile.status !== 'ACTIVE') {
        throw new Error(
          'Tài khoản hiện không hoạt động.'
        )
      }

      setUser(profile)
    } catch (error) {
      if (version === tokenStore.getSessionVersion()) {
        try {
          await authApi.logout(
            tokenStore.getRefreshToken()
          )
        } catch {
          // Tiếp tục kết thúc phiên trên trình duyệt.
        } finally {
          if (version === tokenStore.getSessionVersion()) {
            tokenStore.clearTokens()
            setUser(null)
          }
        }
      }

      throw error
    }
  }

  async function logout(): Promise<void> {
    const refreshToken = tokenStore.getRefreshToken()

    tokenStore.clearTokens()
    setUser(null)

    await authApi.logout(refreshToken)
  }

  async function changePassword(data: ChangePasswordRequest): Promise<void> {
  if (!user || user.role !== 'ADMIN' || user.status !== 'ACTIVE') {
    throw new Error('Phiên đăng nhập không hợp lệ.')
  }

  const version = tokenStore.getSessionVersion()
  const profile = user
  const tokens = await authApi.changePassword(data)

  if (version !== tokenStore.getSessionVersion()) {
    throw new Error('Phiên đăng nhập đã thay đổi. Vui lòng đăng nhập lại.')
  }

  tokenStore.setTokens(tokens.accessToken, tokens.refreshToken)
  setUser(profile)
}

  const isAuthenticated =
    user !== null &&
    user.role === 'ADMIN' &&
    user.status === 'ACTIVE'

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated,
        isInitializing,
        login,
        logout,
        changePassword,
}}
    >
      {children}
    </AuthContext.Provider>
  )
}
