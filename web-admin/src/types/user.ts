
import type { UserStatus } from './auth'

export type UserStatusFilter = 'ALL' | UserStatus

export interface AdminUser {
  id: string
  username: string
  displayName: string | null
  email: string
  createdAt: string
  status: UserStatus
  totalTransactions: number
  totalWallets: number
}

export interface AdminUserListResponse {
  items: AdminUser[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface UserListParams {
  page: number
  size: number
  keyword: string
  status: UserStatusFilter
}

export interface AdminUserDetail extends AdminUser {
  emailVerified: boolean
  onboardingCompleted: boolean
  updatedAt: string
  totalCategories: number
}

export type UserActivityType =
  | 'TRANSACTION_CREATED'
  | 'WALLET_CREATED'
  | 'CATEGORY_CREATED'
  | 'LOGIN_SESSION'

export interface AdminUserActivity {
  activityType: UserActivityType
  activityAt: string
}