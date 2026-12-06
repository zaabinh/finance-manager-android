
const REFRESH_TOKEN_KEY = 'dong_admin_refresh_token'

let accessToken: string | null = null

let refreshToken: string | null =
  sessionStorage.getItem(REFRESH_TOKEN_KEY)

let sessionVersion = 0

const listeners = new Set<() => void>()

function persistRefreshToken(token: string | null): void {
  if (token) {
    sessionStorage.setItem(REFRESH_TOKEN_KEY, token)
  } else {
    sessionStorage.removeItem(REFRESH_TOKEN_KEY)
  }
}

export const tokenStore = {
  getAccessToken(): string | null {
    return accessToken
  },

  getRefreshToken(): string | null {
    return refreshToken
  },

  getSessionVersion(): number {
    return sessionVersion
  },

  setTokens(
    newAccessToken: string,
    newRefreshToken: string | null
  ): void {
    sessionVersion++

    accessToken = newAccessToken
    refreshToken = newRefreshToken

    persistRefreshToken(refreshToken)
  },

  updateTokens(
    version: number,
    newAccessToken: string,
    newRefreshToken: string | null
  ): boolean {
    if (version !== sessionVersion) {
      return false
    }

    accessToken = newAccessToken
    refreshToken = newRefreshToken

    persistRefreshToken(refreshToken)

    return true
  },

  clearTokens(): void {
    sessionVersion++

    accessToken = null
    refreshToken = null

    persistRefreshToken(null)

    listeners.forEach((listener) => listener())
  },

  subscribe(listener: () => void): () => void {
    listeners.add(listener)

    return () => {
      listeners.delete(listener)
    }
  },
}
