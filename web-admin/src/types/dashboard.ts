
import type { UserStatus } from './auth'

export type DashboardPeriod = '7d' | '30d' | '3m' | '1y'


export interface GrowthMetric {
  current: number
  previous: number
  percentage: number | null
}

export interface MonthlyGrowth {
  users: GrowthMetric
  transactions: GrowthMetric
  wallets: GrowthMetric
  categories: GrowthMetric
}

export interface DashboardStatistics {
  totalUsers: number
  totalTransactions: number
  totalWallets: number
  totalCategories: number
}

export interface TransactionChartData {
  date: string
  count: number
}

export interface OcrStatistics {
  available: boolean
  total: number | null
  successful: number | null
  failed: number | null
}

export interface RecentUser {
  id: string
  username: string
  displayName: string | null
  email: string
  status: UserStatus
  createdAt: string
}


export interface DashboardData {
  statistics: DashboardStatistics
  monthlyGrowth: MonthlyGrowth
  transactions: TransactionChartData[]
  ocr: OcrStatistics
  recentUsers: RecentUser[]
  updatedAt: string
}
