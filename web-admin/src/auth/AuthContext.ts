
import { createContext } from 'react'
import type {
  LoginRequest,
  UserProfile,
  ChangePasswordRequest,
} from '../types/auth'

export interface AuthContextValue {
  user: UserProfile | null
  isAuthenticated: boolean
  isInitializing: boolean
  login: (credentials: LoginRequest) => Promise<void>
  logout: () => Promise<void>
  changePassword: (data: ChangePasswordRequest) => Promise<void>
}

export const AuthContext =
  createContext<AuthContextValue | undefined>(undefined)
