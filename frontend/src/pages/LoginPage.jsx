import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { loginUser } from '../api/services'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage } from '../utils/format'
import PasswordInput from '../components/PasswordInput'

export default function LoginPage() {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const { loginSession } = useAuth()
  const { notify } = useToast()
  const navigate = useNavigate()
  const location = useLocation()
  const redirectTo = location.state?.from || '/'

  const handleSubmit = async (e) => {
    e.preventDefault()
    setBusy(true)
    try {
      const res = await loginUser({ email: email.trim(), password })
      const session = loginSession(res.data)
      notify(`Welcome back, ${session.name}!`, 'success')
      navigate(session.role === 'ADMIN' && redirectTo === '/' ? '/admin' : redirectTo, {
        replace: true
      })
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="container main-content">
      <div className="surface-card auth-card">
        <span className="eyebrow">Account Access</span>
        <h1 style={{ margin: '6px 0 20px', fontSize: 28 }}>Sign In</h1>

        <form onSubmit={handleSubmit} className="form-grid">
          <div>
            <label htmlFor="login-email" className="form-label">
              Email Address
            </label>
            <input
              id="login-email"
              type="email"
              className="field"
              required
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
            />
          </div>

          <div>
            <label htmlFor="login-password" className="form-label">
              Password
            </label>
            <PasswordInput
              id="login-password"
              required
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Minimum 8 characters"
            />
          </div>
          <div style={{ textAlign: 'right', marginTop: -8 }}>
            <Link
              to="/forgot-password"
              style={{ fontSize: 13, color: 'var(--accent-gold-dark)', fontWeight: 600 }}
            >
              Forgot password?
            </Link>
          </div>

          <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
            {busy ? 'Signing In...' : 'Sign In'}
          </button>
        </form>

        <p style={{ marginTop: 18, marginBottom: 0, fontSize: 14, color: 'var(--text-secondary)' }}>
          New to LuxeRetail?{' '}
          <Link to="/register" style={{ color: 'var(--accent-gold-dark)', fontWeight: 600 }}>
            Create an account
          </Link>
        </p>
      </div>
    </div>
  )
}
