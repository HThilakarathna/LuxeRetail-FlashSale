import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { fetchOrders } from '../api/services'
import { useStore } from '../context/StoreContext'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage, formatCurrency, formatDateTime } from '../utils/format'

export default function OrdersPage() {
  const [orders, setOrders] = useState([])
  const [loading, setLoading] = useState(true)
  const [selected, setSelected] = useState(null)
  const { products } = useStore()
  const { notify } = useToast()

  useEffect(() => {
    const controller = new AbortController()
    fetchOrders(controller.signal)
      .then((res) => setOrders(Array.isArray(res.data) ? res.data : []))
      .catch((err) => {
        if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
          notify(extractErrorMessage(err), 'error')
        }
      })
      .finally(() => setLoading(false))

    return () => controller.abort()
  }, [notify])

  const productName = (id) => products.find((p) => p.id === id)?.name || `Product #${id}`

  return (
    <div className="container main-content">
      <div className="section-head" style={{ marginTop: 0 }}>
        <div>
          <span className="eyebrow">Account Activity</span>
          <h1>My Orders</h1>
        </div>
        <Link to="/shop" className="btn btn-sm">
          Shop Catalogue
        </Link>
      </div>

      {loading ? (
        <div className="skeleton" style={{ height: 220, width: '100%' }} />
      ) : orders.length === 0 ? (
        <div className="empty-state">
          <h3>No orders placed yet</h3>
          <p style={{ color: 'var(--text-secondary)' }}>
            Once you complete a checkout, your confirmed orders will appear here.
          </p>
          <Link to="/shop" className="btn btn-primary">
            Start Shopping
          </Link>
        </div>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Order ID</th>
                <th>Product</th>
                <th>Qty</th>
                <th>Discount</th>
                <th>Total</th>
                <th>Status</th>
                <th>Placed</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {orders.map((order) => (
                <tr key={order.orderId}>
                  <td>
                    <code style={{ fontSize: 12 }}>{String(order.orderId).slice(0, 8)}...</code>
                  </td>
                  <td>{productName(order.productId)}</td>
                  <td>{order.quantity}</td>
                  <td>{order.discountPercentage ? `${order.discountPercentage}%` : '—'}</td>
                  <td>
                    <strong>{formatCurrency(order.totalAmount)}</strong>
                  </td>
                  <td>
                    <span
                      className={`status-badge ${
                        order.status === 'CONFIRMED' || order.status === 'DELIVERED'
                          ? 'success'
                          : order.status === 'CANCELLED'
                            ? 'danger'
                            : 'warn'
                      }`}
                    >
                      {order.status}
                    </span>
                  </td>
                  <td>{formatDateTime(order.createdAt)}</td>
                  <td>
                    <button
                      type="button"
                      className="btn btn-sm"
                      onClick={() => setSelected(order)}
                    >
                      Inspect
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {selected && (
        <div className="modal-backdrop" role="dialog" aria-modal="true" onClick={() => setSelected(null)}>
          <div className="modal-box" onClick={(e) => e.stopPropagation()}>
            <h3 style={{ marginTop: 0 }}>Order Details</h3>
            <div style={{ display: 'grid', gap: 8, fontSize: 14, marginBottom: 20 }}>
              <div><strong>Order ID:</strong> <code>{selected.orderId}</code></div>
              <div><strong>Product:</strong> {productName(selected.productId)}</div>
              <div><strong>Quantity:</strong> {selected.quantity}</div>
              <div><strong>Original Price:</strong> {formatCurrency(selected.originalPrice)}</div>
              <div><strong>Discount:</strong> {selected.discountPercentage || 0}%</div>
              <div><strong>Unit Price:</strong> {formatCurrency(selected.unitPrice)}</div>
              <div><strong>Total Paid:</strong> {formatCurrency(selected.totalAmount)}</div>
              <div><strong>Status:</strong> {selected.status}</div>
              <div><strong>Created:</strong> {formatDateTime(selected.createdAt)}</div>
            </div>
            <button type="button" className="btn btn-primary btn-full" onClick={() => setSelected(null)}>
              Close
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
