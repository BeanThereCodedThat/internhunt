import { useState, useEffect, useRef } from 'react'

// Replaces window.prompt()/window.confirm() — those are unstyled native
// browser dialogs that look completely out of place in an app with this
// much custom visual design, break Escape-to-close consistency with every
// other overlay in the app, and (for confirm()) can't be styled to warn
// "this is destructive" the way DeleteConfirmModal below does with color.
// Two small components instead of one flexible one — a text prompt and a
// yes/no confirm are different enough shapes that one merged component
// would need a pile of conditional props to cover both.

function Overlay({ onCancel, children }) {
  return (
    <div
      onClick={e => { e.stopPropagation(); onCancel() }}
      style={{
        position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.7)',
        backdropFilter: 'blur(2px)', zIndex: 300,
        display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20,
      }}
    >
      <div onClick={e => e.stopPropagation()} style={{
        background: 'var(--bg2)', border: '1px solid var(--border)',
        borderRadius: 14, padding: 24, width: '100%', maxWidth: 400,
        boxShadow: '0 20px 60px rgba(0,0,0,0.5)',
      }}>
        {children}
      </div>
    </div>
  )
}

function useEscapeToCancel(onCancel) {
  useEffect(() => {
    const handler = (e) => { if (e.key === 'Escape') onCancel() }
    window.addEventListener('keydown', handler)
    return () => window.removeEventListener('keydown', handler)
  }, [onCancel])
}

export function PromptModal({ title, message, defaultValue = '', confirmLabel = 'Save', onConfirm, onCancel }) {
  const [value, setValue] = useState(defaultValue)
  const inputRef = useRef(null)
  useEscapeToCancel(onCancel)
  useEffect(() => { inputRef.current?.select() }, [])

  return (
    <Overlay onCancel={onCancel}>
      <div style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.05rem', marginBottom: message ? 4 : 14 }}>
        {title}
      </div>
      {message && <p style={{ color: 'var(--muted)', fontSize: '0.82rem', marginBottom: 14 }}>{message}</p>}
      <input
        ref={inputRef}
        value={value}
        onChange={e => setValue(e.target.value)}
        onKeyDown={e => { if (e.key === 'Enter' && value.trim()) onConfirm(value.trim()) }}
        style={{
          width: '100%', background: 'var(--bg3)', border: '1px solid var(--border)',
          borderRadius: 8, padding: '9px 12px', color: 'var(--text)', fontSize: '0.88rem',
          outline: 'none', marginBottom: 18,
        }}
        onFocus={e => e.target.style.borderColor = 'var(--accent)'}
        onBlur={e => e.target.style.borderColor = 'var(--border)'}
      />
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
        <button onClick={onCancel} style={dialogBtn('var(--muted)')}>Cancel</button>
        <button
          onClick={() => value.trim() && onConfirm(value.trim())}
          disabled={!value.trim()}
          style={dialogBtn('var(--accent)', true, !value.trim())}
        >
          {confirmLabel}
        </button>
      </div>
    </Overlay>
  )
}

export function ConfirmModal({ title, message, confirmLabel = 'Confirm', danger = false, onConfirm, onCancel }) {
  useEscapeToCancel(onCancel)
  const color = danger ? 'var(--red)' : 'var(--accent)'

  return (
    <Overlay onCancel={onCancel}>
      <div style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.05rem', marginBottom: 6 }}>
        {title}
      </div>
      {message && <p style={{ color: 'var(--muted)', fontSize: '0.85rem', marginBottom: 18, lineHeight: 1.5 }}>{message}</p>}
      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10 }}>
        <button onClick={onCancel} style={dialogBtn('var(--muted)')}>Cancel</button>
        <button onClick={onConfirm} style={dialogBtn(color, true)}>{confirmLabel}</button>
      </div>
    </Overlay>
  )
}

function dialogBtn(color, primary = false, disabled = false) {
  return {
    background: primary ? color : 'transparent',
    color: primary ? 'var(--on-accent)' : color,
    border: `1px solid ${color}`,
    borderRadius: 8, padding: '8px 16px', fontSize: '0.85rem', fontWeight: 600,
    cursor: disabled ? 'not-allowed' : 'pointer',
    opacity: disabled ? 0.5 : 1,
    transition: 'opacity 0.15s',
  }
}
