import axios from 'axios'
import { clearStoredSession, loadStoredSession } from '../utils/auth'

const baseURL = import.meta.env.VITE_API_BASE_URL || '/api'

export const apiClient = axios.create({
  baseURL,
  timeout: 12000,
  headers: {
    Accept: 'application/json'
  }
})

let onUnauthorizedCallback = null

export function registerUnauthorizedHandler(handler) {
  onUnauthorizedCallback = handler
}

apiClient.interceptors.request.use((config) => {
  const session = loadStoredSession()
  if (session?.token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${session.token}`
  }
  return config
})

apiClient.interceptors.response.use(
  (response) => response,
  (error) => {
    if (error?.response?.status === 401) {
      const requestUrl = error?.config?.url || ''
      const isAuthEndpoint = requestUrl.includes('/users/login') || requestUrl.includes('/users/register')
      if (!isAuthEndpoint) {
        clearStoredSession()
        if (onUnauthorizedCallback) {
          onUnauthorizedCallback()
        }
      }
    }
    return Promise.reject(error)
  }
)
