import { useCallback, useEffect, useMemo, useState } from 'react'
import { AlertTriangle, RefreshCw, Shield } from 'lucide-react'
import {
  adminCreateFlashSaleOffer,
  adminCreateProduct,
  adminDeleteFlashSaleOffer,
  adminDeleteProduct,
  adminFetchAllOrders,
  adminFetchAllUsers,
  adminFetchInventoryDetails,
  adminUpdateOrderStatus,
  adminUpdateProduct,
  adminUpdateStock,
  adminUpdateUserRole
} from '../api/services'
import ConfirmDialog from '../components/ConfirmDialog'
import { useAuth } from '../context/AuthContext'
import { useStore } from '../context/StoreContext'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage, formatCurrency, formatDateTime } from '../utils/format'

const TABS = [
  { id: 'overview', label: 'Overview' },
  { id: 'products', label: 'Products' },
  { id: 'inventory', label: 'Inventory' },
  { id: 'orders', label: 'Orders' },
  { id: 'flash-sales', label: 'Flash Sales' },
  { id: 'users', label: 'Users' }
]

const ORDER_STATUSES = ['PENDING', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED']
const PAGE_SIZE = 8

export default function AdminDashboardPage() {
  const { user } = useAuth()
  const { products, stockMap, offers, refreshStore } = useStore()
  const { notify } = useToast()

  const [tab, setTab] = useState('overview')
  const [orders, setOrders] = useState([])
  const [users, setUsers] = useState([])
  const [inventoryDetails, setInventoryDetails] = useState({ items: [], recentReservations: [] })
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)

  const [search, setSearch] = useState('')
  const [page, setPage] = useState(1)
  const [confirmState, setConfirmState] = useState({ open: false })

  // Product Form
  const [editingProductId, setEditingProductId] = useState(null)
  const [productForm, setProductForm] = useState({
    name: '',
    price: '',
    category: 'Audio',
    description: '',
    imageUrl: '/products/headphones.svg'
  })

  // Stock Drafts
  const [stockDrafts, setStockDrafts] = useState({})

  // Flash Sale Form
  const [saleForm, setSaleForm] = useState({
    saleId: '1',
    saleName: 'LuxeRetail Global Flash Sale',
    productId: '',
    originalPrice: '',
    discountPercentage: '15',
    durationHours: '24'
  })

  const loadAdminData = useCallback(async (signal) => {
    try {
      const [ordRes, usrRes, invRes] = await Promise.all([
        adminFetchAllOrders(signal),
        adminFetchAllUsers(signal),
        adminFetchInventoryDetails(signal)
      ])
      setOrders(Array.isArray(ordRes.data) ? ordRes.data : [])
      setUsers(Array.isArray(usrRes.data) ? usrRes.data : [])
      setInventoryDetails(invRes.data || { items: [], recentReservations: [] })
    } catch (err) {
      if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED') {
        notify(extractErrorMessage(err), 'error')
      }
    } finally {
      setLoading(false)
    }
  }, [notify])

  useEffect(() => {
    const controller = new AbortController()
    const timer = window.setTimeout(() => loadAdminData(controller.signal), 0)
    return () => {
      window.clearTimeout(timer)
      controller.abort()
    }
  }, [loadAdminData])

  const lowStockProducts = useMemo(
    () => products.filter((p) => (stockMap[p.id] ?? 0) < 15),
    [products, stockMap]
  )

  const totalRevenue = useMemo(
    () =>
      orders
        .filter((o) => o.status !== 'CANCELLED')
        .reduce((sum, o) => sum + Number(o.totalAmount || 0), 0),
    [orders]
  )

  const activeOffersCount = useMemo(
    () => offers.filter((o) => o.status === 'ACTIVE').length,
    [offers]
  )

  const refreshAll = async () => {
    await Promise.all([refreshStore(), loadAdminData()])
    notify('Admin data refreshed.', 'info')
  }

  // Product Handlers
  const handleProductSubmit = async (e) => {
    e.preventDefault()
    setBusy(true)
    try {
      const payload = {
        name: productForm.name.trim(),
        price: Number(productForm.price),
        category: productForm.category.trim(),
        description: productForm.description.trim(),
        imageUrl: productForm.imageUrl.trim()
      }
      if (editingProductId) {
        await adminUpdateProduct(editingProductId, payload)
        notify('Product updated.', 'success')
      } else {
        const created = await adminCreateProduct(payload)
        await adminUpdateStock(created.data.id, 25)
        notify('Product created with 25 initial units.', 'success')
      }
      setEditingProductId(null)
      setProductForm({
        name: '',
        price: '',
        category: 'Audio',
        description: '',
        imageUrl: '/products/headphones.svg'
      })
      await refreshStore()
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  const requestDeleteProduct = (product) => {
    setConfirmState({
      open: true,
      title: 'Delete Product',
      message: `Are you sure you want to delete "${product.name}"? This cannot be undone.`,
      confirmLabel: 'Delete Product',
      onConfirm: async () => {
        setBusy(true)
        try {
          await adminDeleteProduct(product.id)
          notify('Product deleted.', 'success')
          await refreshStore()
        } catch (err) {
          notify(extractErrorMessage(err), 'error')
        } finally {
          setBusy(false)
          setConfirmState({ open: false })
        }
      }
    })
  }

  // Inventory Handler
  const handleSaveStock = async (productId) => {
    const val = Number(stockDrafts[productId] ?? stockMap[productId] ?? 0)
    setBusy(true)
    try {
      await adminUpdateStock(productId, val)
      notify(`Updated stock for Product #${productId} to ${val}.`, 'success')
      await Promise.all([refreshStore(), loadAdminData()])
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  // Order Status Handler
  const handleOrderStatus = async (orderId, status) => {
    setBusy(true)
    try {
      await adminUpdateOrderStatus(orderId, status)
      setOrders((prev) => prev.map((o) => (o.orderId === orderId ? { ...o, status } : o)))
      notify(`Order status updated to ${status}.`, 'success')
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  // Flash Sale Handlers
  const handleCreateSale = async (e) => {
    e.preventDefault()
    const targetProduct = products.find((p) => p.id === Number(saleForm.productId))
    const origPrice = saleForm.originalPrice || targetProduct?.price
    if (!origPrice) {
      notify('Select a product or enter original price.', 'error')
      return
    }
    setBusy(true)
    try {
      await adminCreateFlashSaleOffer({
        saleId: saleForm.saleId ? Number(saleForm.saleId) : null,
        saleName: saleForm.saleName.trim(),
        productId: Number(saleForm.productId),
        originalPrice: Number(origPrice),
        discountPercentage: Number(saleForm.discountPercentage),
        durationHours: Number(saleForm.durationHours)
      })
      notify('Flash sale offer saved.', 'success')
      await refreshStore()
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  const requestDeleteSale = (offer) => {
    setConfirmState({
      open: true,
      title: 'Remove Flash Sale Offer',
      message: `Remove ${offer.discountPercentage}% discount on Product #${offer.productId}?`,
      confirmLabel: 'Remove Offer',
      onConfirm: async () => {
        setBusy(true)
        try {
          await adminDeleteFlashSaleOffer(offer.saleId, offer.productId)
          notify('Flash sale offer removed.', 'success')
          await refreshStore()
        } catch (err) {
          notify(extractErrorMessage(err), 'error')
        } finally {
          setBusy(false)
          setConfirmState({ open: false })
        }
      }
    })
  }

  // User Role Handler
  const requestRoleChange = (targetUser, nextRole) => {
    setConfirmState({
      open: true,
      title: 'Change User Role',
      message: `Change role for ${targetUser.email} from ${targetUser.role} to ${nextRole}?`,
      confirmLabel: `Set ${nextRole}`,
      danger: nextRole !== 'ADMIN',
      onConfirm: async () => {
        setBusy(true)
        try {
          await adminUpdateUserRole(targetUser.userId, nextRole)
          setUsers((prev) =>
            prev.map((u) => (u.userId === targetUser.userId ? { ...u, role: nextRole } : u))
          )
          notify(`Updated role for ${targetUser.email}.`, 'success')
        } catch (err) {
          notify(extractErrorMessage(err), 'error')
        } finally {
          setBusy(false)
          setConfirmState({ open: false })
        }
      }
    })
  }

  const paginate = (items) => {
    const start = (page - 1) * PAGE_SIZE
    return items.slice(start, start + PAGE_SIZE)
  }

  const filteredOrders = orders.filter(
    (o) =>
      !search.trim() ||
      String(o.orderId).toLowerCase().includes(search.toLowerCase()) ||
      String(o.status).toLowerCase().includes(search.toLowerCase())
  )

  const filteredUsers = users.filter(
    (u) =>
      !search.trim() ||
      u.name.toLowerCase().includes(search.toLowerCase()) ||
      u.email.toLowerCase().includes(search.toLowerCase())
  )

  return (
    <div className="container main-content">
      <div className="section-head" style={{ marginTop: 0 }}>
        <div>
          <span className="eyebrow">
            <Shield size={12} style={{ verticalAlign: 'middle' }} /> Role-Based Administration
          </span>
          <h1>Admin Console</h1>
        </div>
        <button type="button" className="btn btn-sm" onClick={refreshAll} disabled={loading || busy}>
          <RefreshCw size={14} /> Refresh Data
        </button>
      </div>

      <div className="tab-bar" role="tablist" aria-label="Admin sections">
        {TABS.map((t) => (
          <button
            key={t.id}
            type="button"
            role="tab"
            aria-selected={tab === t.id}
            className={`btn btn-sm ${tab === t.id ? 'btn-primary' : ''}`}
            onClick={() => {
              setTab(t.id)
              setPage(1)
            }}
          >
            {t.label}
          </button>
        ))}
      </div>

      {tab === 'overview' && (
        <>
          <div className="kpi-grid">
            <div className="kpi-card">
              <small>Total Revenue (Live)</small>
              <strong>{formatCurrency(totalRevenue)}</strong>
            </div>
            <div className="kpi-card">
              <small>Total Orders</small>
              <strong>{orders.length}</strong>
            </div>
            <div className="kpi-card">
              <small>Active Flash Deals</small>
              <strong>{activeOffersCount}</strong>
            </div>
            <div className="kpi-card">
              <small>Registered Users</small>
              <strong>{users.length}</strong>
            </div>
          </div>

          <div className="surface-card" style={{ marginBottom: 24 }}>
            <h2 style={{ marginTop: 0, display: 'flex', alignItems: 'center', gap: 8, fontSize: 20 }}>
              <AlertTriangle size={20} color="var(--status-warning)" />
              Low-Stock Alerts (&lt; 15 units)
            </h2>
            {lowStockProducts.length === 0 ? (
              <p style={{ color: 'var(--status-success)', marginBottom: 0 }}>
                All products currently have healthy stock levels.
              </p>
            ) : (
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10 }}>
                {lowStockProducts.map((p) => (
                  <span key={p.id} className="status-badge warn">
                    {p.name}: {stockMap[p.id] ?? 0} left
                  </span>
                ))}
              </div>
            )}
          </div>
        </>
      )}

      {tab === 'products' && (
        <div style={{ display: 'grid', gap: 24 }}>
          <form onSubmit={handleProductSubmit} className="surface-card form-grid">
            <h2 style={{ margin: 0, fontSize: 20 }}>
              {editingProductId ? `Edit Product #${editingProductId}` : 'Add New Product'}
            </h2>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 12 }}>
              <input
                className="field"
                placeholder="Product name"
                required
                value={productForm.name}
                onChange={(e) => setProductForm({ ...productForm, name: e.target.value })}
              />
              <input
                className="field"
                type="number"
                step="0.01"
                min="1"
                placeholder="Price (Rs.)"
                required
                value={productForm.price}
                onChange={(e) => setProductForm({ ...productForm, price: e.target.value })}
              />
              <input
                className="field"
                placeholder="Category"
                required
                value={productForm.category}
                onChange={(e) => setProductForm({ ...productForm, category: e.target.value })}
              />
              <input
                className="field"
                placeholder="Image URL (/products/... or https://...)"
                value={productForm.imageUrl}
                onChange={(e) => setProductForm({ ...productForm, imageUrl: e.target.value })}
              />
            </div>
            <textarea
              className="textarea-field"
              rows={2}
              placeholder="Product description"
              value={productForm.description}
              onChange={(e) => setProductForm({ ...productForm, description: e.target.value })}
            />
            <div style={{ display: 'flex', gap: 10 }}>
              <button type="submit" className="btn btn-primary" disabled={busy}>
                {editingProductId ? 'Update Product' : 'Create Product'}
              </button>
              {editingProductId && (
                <button
                  type="button"
                  className="btn"
                  onClick={() => {
                    setEditingProductId(null)
                    setProductForm({
                      name: '',
                      price: '',
                      category: 'Audio',
                      description: '',
                      imageUrl: '/products/headphones.svg'
                    })
                  }}
                >
                  Cancel Edit
                </button>
              )}
            </div>
          </form>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Name</th>
                  <th>Category</th>
                  <th>Price</th>
                  <th>Stock</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {products.map((p) => (
                  <tr key={p.id}>
                    <td>#{p.id}</td>
                    <td>{p.name}</td>
                    <td>{p.category}</td>
                    <td>{formatCurrency(p.price)}</td>
                    <td>{stockMap[p.id] ?? 0}</td>
                    <td style={{ display: 'flex', gap: 8 }}>
                      <button
                        type="button"
                        className="btn btn-sm"
                        onClick={() => {
                          setEditingProductId(p.id)
                          setProductForm({
                            name: p.name,
                            price: String(p.price),
                            category: p.category || 'Audio',
                            description: p.description || '',
                            imageUrl: p.imageUrl || ''
                          })
                        }}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="btn btn-sm btn-danger"
                        onClick={() => requestDeleteProduct(p)}
                      >
                        Delete
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === 'inventory' && (
        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Product</th>
                <th>Available Stock</th>
                <th>Reserved</th>
                <th>Confirmed</th>
                <th>Update Stock</th>
              </tr>
            </thead>
            <tbody>
              {products.map((p) => {
                const detail = inventoryDetails.items?.find((i) => i.productId === p.id)
                const currentVal = stockDrafts[p.id] ?? String(stockMap[p.id] ?? 0)
                return (
                  <tr key={p.id}>
                    <td>
                      <strong>{p.name}</strong>
                    </td>
                    <td>
                      <span className={`stock-pill ${(stockMap[p.id] ?? 0) < 15 ? 'low' : 'in'}`}>
                        {stockMap[p.id] ?? 0}
                      </span>
                    </td>
                    <td>{detail?.reservedUnits ?? 0}</td>
                    <td>{detail?.confirmedUnits ?? 0}</td>
                    <td style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                      <input
                        type="number"
                        min="0"
                        max="100000"
                        className="field"
                        style={{ width: 110 }}
                        value={currentVal}
                        onChange={(e) =>
                          setStockDrafts((prev) => ({ ...prev, [p.id]: e.target.value }))
                        }
                        aria-label={`Stock for ${p.name}`}
                      />
                      <button
                        type="button"
                        className="btn btn-sm btn-primary"
                        disabled={busy}
                        onClick={() => handleSaveStock(p.id)}
                      >
                        Save
                      </button>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}

      {tab === 'orders' && (
        <div>
          <div className="toolbar">
            <input
              type="search"
              className="field"
              placeholder="Filter orders by ID or status..."
              value={search}
              onChange={(e) => {
                setSearch(e.target.value)
                setPage(1)
              }}
            />
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Order ID</th>
                  <th>Product</th>
                  <th>Qty</th>
                  <th>Total</th>
                  <th>Created</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {paginate(filteredOrders).map((o) => (
                  <tr key={o.orderId}>
                    <td>
                      <code>{String(o.orderId).slice(0, 8)}...</code>
                    </td>
                    <td>Product #{o.productId}</td>
                    <td>{o.quantity}</td>
                    <td>{formatCurrency(o.totalAmount)}</td>
                    <td>{formatDateTime(o.createdAt)}</td>
                    <td>
                      <select
                        className="select-field"
                        style={{ width: 'auto' }}
                        value={o.status}
                        disabled={busy}
                        onChange={(e) => handleOrderStatus(o.orderId, e.target.value)}
                        aria-label={`Status for order ${o.orderId}`}
                      >
                        {ORDER_STATUSES.map((st) => (
                          <option key={st} value={st}>
                            {st}
                          </option>
                        ))}
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {filteredOrders.length > PAGE_SIZE && (
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, marginTop: 12 }}>
              <button type="button" className="btn btn-sm" disabled={page <= 1} onClick={() => setPage((p) => p - 1)}>
                Prev
              </button>
              <span style={{ alignSelf: 'center', fontSize: 13 }}>Page {page}</span>
              <button
                type="button"
                className="btn btn-sm"
                disabled={page * PAGE_SIZE >= filteredOrders.length}
                onClick={() => setPage((p) => p + 1)}
              >
                Next
              </button>
            </div>
          )}
        </div>
      )}

      {tab === 'flash-sales' && (
        <div style={{ display: 'grid', gap: 24 }}>
          <form onSubmit={handleCreateSale} className="surface-card form-grid">
            <h2 style={{ margin: 0, fontSize: 20 }}>Create or Update Flash Sale Offer</h2>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 12 }}>
              <input
                className="field"
                placeholder="Campaign ID (e.g. 1)"
                value={saleForm.saleId}
                onChange={(e) => setSaleForm({ ...saleForm, saleId: e.target.value })}
              />
              <input
                className="field"
                placeholder="Campaign Name"
                required
                value={saleForm.saleName}
                onChange={(e) => setSaleForm({ ...saleForm, saleName: e.target.value })}
              />
              <select
                className="select-field"
                required
                value={saleForm.productId}
                onChange={(e) => {
                  const chosen = products.find((p) => p.id === Number(e.target.value))
                  setSaleForm({
                    ...saleForm,
                    productId: e.target.value,
                    originalPrice: chosen ? String(chosen.price) : ''
                  })
                }}
              >
                <option value="">Select Product</option>
                {products.map((p) => (
                  <option key={p.id} value={p.id}>
                    #{p.id} — {p.name}
                  </option>
                ))}
              </select>
              <input
                className="field"
                type="number"
                min="1"
                max="90"
                placeholder="Discount %"
                required
                value={saleForm.discountPercentage}
                onChange={(e) => setSaleForm({ ...saleForm, discountPercentage: e.target.value })}
              />
              <input
                className="field"
                type="number"
                min="1"
                max="720"
                placeholder="Duration (hours)"
                required
                value={saleForm.durationHours}
                onChange={(e) => setSaleForm({ ...saleForm, durationHours: e.target.value })}
              />
            </div>
            <div>
              <button type="submit" className="btn btn-primary" disabled={busy}>
                Save Flash Sale Offer
              </button>
            </div>
          </form>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Sale</th>
                  <th>Product</th>
                  <th>Discount</th>
                  <th>Sale Price</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {offers.map((offer) => (
                  <tr key={`${offer.saleId}-${offer.productId}`}>
                    <td>{offer.saleName}</td>
                    <td>Product #{offer.productId}</td>
                    <td>{offer.discountPercentage}%</td>
                    <td>{formatCurrency(offer.salePrice)}</td>
                    <td>
                      <span className={`status-badge ${offer.status === 'ACTIVE' ? 'success' : 'neutral'}`}>
                        {offer.status}
                      </span>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="btn btn-sm btn-danger"
                        onClick={() => requestDeleteSale(offer)}
                      >
                        Remove
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {tab === 'users' && (
        <div>
          <div className="toolbar">
            <input
              type="search"
              className="field"
              placeholder="Search users by name or email..."
              value={search}
              onChange={(e) => {
                setSearch(e.target.value)
                setPage(1)
              }}
            />
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Email</th>
                  <th>Role</th>
                  <th>Joined</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {paginate(filteredUsers).map((u) => (
                  <tr key={u.userId}>
                    <td>{u.name}</td>
                    <td>{u.email}</td>
                    <td>
                      <span className={`status-badge ${u.role === 'ADMIN' ? 'warn' : 'neutral'}`}>
                        {u.role}
                      </span>
                    </td>
                    <td>{formatDateTime(u.createdAt)}</td>
                    <td>
                      {u.userId === user?.userId ? (
                        <small style={{ color: 'var(--text-muted)' }}>Current Admin</small>
                      ) : (
                        <button
                          type="button"
                          className="btn btn-sm"
                          onClick={() =>
                            requestRoleChange(u, u.role === 'ADMIN' ? 'CUSTOMER' : 'ADMIN')
                          }
                        >
                          Make {u.role === 'ADMIN' ? 'CUSTOMER' : 'ADMIN'}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      <ConfirmDialog
        open={confirmState.open}
        title={confirmState.title}
        message={confirmState.message}
        confirmLabel={confirmState.confirmLabel}
        danger={confirmState.danger ?? true}
        busy={busy}
        onConfirm={confirmState.onConfirm}
        onCancel={() => setConfirmState({ open: false })}
      />
    </div>
  )
}
