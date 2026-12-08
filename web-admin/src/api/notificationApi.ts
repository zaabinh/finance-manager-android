
import axiosClient from './axiosClient'
import { API_ENDPOINTS } from '../config/api'
import type { ApiResponse } from '../types/api'
import type {
  AdminNotification, NotificationRequest, NotificationListResponse, NotificationParams,
} from '../types/notification'

const ENDPOINT = API_ENDPOINTS.ADMIN.NOTIFICATIONS

export const notificationApi = {
  async getNotifications(params: NotificationParams): Promise<NotificationListResponse> {
    const response = await axiosClient.get<ApiResponse<NotificationListResponse>>(ENDPOINT, { params })
    return response.data.data
  },

  async getNotification(id: string): Promise<AdminNotification> {
    const response = await axiosClient.get<ApiResponse<AdminNotification>>(`${ENDPOINT}/${id}`)
    return response.data.data
  },

  async sendNotification(
  data: NotificationRequest,
  idempotencyKey: string
): Promise<AdminNotification> {
  const response = await axiosClient.post<ApiResponse<AdminNotification>>(
    ENDPOINT,
    data,
    {
      headers: {
        'Idempotency-Key': idempotencyKey,
      },
    }
  )

  return response.data.data
},

  async deleteNotification(id: string): Promise<void> {
    await axiosClient.delete(`${ENDPOINT}/${id}`)
  },
}
