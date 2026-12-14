import { useMemo, useState } from 'react'
import { RefreshCw, Search } from 'lucide-react'
import ProductCard from '../components/ProductCard'
import { ProductGridSkeleton } from '../components/Skeletons'
import { useStore } from '../context/StoreContext'

export default function CataloguePage() {
  const { products, stockMap, loading, refreshStore, getActiveOffer, getEffectivePrice } = useStore()
  const [query, setQuery] = useState('')
  const [category, setCategory] = useState('ALL')
  const [onlyDeals, setOnlyDeals] = useState(false)
  const [inStockOnly, setInStockOnly] = useState(false)
  const [sortBy, setSortBy] = useState('featured')

  const categories = useMemo(() => {
    const set = new Set(products.map((p) => p.category || 'Electronics'))
    return ['ALL', ...Array.from(set).sort()]
  }, [products])

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase()
    const list = products.filter((p) => {
      if (needle && !p.name.toLowerCase().includes(needle) && !(p.description || '').toLowerCase().includes(needle)) {
        return false
      }
      if (category !== 'ALL' && (p.category || 'Electronics') !== category) {
        return false
      }
      if (onlyDeals && !getActiveOffer(p.id)) {
        return false
      }
      if (inStockOnly && (stockMap[p.id] ?? 0) <= 0) {
        return false
      }
      return true
    })

    if (sortBy === 'price-asc') {
      return [...list].sort((a, b) => getEffectivePrice(a) - getEffectivePrice(b))
    }
    if (sortBy === 'price-desc') {
      return [...list].sort((a, b) => getEffectivePrice(b) - getEffectivePrice(a))
    }
    if (sortBy === 'discount') {
      return [...list].sort(
        (a, b) =>
          (getActiveOffer(b.id)?.discountPercentage || 0) -
          (getActiveOffer(a.id)?.discountPercentage || 0)
      )
    }
    return list
  }, [products, query, category, onlyDeals, inStockOnly, sortBy, stockMap, getActiveOffer, getEffectivePrice])

  return (
    <div className="container main-content">
      <div className="section-head" style={{ marginTop: 0 }}>
        <div>
          <span className="eyebrow">Full Collection</span>
          <h1>Product Catalogue</h1>
        </div>
        <button type="button" className="btn btn-sm" onClick={() => refreshStore()}>
          <RefreshCw size={14} /> Refresh Stock
        </button>
      </div>

      <div className="toolbar" role="search" aria-label="Filter products">
        <div className="search-box">
          <Search size={16} />
          <input
            type="search"
            className="field"
            placeholder="Search products by name or specification..."
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            aria-label="Search products"
          />
        </div>

        <select
          className="select-field"
          style={{ width: 'auto', minWidth: 160 }}
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          aria-label="Filter by category"
        >
          {categories.map((cat) => (
            <option key={cat} value={cat}>
              {cat === 'ALL' ? 'All Categories' : cat}
            </option>
          ))}
        </select>

        <select
          className="select-field"
          style={{ width: 'auto', minWidth: 170 }}
          value={sortBy}
          onChange={(e) => setSortBy(e.target.value)}
          aria-label="Sort products"
        >
          <option value="featured">Sort: Featured</option>
          <option value="price-asc">Price: Low to High</option>
          <option value="price-desc">Price: High to Low</option>
          <option value="discount">Highest Discount</option>
        </select>

        <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 14 }}>
          <input
            type="checkbox"
            checked={onlyDeals}
            onChange={(e) => setOnlyDeals(e.target.checked)}
          />
          Flash Deals Only
        </label>

        <label style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 14 }}>
          <input
            type="checkbox"
            checked={inStockOnly}
            onChange={(e) => setInStockOnly(e.target.checked)}
          />
          In Stock
        </label>
      </div>

      {loading ? (
        <ProductGridSkeleton count={8} />
      ) : filtered.length === 0 ? (
        <div className="empty-state">
          <h3>No matching products found</h3>
          <p style={{ color: 'var(--text-secondary)' }}>
            Try adjusting your search query or clearing active filters.
          </p>
          <button
            type="button"
            className="btn"
            onClick={() => {
              setQuery('')
              setCategory('ALL')
              setOnlyDeals(false)
              setInStockOnly(false)
              setSortBy('featured')
            }}
          >
            Reset Filters
          </button>
        </div>
      ) : (
        <div className="product-grid">
          {filtered.map((product) => (
            <ProductCard key={product.id} product={product} />
          ))}
        </div>
      )}
    </div>
  )
}
