import { useState, useEffect } from 'react'
import { fetchSavedSearches, deleteSavedSearch } from '../api'

/**
 * Saved Searches ("Alerts") Panel — lists the filter combinations a user
 * has saved, each of which triggers a notification whenever a new listing
 * matches it (see SavedSearchService.checkAndNotify on the backend).
 *
 * Usage: <SavedSearchesPanel userId={1} onClose={() => setShowAlerts(false)} />
 */
export default function SavedSearchesPanel({ userId, onClose }) {
  const [searches, setSearches] = useState([])
  const [loading, setLoading] = useState(true)
  const [deletingId, setDeletingId] = useState(null)

  useEffect(() => {
    load()
  }, [userId])

  async function load() {
    setLoading(true)
    try {
      const data = await fetchSavedSearches(userId)
      setSearches(data)
    } catch (e) {
      console.error(e)
    }
    setLoading(false)
  }

  async function remove(id) {
    setDeletingId(id)
    try {
      await deleteSavedSearch(id)
      setSearches(ss => ss.filter(s => s.id !== id))
    } catch (e) {
      console.error(e)
    }
    setDeletingId(null)
  }

  return (
    <div style={{
      position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.6)',
      display: 'flex', alignItems: 'flex-start', justifyContent: 'flex-end',
      zIndex: 200, padding: '70px 24px 24px',
    }} onClick={onClose}>
      <div style={{
        background: 'var(--bg2)', border: '1px solid var(--border)',
        borderRadius: 14, width: 420, maxHeight: '80vh',
        overflow: 'hidden', display: 'flex', flexDirection: 'column',
        boxShadow: '0 20px 60px rgba(4,8,3,0.5)',
      }} onClick={e => e.stopPropagation()}>

        {/* Header */}
        <div style={{
          padding: '16px 20px', borderBottom: '1px solid var(--border)',
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
        }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <span className="blaze-mark" />
            <span style={{ fontFamily: 'var(--font-head)', fontWeight: 700 }}>Your alerts</span>
            {searches.length > 0 && (
              <span style={{
                background: 'var(--accent)', color: 'var(--on-accent)',
                borderRadius: 20, padding: '1px 8px', fontSize: '0.72rem', fontWeight: 700,
              }}>{searches.length}</span>
            )}
          </div>
          <button onClick={onClose} style={{ background: 'none', color: 'var(--muted)', border: 'none', fontSize: '1.2rem', cursor: 'pointer' }}>✕</button>
        </div>

        <div style={{ padding: '10px 20px', borderBottom: '1px solid var(--border)', color: 'var(--muted)', fontSize: '0.78rem' }}>
          You'll get a notification the moment a new listing matches one of these.
        </div>

        {/* List */}
        <div style={{ overflowY: 'auto', flex: 1 }}>
          {loading ? (
            <div style={{ padding: 28, color: 'var(--muted)', textAlign: 'center' }}>Loading…</div>
          ) : searches.length === 0 ? (
            <div style={{ padding: 40, textAlign: 'center' }}>
              <span className="blaze-mark" style={{ width: 12, height: 20, marginBottom: 10 }} />
              <div style={{ color: 'var(--muted)', fontSize: '0.88rem', marginTop: 12 }}>
                No alerts yet. Set some filters on the board and hit "Save as alert."
              </div>
            </div>
          ) : (
            searches.map(s => (
              <SavedSearchItem
                key={s.id}
                search={s}
                deleting={deletingId === s.id}
                onDelete={() => remove(s.id)}
              />
            ))
          )}
        </div>
      </div>
    </div>
  )
}

function describeFilters(s) {
  const parts = []
  if (s.keyword)      parts.push(`"${s.keyword}"`)
  if (s.source)       parts.push(s.source === 'company_careers' ? 'Companies' : s.source)
  if (s.listingType)  parts.push(s.listingType === 'full_time' ? 'Full-time' : s.listingType)
  if (s.remote === true)  parts.push('Remote')
  if (s.remote === false) parts.push('Onsite')
  if (s.paid === true)  parts.push('Paid')
  if (s.paid === false) parts.push('Unpaid')
  if (s.category)     parts.push(s.category === 'NON_TECH' ? 'Non-tech' : 'Tech')
  if (s.location)     parts.push(s.location)
  if (s.featuredOnly) parts.push('Top companies only')
  return parts.length > 0 ? parts.join(' · ') : 'Any new listing'
}

function SavedSearchItem({ search, deleting, onDelete }) {
  return (
    <div style={{
      padding: '14px 20px', borderBottom: '1px solid var(--border)',
      display: 'flex', gap: 12, alignItems: 'flex-start',
    }}>
      <span className="blaze-dot" style={{ '--dot-color': 'var(--green)', marginTop: 6 }} />

      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontSize: '0.88rem', fontWeight: 600, color: 'var(--text)' }}>
          {search.label || 'New listings'}
        </div>
        <div style={{ color: 'var(--muted)', fontSize: '0.76rem', marginTop: 3, fontFamily: 'var(--font-mono)' }}>
          {describeFilters(search)}
        </div>
      </div>

      <button
        onClick={onDelete}
        disabled={deleting}
        title="Delete alert"
        style={{
          background: 'none', color: 'var(--red)', border: 'none',
          fontSize: '0.75rem', cursor: deleting ? 'default' : 'pointer',
          whiteSpace: 'nowrap', flexShrink: 0, opacity: deleting ? 0.5 : 1,
        }}
      >
        {deleting ? '…' : 'Delete'}
      </button>
    </div>
  )
}
