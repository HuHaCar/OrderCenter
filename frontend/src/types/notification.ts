export type NotificationTab = 'all' | 'unread' | 'read'

export interface NotificationSummary {
  id: number
  title: string
  read: boolean
  createdAt: string
}

export interface NotificationDetail {
  id: number
  title: string
  content: string
  read: boolean
  createdAt: string
}

export interface NotificationQuery {
  tab: NotificationTab
  page: number
  size: number
}
