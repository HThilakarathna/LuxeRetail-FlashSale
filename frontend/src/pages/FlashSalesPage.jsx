import CountdownTimer from '../components/CountdownTimer'
import ProductCard from '../components/ProductCard'
import { ProductGridSkeleton } from '../components/Skeletons'
import { useStore } from '../context/StoreContext'

export default function FlashSalesPage() {
  const { products, offers, loading, now, primaryActiveOffer, getActiveOffer } = useStore()

  const activeProducts = products.filter((p) => Boolean(getActiveOffer(p.id)))

  return (
    <div className="container main-content">
      <section className="hero-banner" style={{ marginBottom: 36 }}>
        <div>
          <span className="eyebrow">Limited Time Offers</span>
          <h1 className="display-title">Live Flash Sales</h1>
          <p className="hero-sub">
            All flash sale discounts are computed and enforced server-side by{' '}
            <code>flash-sale-service</code> and <code>order-service</code> during checkout.
          </p>
        </div>
        <CountdownTimer
          endTime={primaryActiveOffer?.endTime}
          now={now}
          label={primaryActiveOffer?.saleName || 'Active Campaign'}
        />
      </section>

      {loading ? (
        <ProductGridSkeleton count={4} />
      ) : activeProducts.length === 0 ? (
        <div className="empty-state">
          <h3>No active flash sales right now</h3>
          <p style={{ color: 'var(--text-secondary)' }}>
            Total configured campaigns: {offers.length}. Check back soon or create a campaign in the Admin Console.
          </p>
        </div>
      ) : (
        <div className="product-grid">
          {activeProducts.map((product) => (
            <ProductCard key={product.id} product={product} />
          ))}
        </div>
      )}
    </div>
  )
}
