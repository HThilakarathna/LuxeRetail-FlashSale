import { Link } from 'react-router-dom'

export default function NotFoundPage() {
  return (
    <div className="container main-content">
      <div className="empty-state">
        <span className="eyebrow">404 Error</span>
        <h1 style={{ margin: '8px 0 12px' }}>Page Not Found</h1>
        <p style={{ color: 'var(--text-secondary)' }}>
          The requested route does not exist on LuxeRetail.
        </p>
        <Link to="/" className="btn btn-primary">
          Return Home
        </Link>
      </div>
    </div>
  )
}
