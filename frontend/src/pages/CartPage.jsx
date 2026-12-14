import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Trash2 } from 'lucide-react'
import { createOrder } from '../api/services'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'
import { useStore } from '../context/StoreContext'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage, formatCurrency, sanitizeImageUrl } from '../utils/format'

export default function CartPage() {
  const { products, stockMap, status, refreshStore, getActiveOffer, getEffectivePrice } = useStore()
  const { cart, totalCount, setItemQty, removeItem } = useCart()
  const { isAuthenticated } = useAuth()
  const { notify } = useToast()
  const navigate = useNavigate()
  const [busyId, setBusyId] = useState(null)
  const [busyAll, setBusyAll] = useState(false)

  const cartProducts = products.filter((p) => (cart[p.id] || 0) > 0)

  const summary = cartProducts.reduce(
    (acc, product) => {
      const qty = cart[product.id] || 0
      const original = Number(product.price) * qty
      const effective = getEffectivePrice(product) * qty
      return {
        original: acc.original + original,
        total: acc.total + effective
      }
    },
    { original: 0, total: 0 }
  )

  const placeSingleOrder = async (product) => {
    if (!isAuthenticated) {
      notify('Please sign in before placing an order.', 'info')
      navigate('/login', { state: { from: '/cart' } })
      return
    }
    const qty = cart[product.id] || 0
    if (qty <= 0) return
    setBusyId(product.id)
    try {
      const res = await createOrder(product.id, qty)
      removeItem(product.id)
      await refreshStore()
      notify(`Order confirmed for ${product.name}!`, 'success')
      navigate('/checkout/confirmation', {
        state: { orders: [{ ...res.data, productName: product.name }] }
      })
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
      await refreshStore()
    } finally {
      setBusyId(null)
    }
  }

  const checkoutAll = async () => {
    if (!isAuthenticated) {
      notify('Please sign in before checkout.', 'info')
      navigate('/login', { state: { from: '/cart' } })
      return
    }
    setBusyAll(true)
    const confirmed = []
    for (const product of cartProducts) {
      const qty = cart[product.id] || 0
      try {
        const res = await createOrder(product.id, qty)
        removeItem(product.id)
        confirmed.push({ ...res.data, productName: product.name })
      } catch (err) {
        notify(`${product.name}: ${extractErrorMessage(err)}`, 'error')
      }
    }
    await refreshStore()
    setBusyAll(false)
    if (confirmed.length > 0) {
      notify(`${confirmed.length} order(s) confirmed!`, 'success')
      navigate('/checkout/confirmation', { state: { orders: confirmed } })
    }
  }

  return (
    <div className="container main-content">
      <div className="section-head" style={{ marginTop: 0 }}>
        <div>
          <span className="eyebrow">Order Review</span>
          <h1>Shopping Cart ({totalCount})</h1>
        </div>
        <Link to="/shop" className="btn btn-sm">
          Continue Shopping
        </Link>
      </div>

      {cartProducts.length === 0 ? (
        <div className="empty-state">
          <h3>Your cart is empty</h3>
          <p style={{ color: 'var(--text-secondary)' }}>
            Explore our flash deals and add items to begin checkout.
          </p>
          <Link to="/shop" className="btn btn-primary">
            Explore Catalogue
          </Link>
        </div>
      ) : (
        <div className="cart-layout">
          <div>
            {cartProducts.map((product) => {
              const qty = cart[product.id] || 0
              const available = stockMap[product.id] ?? 0
              const offer = getActiveOffer(product.id)
              const unitPrice = getEffectivePrice(product)
              const overStock = qty > available

              return (
                <article className="cart-item" key={product.id}>
                  <div className="cart-item-info">
                    <img
                      src={sanitizeImageUrl(product.imageUrl, product.id)}
                      alt={product.name}
                      className="cart-thumb"
                    />
                    <div>
                      <Link to={`/products/${product.id}`}>
                        <h3 style={{ margin: '0 0 4px', fontSize: 16 }}>{product.name}</h3>
                      </Link>
                      <div className="price-row">
                        <strong>{formatCurrency(unitPrice)}</strong>
                        {offer && (
                          <span className="status-badge warn">-{offer.discountPercentage}%</span>
                        )}
                      </div>
                      <small style={{ color: overStock ? 'var(--status-danger)' : 'var(--text-muted)' }}>
                        {available === 0
                          ? 'Out of stock'
                          : `${available} units available`}
                      </small>
                    </div>
                  </div>

                  <div style={{ display: 'flex', flexWrap: 'wrap', alignItems: 'center', gap: 10 }}>
                    <div className="qty-control">
                      <button
                        type="button"
                        disabled={busyAll || busyId === product.id}
                        onClick={() => setItemQty(product.id, qty - 1, available)}
                        aria-label={`Decrease ${product.name} quantity`}
                      >
                        -
                      </button>
                      <span>{qty}</span>
                      <button
                        type="button"
                        disabled={busyAll || busyId === product.id || qty >= Math.min(available, 20)}
                        onClick={() => setItemQty(product.id, qty + 1, available)}
                        aria-label={`Increase ${product.name} quantity`}
                      >
                        +
                      </button>
                    </div>

                    <button
                      type="button"
                      className="btn btn-sm btn-primary"
                      disabled={busyAll || busyId === product.id || status !== 'Connected' || overStock || available === 0}
                      onClick={() => placeSingleOrder(product)}
                    >
                      {busyId === product.id ? 'Ordering...' : 'Checkout Item'}
                    </button>

                    <button
                      type="button"
                      className="btn btn-sm btn-danger"
                      disabled={busyAll || busyId === product.id}
                      onClick={() => removeItem(product.id)}
                      aria-label={`Remove ${product.name}`}
                    >
                      <Trash2 size={15} />
                    </button>
                  </div>
                </article>
              )
            })}
          </div>

          <aside className="surface-card">
            <h2 style={{ marginTop: 0, fontSize: 22 }}>Order Summary</h2>
            <div style={{ display: 'grid', gap: 10, fontSize: 14, marginBottom: 20 }}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <span style={{ color: 'var(--text-secondary)' }}>Retail Subtotal</span>
                <span>{formatCurrency(summary.original)}</span>
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--status-success)' }}>
                <span>Flash Sale Savings</span>
                <span>-{formatCurrency(Math.max(0, summary.original - summary.total))}</span>
              </div>
              <hr style={{ border: 0, borderTop: '1px solid var(--border-light)', width: '100%' }} />
              <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 18, fontWeight: 700 }}>
                <span>Estimated Total</span>
                <span>{formatCurrency(summary.total)}</span>
              </div>
            </div>

            <button
              type="button"
              className="btn btn-primary btn-full"
              disabled={busyAll || status !== 'Connected' || cartProducts.some((p) => (cart[p.id] || 0) > (stockMap[p.id] ?? 0))}
              onClick={checkoutAll}
            >
              {busyAll ? 'Processing Checkout...' : 'Place Order for All Items'}
            </button>
            <p style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 0 }}>
              Final prices and stock are verified atomically by Order &amp; Inventory services.
            </p>
          </aside>
        </div>
      )}
    </div>
  )
}
