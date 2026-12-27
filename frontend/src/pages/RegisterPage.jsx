import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { registerUser } from '../api/services'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage } from '../utils/format'
import PasswordInput from '../components/PasswordInput'

export default function RegisterPage() {
  const [form, setForm] = useState({ name: '', email: '', password: '' })
  const [busy, setBusy] = useState(false)
  const { notify } = useToast()
  const navigate = useNavigate()

  const handleSubmit = async (e) => {
    e.preventDefault()
    if (form.password.length < 8) {
      notify('Password must be at least 8 characters long.', 'error')
      return
    }
    setBusy(true)
    try {
      await registerUser({
        name: form.name.trim(),
        email: form.email.trim(),
        password: form.password
      })
      notify('Account created successfully. Please sign in.', 'success')
      navigate('/login')
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="container main-content">
      <div className="surface-card auth-card">
        <span className="eyebrow">Join LuxeRetail</span>
        <h1 style={{ margin: '6px 0 20px', fontSize: 28 }}>Create Account</h1>

        <form onSubmit={handleSubmit} className="form-grid">
          <div>
            <label htmlFor="reg-name" className="form-label">
              Full Name
            </label>
            <input
              id="reg-name"
              type="text"
              className="field"
              required
              minLength={2}
              maxLength={150}
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="Kasun Perera"
            />
          </div>

          <div>
            <label htmlFor="reg-email" className="form-label">
              Email Address
            </label>
            <input
              id="reg-email"
              type="email"
              className="field"
              required
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
              placeholder="kasun@example.com"
            />
          </div>

          <div>
            <label htmlFor="reg-password" className="form-label">
              Password (8–72 characters)
            </label>
            <PasswordInput
              id="reg-password"
              required
              minLength={8}
              maxLength={72}
              value={form.password}
              onChange={(e) => setForm({ ...form, password: e.target.value })}
              placeholder="At least 8 characters"
            />
          </div>

          <button type="submit" className="btn btn-primary btn-full" disabled={busy}>
            {busy ? 'Creating Account...' : 'Create Account'}
          </button>
        </form>

        <p style={{ marginTop: 18, marginBottom: 0, fontSize: 14, color: 'var(--text-secondary)' }}>
          Already have an account?{' '}
          <Link to="/login" style={{ color: 'var(--accent-gold-dark)', fontWeight: 600 }}>
            Sign In
          </Link>
        </p>
      </div>
    </div>
  )
}
