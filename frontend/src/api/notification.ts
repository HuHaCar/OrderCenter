import http, { unwrap } from './http'
import type { PageResult } from '@/types/order'
import type {
  NotificationDetail,
  NotificationQuery,
  NotificationSummary,
} from '@/types/notification'

export function getNotifications(
  params: NotificationQuery,
): Promise<PageResult<NotificationSummary>> {
  return unwrap<PageResult<NotificationSummary>>(
    http.get('/notifications', { params }),
  )
}

export function getUnreadCount(): Promise<{ unreadCount: number }> {
  return unwrap<{ unreadCount: number }>(
    http.get('/notifications/unread-count'),
  )
}

export function getNotificationDetail(id: number): Promise<NotificationDetail> {
  return unwrap<NotificationDetail>(http.get(`/notifications/${id}`))
}

export function markNotificationRead(id: number): Promise<NotificationDetail> {
  return unwrap<NotificationDetail>(http.post(`/notifications/${id}/read`))
}
