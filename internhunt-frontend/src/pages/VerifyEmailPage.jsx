import { useEffect, useState } from 'react'
import { useSearchParams, useNavigate } from 'react-router-dom'
import { verifyEmail } from '../api'

export default function VerifyEmailPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const token = params.get('token') || ''
  const [status, setStatus] = useState('checking') // 'checking' | 'done' | 'error'
  const [message, setMessage] = useState('')

  useEffect(() => {
    if (!token) { setStatus('error'); setMessage('This link is missing its verification token.'); return }
    verifyEmail(token)
      .then(res => { setStatus('done'); setMessage(res.message || 'Email verified.') })
      .catch(err => { setStatus('error'); setMessage(err.message || 'This link is invalid or already used.') })
  }, [token])

  return (
    <div style={{
      minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center',
      background: 'var(--bg)', color: 'var(--text)', fontFamily: 'var(--font-body)', padding: 24,
    }}>
      <div style={{
        background: 'var(--bg2)', border: '1px solid var(--border)', borderRadius: 14,
        width: '100%', maxWidth: 380, padding: '28px 26px', textAlign: 'center',
      }}>
        <span className="blaze-mark" style={{ marginBottom: 12 }} />
        <div style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.15rem', marginTop: 12, marginBottom: 12 }}>
          {status === 'checking' ? 'Verifying…' : status === 'done' ? '✅ Email verified' : 'Verification failed'}
        </div>
        <div style={{ color: status === 'error' ? 'var(--red)' : 'var(--muted)', fontSize: '0.85rem', marginBottom: 20 }}>
          {message}
        </div>
        {status !== 'checking' && (
          <button onClick={() => navigate('/')} style={{
            background: 'var(--accent)', color: 'var(--on-accent)', border: 'none',
            borderRadius: 8, padding: '9px 16px', fontSize: '0.85rem', fontWeight: 700, cursor: 'pointer',
          }}>
            Go to InternHunt
          </button>
        )}
      </div>
    </div>
  )
}
