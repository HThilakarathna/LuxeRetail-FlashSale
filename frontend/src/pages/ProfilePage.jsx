import { useEffect, useState } from 'react'
import { fetchCurrentUser, updateCurrentUser } from '../api/services'
import { useAuth } from '../context/AuthContext'
import { useToast } from '../context/ToastContext'
import { extractErrorMessage, formatDateTime } from '../utils/format'

export default function ProfilePage() {
  const { user, updateUserName, logout } = useAuth()
  const { notify } = useToast()
  const [profile, setProfile] = useState(null)
  const [name, setName] = useState(user?.name || '')
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    fetchCurrentUser(controller.signal)
      .then((res) => {
        setProfile(res.data)
        setName(res.data.name || '')
      })
      .catch((err) => {
        if (err?.name !== 'CanceledError' && err?.code !== 'ERR_CANCELED' && err?.response?.status !== 404) {
          notify(extractErrorMessage(err), 'error')
        }
      })
    return () => controller.abort()
  }, [notify])

  const handleSave = async (e) => {
    e.preventDefault()
    setBusy(true)
    try {
      const payload = { name: name.trim() }
      if (newPassword) {
        payload.currentPassword = currentPassword
        payload.newPassword = newPassword
      }
      const res = await updateCurrentUser(payload)
      updateUserName(res.data.name)
      setCurrentPassword('')
      setNewPassword('')
      notify('Profile updated successfully.', 'success')
    } catch (err) {
      notify(extractErrorMessage(err), 'error')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="container main-content">
      <div className="surface-card" style={{ maxWidth: 600, margin: '0 auto' }}>
        <span className="eyebrow">Account Settings</span>
        <h1 style={{ margin: '6px 0 18px', fontSize: 28 }}>My Profile</h1>

        <div style={{ display: 'flex', flexWrap: 'wrap', gap: 12, marginBottom: 22 }}>
          <span className="status-badge neutral">Email: {profile?.email || user?.email}</span>
          <span className={`status-badge ${user?.role === 'ADMIN' ? 'warn' : 'success'}`}>
            Role: {user?.role}
          </span>
          {profile?.createdAt && (
            <span className="status-badge neutral">
              Joined: {formatDateTime(profile.createdAt)}
            </span>
          )}
        </div>

        <form onSubmit={handleSave} className="form-grid">
          <div>
            <label htmlFor="prof-name" className="form-label">
              Full Name
            </label>
            <input
              id="prof-name"
              type="text"
              className="field"
              required
              minLength={2}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </div>

          <hr style={{ border: 0, borderTop: '1px solid var(--border-light)', width: '100%' }} />

          <div>
            <label htmlFor="prof-cur-pw" className="form-label">
              Current Password (only if changing password)
            </label>
            <input
              id="prof-cur-pw"
              type="password"
              className="field"
              value={currentPassword}
              onChange={(e) => setCurrentPassword(e.target.value)}
            />
          </div>

          <div>
            <label htmlFor="prof-new-pw" className="form-label">
              New Password (min 8 characters)
            </label>
            <input
              id="prof-new-pw"
              type="password"
              className="field"
              minLength={8}
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
            />
          </div>

          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
            <button type="submit" className="btn btn-primary" disabled={busy}>
              {busy ? 'Saving...' : 'Save Changes'}
            </button>
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => logout('Signed out successfully.')}
            >
              Sign Out
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
