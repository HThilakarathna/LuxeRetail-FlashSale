export function ProductGridSkeleton({ count = 4 }) {
  return (
    <div className="product-grid" aria-busy="true" aria-label="Loading products">
      {Array.from({ length: count }).map((_, idx) => (
        <div key={idx} className="product-card" style={{ padding: 16, gap: 12 }}>
          <div className="skeleton" style={{ height: 170, width: '100%' }} />
          <div className="skeleton" style={{ height: 14, width: '40%' }} />
          <div className="skeleton" style={{ height: 22, width: '80%' }} />
          <div className="skeleton" style={{ height: 20, width: '55%' }} />
          <div className="skeleton" style={{ height: 40, width: '100%' }} />
        </div>
      ))}
    </div>
  )
}

export function PageLoader() {
  return (
    <div className="container main-content">
      <div className="skeleton" style={{ height: 240, width: '100%', marginBottom: 24 }} />
      <ProductGridSkeleton count={4} />
    </div>
  )
}
