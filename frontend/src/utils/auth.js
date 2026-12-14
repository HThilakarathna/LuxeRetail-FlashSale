const SESSION_KEY = 'luxeretail_session_v1'

export function decodeJwtPayload(token) {
  if (!token || typeof token !== 'string') return null
  const parts = token.split('.')
  if (parts.length !== 3) return null
  try {
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4)
    const json = atob(padded)
    return JSON.parse(json)
  } catch {
    return null
  }
}

export function isTokenExpired(token) {
  const payload = decodeJwtPayload(token)
  if (!payload || typeof payload.exp !== 'number') return true
  return Date.now() >= payload.exp * 1000
}

export function loadStoredSession() {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed?.token || isTokenExpired(parsed.token)) {
      sessionStorage.removeItem(SESSION_KEY)
      return null
    }
    const payload = decodeJwtPayload(parsed.token)
    return {
      ...parsed,
      role: payload?.role || parsed.role || 'CUSTOMER',
      expMs: payload?.exp ? payload.exp * 1000 : 0
    }
  } catch {
    sessionStorage.removeItem(SESSION_KEY)
    return null
  }
}

export function saveStoredSession(session) {
  try {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(session))
  } catch {
    // Ignore storage quota errors
  }
}

export function clearStoredSession() {
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch {
    // Ignore storage errors
  }
}
