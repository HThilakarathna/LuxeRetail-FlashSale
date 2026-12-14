import { createContext, useCallback, useContext, useMemo, useState } from 'react'

const CartContext = createContext(null)
const CART_KEY = 'luxeretail_cart_v1'

function loadCart() {
  try {
    const raw = localStorage.getItem(CART_KEY)
    return raw ? JSON.parse(raw) : {}
  } catch {
    return {}
  }
}

export function CartProvider({ children }) {
  const [cart, setCart] = useState(loadCart)

  const persist = (next) => {
    try {
      localStorage.setItem(CART_KEY, JSON.stringify(next))
    } catch {
      // ignore storage errors
    }
    return next
  }

  const addItem = useCallback((productId, maxStock, qty = 1) => {
    setCart((prev) => {
      const current = prev[productId] || 0
      const limit = Math.min(maxStock ?? 0, 20)
      const nextQty = Math.min(current + qty, limit)
      if (nextQty <= 0) return prev
      return persist({ ...prev, [productId]: nextQty })
    })
  }, [])

  const setItemQty = useCallback((productId, qty, maxStock) => {
    setCart((prev) => {
      const limit = Math.min(maxStock ?? 0, 20)
      if (qty <= 0) {
        const copy = { ...prev }
        delete copy[productId]
        return persist(copy)
      }
      return persist({ ...prev, [productId]: Math.min(qty, limit) })
    })
  }, [])

  const removeItem = useCallback((productId) => {
    setCart((prev) => {
      const copy = { ...prev }
      delete copy[productId]
      return persist(copy)
    })
  }, [])

  const clearCart = useCallback(() => {
    setCart(persist({}))
  }, [])

  const totalCount = useMemo(
    () => Object.values(cart).reduce((sum, q) => sum + Number(q || 0), 0),
    [cart]
  )

  return (
    <CartContext.Provider
      value={{ cart, totalCount, addItem, setItemQty, removeItem, clearCart }}
    >
      {children}
    </CartContext.Provider>
  )
}

// eslint-disable-next-line react-refresh/only-export-components
export function useCart() {
  const ctx = useContext(CartContext)
  if (!ctx) throw new Error('useCart must be used within CartProvider')
  return ctx
}
