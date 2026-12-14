import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import { fetchFlashSales, fetchInventoryMap, fetchProducts } from '../api/services'

const StoreContext = createContext(null)

export function StoreProvider({ children }) {
  const [products, setProducts] = useState([])
  const [stockMap, setStockMap] = useState({})
  const [offers, setOffers] = useState([])
  const [loading, setLoading] = useState(true)
  const [status, setStatus] = useState('Connecting')
  const [now, setNow] = useState(() => Date.now())

  const refreshStore = useCallback(async (signal) => {
    try {
      const [prodRes, invRes, saleRes] = await Promise.all([
        fetchProducts(signal),
        fetchInventoryMap(signal),
        fetchFlashSales(signal)
      ])
      setProducts(Array.isArray(prodRes.data) ? prodRes.data : [])
      setStockMap(invRes.data && typeof invRes.data === 'object' ? invRes.data : {})
      setOffers(Array.isArray(saleRes.data) ? saleRes.data : [])
      setStatus('Connected')
    } catch (err) {
      if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
        setStatus('Unavailable')
      }
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    const initial = window.setTimeout(() => refreshStore(controller.signal), 0)

    const poll = window.setInterval(() => {
      if (document.visibilityState === 'visible') {
        refreshStore()
      }
    }, 20000)

    return () => {
      window.clearTimeout(initial)
      controller.abort()
      window.clearInterval(poll)
    }
  }, [refreshStore])

  useEffect(() => {
    const tick = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(tick)
  }, [])

  const getActiveOffer = useCallback(
    (productId) =>
      offers
        .filter(
          (o) =>
            o.productId === productId &&
            o.status === 'ACTIVE' &&
            new Date(o.endTime).getTime() > now
        )
        .sort((a, b) => b.discountPercentage - a.discountPercentage)[0] || null,
    [offers, now]
  )

  const getEffectivePrice = useCallback(
    (product) => {
      const offer = getActiveOffer(product.id)
      const discount = offer?.discountPercentage || 0
      return Math.round(Number(product.price) * (100 - discount)) / 100
    },
    [getActiveOffer]
  )

  const primaryActiveOffer = useMemo(
    () =>
      offers.find(
        (o) => o.status === 'ACTIVE' && new Date(o.endTime).getTime() > now
      ) || null,
    [offers, now]
  )

  return (
    <StoreContext.Provider
      value={{
        products,
        stockMap,
        offers,
        loading,
        status,
        now,
        primaryActiveOffer,
        refreshStore,
        getActiveOffer,
        getEffectivePrice
      }}
    >
      {children}
    </StoreContext.Provider>
  )
}

// eslint-disable-next-line react-refresh/only-export-components
export function useStore() {
  const ctx = useContext(StoreContext)
  if (!ctx) throw new Error('useStore must be used within StoreProvider')
  return ctx
}
