import { useState } from 'react'
import { useSearchParams, useNavigate } from 'react-router-dom'
import { resetPassword } from '../api'

export default function ResetPasswordPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('token') || ''
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [status, setStatus] = useState('idle') // 'idle' | 'submitting' | 'done' | 'error'
  const [message, setMessage] = useState('')

  async function handleSubmit(e) {
    e.preventDefault()
    if (password !== confirm) {
      setStatus('error')
      setMessage("Passwords don't match.")
      return
    }
    setStatus('submitting')
    try {
      const res = await resetPassword(token, password)
      setStatus('done')
      setMessage(res.message || 'Password updated.')
    } catch (err) {
      setStatus('error')
      setMessage(err.message || 'Something went wrong.')
    }
  }

  return (
    <div style={{
      minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center',
      background: 'var(--bg)', color: 'var(--text)', fontFamily: 'var(--font-body)', padding: 24,
    }}>
      <div style={{
        background: 'var(--bg2)', border: '1px solid var(--border)', borderRadius: 14,
        width: '100%', maxWidth: 380, padding: '28px 26px',
      }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 9, marginBottom: 6 }}>
          <span className="blaze-mark" />
          <span style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.15rem' }}>
            Set a new password
          </span>
        </div>

        {!token && (
          <div style={{ color: 'var(--red)', fontSize: '0.85rem', marginTop: 16 }}>
            This link is missing its reset token — use the link from your email exactly as sent.
          </div>
        )}

        {token && status !== 'done' && (
          <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 12, marginTop: 16 }}>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
              <span style={{ fontSize: '0.74rem', color: 'var(--muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>New password</span>
              <input type="password" value={password} onChange={e => setPassword(e.target.value)} required minLength={8}
                style={inputStyle} placeholder="At least 8 characters" />
            </label>
            <label style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
              <span style={{ fontSize: '0.74rem', color: 'var(--muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>Confirm password</span>
              <input type="password" value={confirm} onChange={e => setConfirm(e.target.value)} required minLength={8}
                style={inputStyle} placeholder="Same password again" />
            </label>

            {status === 'error' && <div style={{ color: 'var(--red)', fontSize: '0.8rem' }}>{message}</div>}

            <button type="submit" disabled={status === 'submitting'} style={{
              marginTop: 6, background: 'var(--accent)', color: 'var(--on-accent)',
              border: 'none', borderRadius: 8, padding: '10px 12px',
              fontSize: '0.88rem', fontWeight: 700, cursor: status === 'submitting' ? 'default' : 'pointer',
              opacity: status === 'submitting' ? 0.7 : 1,
            }}>
              {status === 'submitting' ? 'Updating…' : 'Update password'}
            </button>
          </form>
        )}

        {status === 'done' && (
          <div style={{ marginTop: 16 }}>
            <div style={{ color: 'var(--green)', fontSize: '0.88rem', marginBottom: 16 }}>✅ {message}</div>
            <button onClick={() => navigate('/')} style={{
              background: 'var(--accent)', color: 'var(--on-accent)', border: 'none',
              borderRadius: 8, padding: '9px 16px', fontSize: '0.85rem', fontWeight: 700, cursor: 'pointer',
            }}>
              Go to InternHunt
            </button>
          </div>
        )}
      </div>
    </div>
  )
}

const inputStyle = {
  background: 'var(--bg3)', border: '1px solid var(--border)', borderRadius: 7,
  padding: '9px 11px', color: 'var(--text)', fontSize: '0.88rem', fontFamily: 'var(--font-body)',
}
