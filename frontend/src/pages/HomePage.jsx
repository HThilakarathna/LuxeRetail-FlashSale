import { Link } from 'react-router-dom'
import { ArrowRight, RefreshCw, Shield, Truck, Zap } from 'lucide-react'
import CountdownTimer from '../components/CountdownTimer'
import ProductCard from '../components/ProductCard'
import { ProductGridSkeleton } from '../components/Skeletons'
import { useStore } from '../context/StoreContext'

export default function HomePage() {
  const { products, loading, primaryActiveOffer, now, refreshStore, getActiveOffer } = useStore()

  const flashProducts = products.filter((p) => Boolean(getActiveOffer(p.id))).slice(0, 4)
  const featured = flashProducts.length > 0 ? flashProducts : products.slice(0, 4)

  return (
    <div className="container main-content">
      <section className="hero-banner">
        <div>
          <span className="eyebrow">Exclusive 24-Hour Cloud Event</span>
          <h1 className="display-title">
            Precision Tech.
            <br />
            Flash Pricing.
          </h1>
          <p className="hero-sub">
            Discover curated audio, wearables, and studio hardware backed by distributed
            microservices, atomic stock reservation, and real-time flash discounts.
          </p>
          <div className="hero-cta-row">
            <Link to="/shop" className="btn btn-primary">
              Browse Catalogue <ArrowRight size={16} />
            </Link>
            <Link to="/flash-sales" className="btn">
              View Flash Deals
            </Link>
          </div>
        </div>

        <CountdownTimer
          endTime={primaryActiveOffer?.endTime}
          now={now}
          label={primaryActiveOffer?.saleName || 'Next Flash Drop'}
        />
      </section>

      <section className="feature-strip" aria-label="Platform highlights">
        <div className="feature-tile">
          <Zap size={20} color="var(--accent-gold-dark)" />
          <div>
            <h3>Real-Time Flash Pricing</h3>
            <p>Discounts verified directly by Flash Sale &amp; Order services.</p>
          </div>
        </div>
        <div className="feature-tile">
          <Shield size={20} color="var(--accent-gold-dark)" />
          <div>
            <h3>JWT &amp; RBAC Security</h3>
            <p>Protected checkout and role-based administrative controls.</p>
          </div>
        </div>
        <div className="feature-tile">
          <Truck size={20} color="var(--accent-gold-dark)" />
          <div>
            <h3>Atomic Stock Locking</h3>
            <p>Two-phase inventory reservation prevents overselling.</p>
          </div>
        </div>
        <div className="feature-tile">
          <RefreshCw size={20} color="var(--accent-gold-dark)" />
          <div>
            <h3>Resilient Architecture</h3>
            <p>Circuit-breaker protected microservice orchestration.</p>
          </div>
        </div>
      </section>

      <section aria-labelledby="featured-heading">
        <div className="section-head">
          <div>
            <span className="eyebrow">Curated Offers</span>
            <h2 id="featured-heading">Flash Sale Spotlight</h2>
          </div>
          <div style={{ display: 'flex', gap: 10 }}>
            <button type="button" className="btn btn-sm" onClick={() => refreshStore()}>
              <RefreshCw size={14} /> Refresh Stock
            </button>
            <Link to="/shop" className="btn btn-sm">
              All Products ({products.length})
            </Link>
          </div>
        </div>

        {loading ? (
          <ProductGridSkeleton count={4} />
        ) : featured.length === 0 ? (
          <div className="empty-state">
            <h3>No products available right now</h3>
            <p style={{ color: 'var(--text-secondary)' }}>
              Please verify the backend services are connected and try refreshing.
            </p>
            <button type="button" className="btn btn-primary" onClick={() => refreshStore()}>
              Retry Connection
            </button>
          </div>
        ) : (
          <div className="product-grid">
            {featured.map((product) => (
              <ProductCard key={product.id} product={product} />
            ))}
          </div>
        )}
      </section>
    </div>
  )
}
