import { useEffect, useState } from 'react'
import {
  getProducts,
  getInventory,
  getFlashSales,
  loginUser,
  registerUser,
  createOrder,
  getOrders
} from './api'

const money = n => 'Rs. ' + Number(n).toLocaleString('en-LK', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2
})

function errorMessage(error) {
  const status = error.response?.status

  if (status === 401) return 'Invalid credentials or expired session.'
  if (status === 409) return 'Request conflicts with existing data or available stock.'
  if (status === 503) return 'Service unavailable. Check order history before retrying.'
  return 'Request failed. Please check the services.'
}

function countdown(end, now) {
  const seconds = Math.max(0, Math.floor((new Date(end).getTime() - now) / 1000))

  return [
    Math.floor(seconds / 3600),
    Math.floor(seconds % 3600 / 60),
    seconds % 60
  ].map(n => String(n).padStart(2, '0')).join(':')
}

export default function App() {
  const [products, setProducts] = useState([])
  const [offers, setOffers] = useState([])
  const [stock, setStock] = useState({})
  const [cart, setCart] = useState({})
  const [user, setUser] = useState(null)
  const [orders, setOrders] = useState([])
  const [page, setPage] = useState('shop')
  const [now, setNow] = useState(Date.now())
  const [message, setMessage] = useState('')
  const [connection, setConnection] = useState('Connecting')
  const [busy, setBusy] = useState(false)
  const [form, setForm] = useState({
    name: '',
    email: '',
    password: ''
  })

  async function refresh() {
    try {
      const [p, f] = await Promise.all([
        getProducts(),
        getFlashSales()
      ])

      const items = await Promise.all(
        p.data.map(async product => {
          const response = await getInventory(product.id)
          return [product.id, response.data.availableStock]
        })
      )

      setProducts(p.data)
      setOffers(f.data)
      setStock(Object.fromEntries(items))
      setConnection('Connected')
    } catch {
      setConnection('Unavailable')
    }
  }

  useEffect(() => {
    refresh()
    const timer = setInterval(refresh, 15000)
    return () => clearInterval(timer)
  }, [])

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [])

  function offerFor(id) {
    return offers
      .filter(o => o.productId === id &&
        o.status === 'ACTIVE' &&
        new Date(o.endTime).getTime() > now)
      .sort((a, b) => b.discountPercentage - a.discountPercentage)[0]
  }

  function priceFor(product) {
    const discount = offerFor(product.id)?.discountPercentage || 0
    return Math.round(Number(product.price) * (100 - discount)) / 100
  }

  const activeOffer = offers.find(o =>
    o.status === 'ACTIVE' &&
    new Date(o.endTime).getTime() > now
  )

  function addToCart(id) {
    setCart(previous => ({
      ...previous,
      [id]: Math.min((previous[id] || 0) + 1, stock[id] || 0)
    }))
  }

  function removeFromCart(id) {
    setCart(previous => {
      const next = { ...previous }
      delete next[id]
      return next
    })
  }

  async function authenticate(event) {
    event.preventDefault()
    setBusy(true)
    setMessage('')

    try {
      if (page === 'register') {
        await registerUser(form)
        setPage('login')
        setMessage('Registration successful. Please sign in.')
      } else {
        const response = await loginUser({
          email: form.email,
          password: form.password
        })
        setUser(response.data)
        setPage('shop')
        setMessage('Welcome, ' + response.data.name)
      }

      setForm(previous => ({ ...previous, password: '' }))
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      setBusy(false)
    }
  }

  async function checkout(productId) {
    if (!user) {
      setPage('login')
      setMessage('Please sign in before checkout.')
      return
    }

    setBusy(true)
    setMessage('')

    try {
      const response = await createOrder(
        productId, cart[productId], user.token
      )

      removeFromCart(productId)
      setMessage('Order confirmed! Total: ' +
        money(response.data.totalAmount))
    } catch (error) {
      setMessage(errorMessage(error))
    } finally {
      await refresh()
      setBusy(false)
    }
  }

  async function showOrders() {
    if (!user) {
      setPage('login')
      return
    }

    try {
      const response = await getOrders(user.token)
      setOrders(response.data)
      setPage('orders')
    } catch (error) {
      setMessage(errorMessage(error))
    }
  }

  const cartCount = Object.values(cart)
    .reduce((sum, quantity) => sum + quantity, 0)

  const cartTotal = products.reduce(
    (sum, p) => sum + priceFor(p) * (cart[p.id] || 0), 0
  )

  return (
    <>
      <div className="topbar">
        GLOBAL FLASH SALE | Exclusive limited-time offers
      </div>

      <header>
        <button className="logo" onClick={() => setPage('shop')}>
          LUXE<span>RETAIL</span>
        </button>

        <nav>
          <button aria-current={page === "shop" ? "page" : undefined} onClick={() => setPage('shop')}>Shop</button>
          <button aria-current={page === "orders" ? "page" : undefined} onClick={showOrders}>My Orders</button>
          <button aria-current={page === "cart" ? "page" : undefined} onClick={() => setPage('cart')}>
            Cart ({cartCount})
          </button>

          {user ? (
            <button onClick={() => {
              setUser(null)
              setOrders([])
              setPage('shop')
              setMessage('Signed out')
            }}>Sign Out</button>
          ) : (
            <button onClick={() => setPage('login')}>Sign In</button>
          )}
        </nav>
      </header>

      <main>
        {message && <div className="notice" role="status">{message}</div>}

        {page === 'shop' && <>
          <section className="hero">
            <div>
              <span className="eyebrow">EXCLUSIVE 24-HOUR EVENT</span>
              <h1>Global<br />Flash Sale.</h1>
              <p>Premium technology. Exceptional prices.</p>
              <p>Shop exclusive offers while stocks last.</p>
              <a className="primary" href="#products">Shop Now</a>
            </div>

            <div className="timer">
              <span>SALE ENDS IN</span>
              <strong>
                {activeOffer
                  ? countdown(activeOffer.endTime, now)
                  : '00:00:00'}
              </strong>
              <small>HOURS : MINUTES : SECONDS</small>
            </div>
          </section>

          <section id="products">
            <div className="section-title">
              <div>
                <span className="eyebrow">LIMITED STOCK</span>
                <h2>Featured Products</h2>
              </div>
              <button onClick={refresh}>Refresh Stock</button>
            </div>

            <div className="products">
              {products.map(product => {
                const offer = offerFor(product.id)

                return (
                  <article className="product" key={product.id}>
                    <div className="product-image">
                      {offer && <span className="discount">
                        {offer.discountPercentage}% OFF
                      </span>}
                      <span className="product-symbol">
                        {({1: 'HEADPHONES', 2: 'SMART WATCH',
                          3: 'SPEAKER'})[product.id] || 'TECH'}
                      </span>
                    </div>

                    <div className="product-content">
                      <small>PREMIUM ELECTRONICS</small>
                      <h3>{product.name}</h3>

                      <div className="prices">
                        <strong>{money(priceFor(product))}</strong>
                        {offer && <del>{money(product.price)}</del>}
                      </div>

                      <p className="stock">
                        {stock[product.id] || 0} units available
                      </p>

                      <button className="primary full"
                        disabled={connection !== 'Connected' ||
                          (stock[product.id] || 0) <= (cart[product.id] || 0)}
                        onClick={() => addToCart(product.id)}>
                        Add to Cart
                      </button>
                    </div>
                  </article>
                )
              })}
            </div>
          </section>
        </>}

        {(page === 'login' || page === 'register') && (
          <section className="auth">
            <h2>{page === 'login' ? 'Welcome Back' : 'Create Account'}</h2>

            <form onSubmit={authenticate}>
              {page === 'register' && (
                <input placeholder="Full name" required
                  value={form.name}
                  onChange={e => setForm({...form, name:e.target.value})} />
              )}

              <input type="email" placeholder="Email address" required
                value={form.email}
                onChange={e => setForm({...form, email:e.target.value})} />

              <input type="password" placeholder="Password" required
                value={form.password}
                onChange={e => setForm({...form, password:e.target.value})} />

              <button className="primary full" disabled={busy}>
                {busy ? 'Please wait...' : page === 'login' ? 'Sign In' : 'Register'}
              </button>
            </form>

            <button onClick={() =>
              setPage(page === 'login' ? 'register' : 'login')}>
              {page === 'login' ? 'Create an account' : 'Back to Sign In'}
            </button>
          </section>
        )}

        {page === 'cart' && (
          <section>
            <h2>Shopping Cart</h2>

            {!cartCount && <p>Your cart is empty.</p>}

            {products.filter(p => cart[p.id] > 0).map(p => (
              <article className="cart-row" key={p.id}>
                <div>
                  <h3>{p.name}</h3>
                  <p>Quantity: {cart[p.id]}</p>
                  <strong>{money(priceFor(p) * cart[p.id])}</strong>
                </div>

                <div className="actions">
                  <button disabled={busy ||
                    cart[p.id] >= (stock[p.id] || 0)}
                    onClick={() => addToCart(p.id)}>+1</button>

                  <button disabled={busy}
                    onClick={() => removeFromCart(p.id)}>Remove</button>

                  <button className="primary"
                    disabled={busy || connection !== 'Connected' ||
                      cart[p.id] > (stock[p.id] || 0)}
                    onClick={() => checkout(p.id)}>
                    {busy ? 'Processing...' : 'Place Order'}
                  </button>
                </div>
              </article>
            ))}

            <h3>Estimated Cart Total: {money(cartTotal)}</h3>
            <p>Each product line is checked out separately.</p>
          </section>
        )}

        {page === 'orders' && (
          <section>
            <h2>My Orders</h2>
            {!orders.length && <p>No orders found.</p>}

            {orders.map(order => (
              <article className="cart-row" key={order.orderId}>
                <div>
                  <small>{order.orderId}</small>
                  <h3>Product #{order.productId}</h3>
                  <p>Quantity: {order.quantity}</p>
                </div>
                <div>
                  <strong>{money(order.totalAmount)}</strong>
                  <p>{order.status}</p>
                </div>
              </article>
            ))}
          </section>
        )}
      </main>

      <footer>
        <strong>LUXERETAIL GROUP</strong>
        <span>Cloud Computing | Global Flash Sale System</span>
        <span>Backend: {connection}</span>
      </footer>
    </>
  )
}

