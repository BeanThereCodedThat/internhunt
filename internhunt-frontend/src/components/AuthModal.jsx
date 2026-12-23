import { useState } from 'react'
import { useAuth } from '../AuthContext'
import { forgotPassword } from '../api'

/**
 * Login/register modal. Personal features (alerts, applications, resume,
 * notifications, match scores) route through this when a signed-out user
 * tries to use them — browsing the board itself never requires it.
 *
 * Usage: <AuthModal onClose={() => setShowAuth(false)} />
 */
export default function AuthModal({ onClose }) {
  const { login, register } = useAuth()
  const [mode, setMode] = useState('login') // 'login' | 'register' | 'forgot'
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [info, setInfo] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e) {
    e.preventDefault()
    setError('')
    setInfo('')
    setSubmitting(true)
    try {
      if (mode === 'login') {
        await login(email, password)
        onClose()
      } else if (mode === 'register') {
        await register(name, email, password)
        onClose()
      } else {
        const res = await forgotPassword(email)
        setInfo(res.message || 'If an account exists for that email, a reset link has been sent.')
      }
    } catch (err) {
      setError(err.message || 'Something went wrong.')
    }
    setSubmitting(false)
  }

  return (
    <div style={{
      position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.6)',
      display: 'flex', alignItems: 'center', justifyContent: 'center',
      zIndex: 300, padding: 24,
    }} onClick={onClose}>
      <div style={{
        background: 'var(--bg2)', border: '1px solid var(--border)',
        borderRadius: 14, width: 380, padding: '28px 26px',
        boxShadow: '0 20px 60px rgba(4,8,3,0.5)',
      }} onClick={e => e.stopPropagation()}>

        <div style={{ display: 'flex', alignItems: 'center', gap: 9, marginBottom: 6 }}>
          <span className="blaze-mark" />
          <span style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.15rem' }}>
            {mode === 'login' ? 'Log in' : mode === 'register' ? 'Create an account' : 'Reset your password'}
          </span>
        </div>
        <div style={{ color: 'var(--muted)', fontSize: '0.82rem', marginBottom: 20 }}>
          {mode === 'login'
            ? 'Log in to save alerts, track applications, and get match scores.'
            : mode === 'register'
            ? 'Takes 10 seconds — just enough to save your alerts and track applications.'
            : "Enter your account email and we'll send a reset link."}
        </div>

        <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
          {mode === 'register' && (
            <Field label="Name">
              <input value={name} onChange={e => setName(e.target.value)} required
                style={inputStyle} placeholder="Your name" />
            </Field>
          )}
          <Field label="Email">
            <input type="email" value={email} onChange={e => setEmail(e.target.value)} required
              style={inputStyle} placeholder="you@example.com" />
          </Field>
          {mode !== 'forgot' && (
            <Field label="Password">
              <input type="password" value={password} onChange={e => setPassword(e.target.value)} required
                minLength={mode === 'register' ? 8 : undefined}
                style={inputStyle} placeholder={mode === 'register' ? 'At least 8 characters' : 'Password'} />
            </Field>
          )}

          {mode === 'login' && (
            <button type="button" onClick={() => { setMode('forgot'); setError(''); setInfo('') }}
              style={{ alignSelf: 'flex-end', background: 'none', border: 'none', color: 'var(--muted)', fontSize: '0.76rem', cursor: 'pointer' }}>
              Forgot password?
            </button>
          )}

          {error && <div style={{ color: 'var(--red)', fontSize: '0.8rem' }}>{error}</div>}
          {info && <div style={{ color: 'var(--green)', fontSize: '0.8rem' }}>{info}</div>}

          <button type="submit" disabled={submitting} style={{
            marginTop: 6, background: 'var(--accent)', color: 'var(--on-accent)',
            border: 'none', borderRadius: 8, padding: '10px 12px',
            fontSize: '0.88rem', fontWeight: 700, cursor: submitting ? 'default' : 'pointer',
            opacity: submitting ? 0.7 : 1,
          }}>
            {submitting ? 'Please wait…'
              : mode === 'login' ? 'Log in'
              : mode === 'register' ? 'Create account'
              : 'Send reset link'}
          </button>
        </form>

        <div style={{ marginTop: 16, textAlign: 'center', fontSize: '0.8rem', color: 'var(--muted)' }}>
          {mode === 'forgot' ? (
            <button onClick={() => { setMode('login'); setError(''); setInfo('') }}
              style={{ background: 'none', border: 'none', color: 'var(--accent)', fontWeight: 600, cursor: 'pointer', fontSize: '0.8rem' }}>
              ← Back to log in
            </button>
          ) : (
            <>
              {mode === 'login' ? "Don't have an account? " : 'Already have an account? '}
              <button
                onClick={() => { setMode(mode === 'login' ? 'register' : 'login'); setError(''); setInfo('') }}
                style={{ background: 'none', border: 'none', color: 'var(--accent)', fontWeight: 600, cursor: 'pointer', fontSize: '0.8rem' }}
              >
                {mode === 'login' ? 'Sign up' : 'Log in'}
              </button>
            </>
          )}
        </div>
      </div>
    </div>
  )
}

function Field({ label, children }) {
  return (
    <label style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
      <span style={{ fontSize: '0.74rem', color: 'var(--muted)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>{label}</span>
      {children}
    </label>
  )
}

const inputStyle = {
  background: 'var(--bg3)', border: '1px solid var(--border)', borderRadius: 7,
  padding: '9px 11px', color: 'var(--text)', fontSize: '0.88rem', fontFamily: 'var(--font-body)',
}
