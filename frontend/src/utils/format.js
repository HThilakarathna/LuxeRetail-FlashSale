export const formatCurrency = (value) =>
  'Rs. ' +
  Number(value || 0).toLocaleString('en-LK', {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2
  })

export const formatDateTime = (iso) => {
  if (!iso) return '—'
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return '—'
  return date.toLocaleString('en-LK', {
    dateStyle: 'medium',
    timeStyle: 'short'
  })
}

export const getCountdownParts = (endTimeIso, nowMs = Date.now()) => {
  const target = new Date(endTimeIso).getTime()
  const totalSec = Number.isNaN(target)
    ? 0
    : Math.max(0, Math.floor((target - nowMs) / 1000))

  const hours = Math.floor(totalSec / 3600)
  const minutes = Math.floor((totalSec % 3600) / 60)
  const seconds = totalSec % 60

  return {
    totalSec,
    hours: String(hours).padStart(2, '0'),
    minutes: String(minutes).padStart(2, '0'),
    seconds: String(seconds).padStart(2, '0')
  }
}

export const sanitizeImageUrl = (url, id) => {
  if (typeof url === 'string' && (url.startsWith('/') || url.startsWith('https://'))) {
    return url
  }
  const fallbackMap = {
    1: '/products/headphones.svg',
    2: '/products/smartwatch.svg',
    3: '/products/speaker.svg',
    4: '/products/earbuds.svg',
    5: '/products/keyboard.svg',
    6: '/products/display.svg',
    7: '/products/powerbank.svg',
    8: '/products/microphone.svg'
  }
  return fallbackMap[id] || '/products/headphones.svg'
}

export const extractErrorMessage = (error, fallback = 'Request failed. Please try again.') => {
  const status = error?.response?.status
  const serverMsg = error?.response?.data?.message

  if (status === 401) return serverMsg || 'Invalid credentials or expired session.'
  if (status === 403) return 'You do not have permission to perform this action.'
  if (status === 404) return serverMsg || 'Requested resource was not found.'
  if (status === 409) return serverMsg || 'Conflict with existing data or available stock.'
  if (status === 400 && serverMsg) return serverMsg
  if (status === 503) return 'Service temporarily unavailable. Please verify order history before retrying.'
  return fallback
}
