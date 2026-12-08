
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { notificationApi } from '../api/notificationApi'
import { useAuth } from './useAuth'
import type { NotificationParams, NotificationRequest } from '../types/notification'

export function useNotifications(params: NotificationParams) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: ['admin', 'notifications', user?.id, 'list', params],
    queryFn: () => notificationApi.getNotifications(params),
    enabled: isAuthenticated && user?.role === 'ADMIN',
    staleTime: 30 * 1000,
    gcTime: 5 * 60 * 1000,
    retry: false,
    refetchOnWindowFocus: true,
  })
}

export function useNotificationDetails(id: string | null) {
  const { user, isAuthenticated } = useAuth()

  return useQuery({
    queryKey: ['admin', 'notifications', user?.id, 'detail', id],
    queryFn: () => notificationApi.getNotification(id!),
    enabled: isAuthenticated && user?.role === 'ADMIN' && !!id,
    staleTime: 30 * 1000,
    gcTime: 5 * 60 * 1000,
    retry: false,
  })
}

export function useNotificationMutations() {
  const queryClient = useQueryClient()
  const { user } = useAuth()

  const invalidateNotifications = () => queryClient.invalidateQueries({
    queryKey: ['admin', 'notifications', user?.id],
  })

  const sendNotification = useMutation({
  mutationFn: ({
    data,
    idempotencyKey,
  }: {
    data: NotificationRequest
    idempotencyKey: string
  }) => notificationApi.sendNotification(data, idempotencyKey),
  onSuccess: invalidateNotifications,
  retry: false,
})

  const deleteNotification = useMutation({
    mutationFn: (id: string) => notificationApi.deleteNotification(id),
    onSuccess: invalidateNotifications,
    retry: false,
  })

  return { sendNotification, deleteNotification }
}
