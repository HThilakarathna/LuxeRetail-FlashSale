import { Link } from 'react-router-dom'
import { ShoppingCart } from 'lucide-react'
import { useCart } from '../context/CartContext'
import { useStore } from '../context/StoreContext'
import { useToast } from '../context/ToastContext'
import { formatCurrency, sanitizeImageUrl } from '../utils/format'

export default function ProductCard({ product }) {
  const { stockMap, status, getActiveOffer, getEffectivePrice } = useStore()
  const { cart, addItem } = useCart()
  const { notify } = useToast()

  const available = stockMap[product.id] ?? 0
  const inCart = cart[product.id] || 0
  const offer = getActiveOffer(product.id)
  const effectivePrice = getEffectivePrice(product)
  const canAdd = status === 'Connected' && available > inCart && inCart < 20

  const stockClass = available === 0 ? 'out' : available <= 15 ? 'low' : 'in'
  const stockLabel =
    available === 0
      ? 'Out of stock'
      : available <= 15
        ? `Only ${available} left`
        : `${available} units available`

  const handleAdd = () => {
    addItem(product.id, available, 1)
    notify(`Added ${product.name} to cart.`, 'success')
  }

  return (
    <article className="product-card">
      <Link to={`/products/${product.id}`} className="product-media">
        <img
          src={sanitizeImageUrl(product.imageUrl, product.id)}
          alt={product.name}
          loading="lazy"
        />
        {offer && <span className="badge-discount">{offer.discountPercentage}% OFF</span>}
        {available > 0 && available <= 15 && (
          <span className="badge-low-stock">Low Stock</span>
        )}
      </Link>

      <div className="product-body">
        <span className="product-category">{product.category || 'Electronics'}</span>
        <Link to={`/products/${product.id}`}>
          <h3 className="product-title">{product.name}</h3>
        </Link>

        <div className="price-row">
          <span className="price-current">{formatCurrency(effectivePrice)}</span>
          {offer && <span className="price-original">{formatCurrency(product.price)}</span>}
        </div>

        <div>
          <span className={`stock-pill ${stockClass}`}>{stockLabel}</span>
        </div>

        <div className="product-footer">
          <button
            type="button"
            className="btn btn-primary btn-full"
            disabled={!canAdd}
            onClick={handleAdd}
          >
            <ShoppingCart size={16} />
            {available === 0
              ? 'Sold Out'
              : inCart >= available
                ? 'Max Stock in Cart'
                : 'Add to Cart'}
          </button>
        </div>
      </div>
    </article>
  )
}
