
export type NotificationTargetType = 'ALL' | 'SPECIFIC'
export type NotificationTargetFilter = 'ANY' | NotificationTargetType
export type NotificationPeriod = 'ALL' | 'TODAY' | '7D' | '30D' | '3M'
export type NotificationStatus = 'SENT'

export interface AdminNotification {
  id: string
  senderId: string | null
  title: string
  body: string
  targetType: NotificationTargetType
  recipientCount: number
  sentAt: string
  status: NotificationStatus
}

export interface NotificationRequest {
  title: string
  body: string
  targetType: NotificationTargetType
  recipientIds: string[]
}

export interface NotificationListResponse {
  items: AdminNotification[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface NotificationParams {
  page: number
  size: number
  keyword: string
  targetType: NotificationTargetFilter
  period: NotificationPeriod
}
