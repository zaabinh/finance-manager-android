
export type UserRole = 'USER' | 'ADMIN'

export type UserStatus = 'ACTIVE' | 'LOCKED' | 'DISABLED'

export interface LoginRequest {
  usernameOrEmail: string
  password: string
  rememberMe?: boolean
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string | null
  tokenType: string
  expiresIn: number
}

export interface LoginResponse {
  onboardingCompleted: boolean
  token: TokenResponse
}

export interface RefreshTokenRequest {
  refreshToken: string
}

export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
}

export interface ForgotPasswordRequest {
  email: string
}

export interface ResetPasswordRequest {
  email: string
  otp: string
  newPassword: string
}

export interface UserProfile {
  id: string
  username: string
  email: string
  displayName: string
  role: UserRole
  status: UserStatus
  currencyCode: string
  timeZone: string
  weekStartsOn: number | null
  createdAt: string
  updatedAt: string
}

export interface AuthSession {
  user: UserProfile
  accessToken: string
  refreshToken: string | null
  expiresAt: number
}
