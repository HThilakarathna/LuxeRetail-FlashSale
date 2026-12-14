import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { ArrowLeft, ShoppingBag } from 'lucide-react'
import { fetchProductById, fetchProductStock } from '../api/services'
import ProductCard from '../components/ProductCard'
import { useCart } from '../context/CartContext'
import { useStore } from '../context/StoreContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, sanitizeImageUrl } from '../utils/format'

export default function ProductDetailPage() {
  const { id } = useParams()
  const numericId = Number(id)
  const { products, stockMap, getActiveOffer, getEffectivePrice, status } = useStore()
  const { cart, addItem } = useCart()
  const { notify } = useToast()

  const [product, setProduct] = useState(() => products.find((p) => p.id === numericId) || null)
  const [liveStock, setLiveStock] = useState(() => stockMap[numericId])
  const [qty, setQty] = useState(1)
  const [loading, setLoading] = useState(!product)
  const [notFound, setNotFound] = useState(false)

  useEffect(() => {
    const controller = new AbortController()

    Promise.all([
      fetchProductById(numericId, controller.signal).catch((err) => ({ __error: err })),
      fetchProductStock(numericId, controller.signal).catch(() => null)
    ])
      .then(([prodRes, stockRes]) => {
        if (stockRes?.data?.availableStock !== undefined) {
          setLiveStock(stockRes.data.availableStock)
        }
        if (prodRes?.__error) {
          const err = prodRes.__error
          if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED' && err?.response?.status === 404) {
            setNotFound(true)
          }
          return
        }
        setNotFound(false)
        setProduct(prodRes.data)
      })
      .finally(() => setLoading(false))

    return () => controller.abort()
  }, [numericId])

  const resolvedProduct = product || products.find((p) => p.id === numericId) || null

  if (loading && !resolvedProduct) {
    return (
      <div className="container main-content">
        <div className="detail-grid">
          <div className="skeleton" style={{ height: 380 }} />
          <div className="skeleton" style={{ height: 320 }} />
        </div>
      </div>
    )
  }

  if (!resolvedProduct && notFound) {
    return (
      <div className="container main-content">
        <div className="empty-state">
          <h2>Product not found</h2>
          <p style={{ color: 'var(--text-secondary)' }}>
            The requested product could not be located in the catalogue.
          </p>
          <Link to="/shop" className="btn btn-primary">
            Back to Catalogue
          </Link>
        </div>
      </div>
    )
  }

  const activeProduct = resolvedProduct
  if (!activeProduct) {
    return null
  }

  const available = liveStock ?? stockMap[activeProduct.id] ?? 0
  const inCart = cart[activeProduct.id] || 0
  const remainingAddable = Math.max(0, Math.min(available, 20) - inCart)
  const offer = getActiveOffer(activeProduct.id)
  const effectivePrice = getEffectivePrice(activeProduct)
  const related = products.filter((p) => p.id !== activeProduct.id).slice(0, 4)

  const handleAdd = () => {
    const chosen = Math.min(qty, remainingAddable)
    if (chosen <= 0) return
    addItem(activeProduct.id, available, chosen)
    notify(`Added ${chosen} × ${activeProduct.name} to cart.`, 'success')
  }

  return (
    <div className="container main-content">
      <Link to="/shop" className="btn btn-sm" style={{ marginBottom: 24 }}>
        <ArrowLeft size={15} /> Back to Catalogue
      </Link>

      <div className="detail-grid">
        <div className="detail-media">
          <img
            src={sanitizeImageUrl(activeProduct.imageUrl, activeProduct.id)}
            alt={activeProduct.name}
          />
        </div>

        <div className="surface-card">
          <span className="eyebrow">{activeProduct.category || 'Premium Electronics'}</span>
          <h1 className="display-title" style={{ fontSize: 'clamp(30px, 4vw, 44px)' }}>
            {activeProduct.name}
          </h1>

          <div className="price-row" style={{ marginBottom: 16 }}>
            <span className="price-current" style={{ fontSize: 28 }}>
              {formatCurrency(effectivePrice)}
            </span>
            {offer && (
              <>
                <span className="price-original" style={{ fontSize: 16 }}>
                  {formatCurrency(activeProduct.price)}
                </span>
                <span className="status-badge warn">Save {offer.discountPercentage}%</span>
              </>
            )}
          </div>

          <p style={{ color: 'var(--text-secondary)', marginBottom: 20 }}>
            {activeProduct.description || 'Engineered for reliability, backed by real-time microservice stock control.'}
          </p>

          <div style={{ marginBottom: 20 }}>
            <span className={`stock-pill ${available === 0 ? 'out' : available <= 15 ? 'low' : 'in'}`}>
              {available === 0
                ? 'Out of stock'
                : `${available} units available (${inCart} currently in your cart)`}
            </span>
          </div>

          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, alignItems: 'center' }}>
            <div className="qty-control" aria-label="Quantity selector">
              <button
                type="button"
                onClick={() => setQty((q) => Math.max(1, q - 1))}
                disabled={qty <= 1 || remainingAddable === 0}
                aria-label="Decrease quantity"
              >
                -
              </button>
              <span>{qty}</span>
              <button
                type="button"
                onClick={() => setQty((q) => Math.min(remainingAddable || 1, q + 1))}
                disabled={qty >= remainingAddable}
                aria-label="Increase quantity"
              >
                +
              </button>
            </div>

            <button
              type="button"
              className="btn btn-primary"
              style={{ flex: 1 }}
              disabled={status !== 'Connected' || remainingAddable === 0}
              onClick={handleAdd}
            >
              <ShoppingBag size={17} />
              {available === 0
                ? 'Out of Stock'
                : remainingAddable === 0
                  ? 'Order Limit Reached in Cart'
                  : `Add to Cart — ${formatCurrency(effectivePrice * qty)}`}
            </button>
          </div>
        </div>
      </div>

      {related.length > 0 && (
        <section>
          <div className="section-head">
            <div>
              <span className="eyebrow">Explore More</span>
              <h2>Related Products</h2>
            </div>
          </div>
          <div className="product-grid">
            {related.map((item) => (
              <ProductCard key={item.id} product={item} />
            ))}
          </div>
        </section>
      )}
    </div>
  )
}
