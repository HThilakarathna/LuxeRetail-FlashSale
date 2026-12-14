import { createContext, useCallback, useContext, useEffect, useState } from 'react'
import { registerUnauthorizedHandler } from '../api/client'
import {
  clearStoredSession,
  decodeJwtPayload,
  loadStoredSession,
  saveStoredSession
} from '../utils/auth'
import { useToast } from './ToastContext'

const AuthContext = createContext(null)

export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => loadStoredSession())
  const { notify } = useToast()

  const logout = useCallback(
    (reason) => {
      clearStoredSession()
      setUser(null)
      if (reason) {
        notify(reason, 'info')
      }
    },
    [notify]
  )

  const loginSession = useCallback((loginResponse) => {
    const payload = decodeJwtPayload(loginResponse.token)
    const session = {
      userId: loginResponse.userId,
      name: loginResponse.name,
      email: loginResponse.email,
      role: payload?.role || loginResponse.role || 'CUSTOMER',
      token: loginResponse.token,
      expMs: payload?.exp ? payload.exp * 1000 : Date.now() + 3600_000
    }
    saveStoredSession(session)
    setUser(session)
    return session
  }, [])

  const updateUserName = useCallback((name) => {
    setUser((prev) => {
      if (!prev) return prev
      const next = { ...prev, name }
      saveStoredSession(next)
      return next
    })
  }, [])

  useEffect(() => {
    registerUnauthorizedHandler(() => {
      setUser(null)
      notify('Your session has expired. Please sign in again.', 'error')
    })
  }, [notify])

  useEffect(() => {
    if (!user?.expMs) return undefined
    const remaining = Math.max(0, user.expMs - Date.now())
    const timer = window.setTimeout(() => {
      logout('Your session has expired. Please sign in again.')
    }, remaining)
    return () => window.clearTimeout(timer)
  }, [user?.expMs, logout])

  const isAdmin = user?.role === 'ADMIN'

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated: Boolean(user?.token),
        isAdmin,
        loginSession,
        updateUserName,
        logout
      }}
    >
      {children}
    </AuthContext.Provider>
  )
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used within AuthProvider')
  return ctx
}
