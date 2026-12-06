
export const API_CONFIG = {
  BASE_URL: '/api/v1',
  TIMEOUT: 15000,
} as const

export const API_ENDPOINTS = {
  AUTH: {
    LOGIN: '/auth/login',
    REFRESH: '/auth/refresh',
    LOGOUT: '/auth/logout',
    CHANGE_PASSWORD: '/auth/change-password',
    FORGOT_PASSWORD: '/auth/forgot-password',
    RESET_PASSWORD: '/auth/reset-password',
  },

  ADMIN: {
  DASHBOARD: '/admin/dashboard',
  USERS: '/admin/users',
  DEFAULT_CATEGORIES: '/admin/default-categories',
  NOTIFICATIONS: '/admin/notifications',
},

  USERS: {
    ME: '/users/me',
  },
} as const
