import { Link, useLocation } from 'react-router-dom'
import { CheckCircle2 } from 'lucide-react'
import { formatCurrency } from '../utils/format'

export default function OrderConfirmationPage() {
  const location = useLocation()
  const orders = location.state?.orders || []

  return (
    <div className="container main-content">
      <div className="surface-card" style={{ maxWidth: 680, margin: '0 auto' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginBottom: 12 }}>
          <CheckCircle2 size={32} color="var(--status-success)" />
          <div>
            <span className="eyebrow">Checkout Complete</span>
            <h1 style={{ margin: 0, fontSize: 28 }}>Order Confirmation</h1>
          </div>
        </div>

        {orders.length === 0 ? (
          <p style={{ color: 'var(--text-secondary)' }}>
            Your order was processed. View your full history in My Orders.
          </p>
        ) : (
          <div style={{ display: 'grid', gap: 12, margin: '20px 0' }}>
            {orders.map((order) => (
              <div
                key={order.orderId}
                style={{
                  border: '1px solid var(--border-light)',
                  borderRadius: 'var(--radius-sm)',
                  padding: 16,
                  display: 'flex',
                  justifyContent: 'space-between',
                  flexWrap: 'wrap',
                  gap: 12
                }}
              >
                <div>
                  <small style={{ color: 'var(--text-muted)' }}>Order #{order.orderId}</small>
                  <h3 style={{ margin: '4px 0' }}>
                    {order.productName || `Product #${order.productId}`}
                  </h3>
                  <span style={{ fontSize: 13, color: 'var(--text-secondary)' }}>
                    Quantity: {order.quantity} × {formatCurrency(order.unitPrice)}
                    {order.discountPercentage > 0 && ` (${order.discountPercentage}% OFF)`}
                  </span>
                </div>
                <div style={{ textAlign: 'right' }}>
                  <strong style={{ fontSize: 18 }}>{formatCurrency(order.totalAmount)}</strong>
                  <div>
                    <span className="status-badge success">{order.status}</span>
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}

        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
          <Link to="/orders" className="btn btn-primary">
            View My Orders
          </Link>
          <Link to="/shop" className="btn">
            Continue Shopping
          </Link>
        </div>
      </div>
    </div>
  )
}
