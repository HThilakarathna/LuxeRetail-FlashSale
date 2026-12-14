import { useState } from 'react'
import { Link, NavLink, useNavigate } from 'react-router-dom'
import {
  Menu,
  ShoppingBag,
  User,
  ShieldCheck,
  LogOut,
  X
} from 'lucide-react'
import { useAuth } from '../context/AuthContext'
import { useCart } from '../context/CartContext'

export default function Navbar() {
  const [drawerOpen, setDrawerOpen] = useState(false)
  const { user, isAuthenticated, isAdmin, logout } = useAuth()
  const { totalCount } = useCart()
  const navigate = useNavigate()

  const handleLogout = () => {
    logout('You have been signed out.')
    setDrawerOpen(false)
    navigate('/')
  }

  const navLinkClass = ({ isActive }) => `nav-link${isActive ? ' active' : ''}`

  return (
    <>
      <div className="announcement-bar">
        Global Flash Sale Live — Express Microservice Checkout &amp; Real-Time Inventory
      </div>

      <header className="site-header">
        <div className="container header-inner">
          <Link to="/" className="brand-logo" aria-label="LuxeRetail Home">
            LUXE<span>RETAIL</span>
          </Link>

          <nav className="desktop-nav" aria-label="Primary navigation">
            <NavLink to="/" end className={navLinkClass}>
              Home
            </NavLink>
            <NavLink to="/shop" className={navLinkClass}>
              Catalogue
            </NavLink>
            <NavLink to="/flash-sales" className={navLinkClass}>
              Flash Sales
            </NavLink>
            {isAuthenticated && (
              <NavLink to="/orders" className={navLinkClass}>
                My Orders
              </NavLink>
            )}
            {isAdmin && (
              <NavLink to="/admin" className={navLinkClass}>
                Admin Console
              </NavLink>
            )}
          </nav>

          <div className="header-actions">
            <Link to="/cart" className="icon-btn" aria-label={`Shopping cart with ${totalCount} items`}>
              <ShoppingBag size={17} />
              <span>Cart</span>
              <span className="badge-count">{totalCount}</span>
            </Link>

            {isAuthenticated ? (
              <>
                <Link to="/profile" className="icon-btn" title={user.email}>
                  {isAdmin ? <ShieldCheck size={17} /> : <User size={17} />}
                  <span>{user.name?.split(' ')[0] || 'Account'}</span>
                </Link>
                <button
                  type="button"
                  className="icon-btn"
                  onClick={handleLogout}
                  aria-label="Sign out"
                >
                  <LogOut size={16} />
                </button>
              </>
            ) : (
              <Link to="/login" className="btn btn-primary btn-sm">
                Sign In
              </Link>
            )}

            <button
              type="button"
              className="mobile-menu-btn"
              onClick={() => setDrawerOpen(true)}
              aria-label="Open navigation menu"
            >
              <Menu size={20} />
            </button>
          </div>
        </div>
      </header>

      {drawerOpen && (
        <div
          className="drawer-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Mobile navigation"
          onClick={() => setDrawerOpen(false)}
        >
          <div className="drawer-panel" onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span className="brand-logo" style={{ fontSize: 18 }}>
                LUXE<span>RETAIL</span>
              </span>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setDrawerOpen(false)}
                aria-label="Close menu"
              >
                <X size={18} />
              </button>
            </div>

            <NavLink to="/" end className={navLinkClass} onClick={() => setDrawerOpen(false)}>
              Home
            </NavLink>
            <NavLink to="/shop" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
              Catalogue
            </NavLink>
            <NavLink to="/flash-sales" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
              Flash Sales
            </NavLink>
            <NavLink to="/cart" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
              Cart ({totalCount})
            </NavLink>
            {isAuthenticated ? (
              <>
                <NavLink to="/orders" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
                  My Orders
                </NavLink>
                <NavLink to="/profile" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
                  Profile
                </NavLink>
                {isAdmin && (
                  <NavLink to="/admin" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
                    Admin Console
                  </NavLink>
                )}
                <button type="button" className="btn btn-danger" onClick={handleLogout}>
                  Sign Out
                </button>
              </>
            ) : (
              <>
                <NavLink to="/login" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
                  Sign In
                </NavLink>
                <NavLink to="/register" className={navLinkClass} onClick={() => setDrawerOpen(false)}>
                  Create Account
                </NavLink>
              </>
            )}
          </div>
        </div>
      )}
    </>
  )
}
