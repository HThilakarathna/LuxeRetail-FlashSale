import { useStore } from '../context/StoreContext'

export default function Footer() {
  const { status } = useStore()

  return (
    <footer className="site-footer">
      <div className="container footer-inner">
        <div>
          <div className="brand-logo" style={{ color: '#FAF8F5', fontSize: 18 }}>
            LUXE<span>RETAIL</span>
          </div>
          <p style={{ margin: '6px 0 0', fontSize: 13, color: '#B7B1A6' }}>
            Cloud-Native Global Flash Sale Inventory &amp; Order Management
          </p>
        </div>

        <div className="footer-meta">
          <span>Spring Boot Microservices</span>
          <span>AWS ECS Fargate &amp; RDS</span>
          <span>
            API Status:{' '}
            <strong style={{ color: status === 'Connected' ? '#4ade80' : '#f87171' }}>
              {status}
            </strong>
          </span>
        </div>
      </div>
    </footer>
  )
}
