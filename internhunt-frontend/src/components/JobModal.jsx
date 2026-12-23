import { useEffect, useState } from 'react'
import { api, createApplication, reportScam } from '../api'
import MatchPanel from './MatchPanel'

export default function JobModal({ job, onClose, userId, requireAuth, inline = false }) {
  const [tab,         setTab]         = useState('details')
  const [scamWarning, setScamWarning] = useState(null)
  const [tracked,     setTracked]     = useState(false)
  const [tracking,    setTracking]    = useState(false)
  const [reportOpen,     setReportOpen]     = useState(false)
  const [reportReason,   setReportReason]   = useState('')
  const [reportUrl,      setReportUrl]      = useState('')
  const [reportSubmitting, setReportSubmitting] = useState(false)
  const [reportResult,   setReportResult]   = useState(null) // { ok: bool, message: string }

  useEffect(() => {
    const handler = (e) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', handler)
    return () => window.removeEventListener('keydown', handler)
  }, [onClose])

  // Reset to Details whenever a different job is opened.
  useEffect(() => {
    setTab('details')
    setReportOpen(false); setReportReason(''); setReportUrl(''); setReportResult(null)
  }, [job?.id])

  // Check scam reports for this company
  useEffect(() => {
    if (!job?.companyName || job.companyName === 'Unknown') return
    api.get(`/scam-reports/check?company=${encodeURIComponent(job.companyName)}`)
      .then(data => { if (data?.flagged) setScamWarning(data) })
      .catch(() => {})
  }, [job?.companyName])

  // Check if already tracked
  useEffect(() => {
    if (!userId || !job?.id) return
    api.get(`/applications/user/${userId}`)
      .then(apps => {
        const already = apps.some(a => a.job?.id === job.id)
        setTracked(already)
      })
      .catch(() => {})
  }, [userId, job?.id])

  async function trackApplication() {
    if (!userId) { requireAuth(() => {}); return }
    if (tracked || tracking) return
    setTracking(true)
    try {
      await createApplication({ user: { id: userId }, job: { id: job.id }, status: 'pending' })
      setTracked(true)
    } catch (e) {
      console.error(e)
    }
    setTracking(false)
  }

  async function submitReport() {
    if (!userId) { requireAuth(() => {}); return }
    setReportSubmitting(true)
    try {
      await reportScam({ companyName: job.companyName, sourceUrl: reportUrl.trim() || null, reason: reportReason.trim() || null })
      setReportResult({ ok: true, message: 'Thanks — flagged for review. An admin will look into it.' })
      setReportOpen(false)
    } catch (e) {
      // e.message surfaces the server's actual reason (duplicate report,
      // missing company name, etc.) rather than a generic failure.
      setReportResult({ ok: false, message: e.message })
    }
    setReportSubmitting(false)
  }

  if (!job) return null

  return (
    <div
      onClick={onClose}
      style={inline ? {} : {
        position: 'fixed', inset: 0,
        background: 'rgba(0,0,0,0.7)',
        backdropFilter: 'blur(4px)',
        zIndex: 100,
        display: 'flex', alignItems: 'center', justifyContent: 'center',
        padding: '20px',
      }}
    >
      <div
        onClick={e => e.stopPropagation()}
        style={inline ? { display: 'flex', flexDirection: 'column', gap: 16, maxWidth: 760 } : {
          background: 'var(--bg2)',
          border: '1px solid var(--border)',
          borderRadius: 16,
          padding: '32px',
          width: '100%', maxWidth: 640,
          maxHeight: '85vh', overflowY: 'auto',
          display: 'flex', flexDirection: 'column', gap: 18,
        }}
      >
        {/* Scam warning banner */}
        {scamWarning && (
          <div style={{
            background: '#fdeaea',
            border: '1px solid #f87171',
            borderRadius: 10,
            padding: '12px 16px',
            display: 'flex', gap: 10, alignItems: 'flex-start',
          }}>
            <span style={{ fontSize: '1.2rem' }}>⚠️</span>
            <div>
              <div style={{ color: 'var(--red)', fontWeight: 700, fontSize: '0.88rem', marginBottom: 4 }}>
                Scam Warning — {scamWarning.severity === 'confirmed_scam' ? 'Confirmed Scam' : 'Warning Flag'}
              </div>
              <div style={{ color: 'var(--red)', fontSize: '0.82rem', lineHeight: 1.5 }}>
                {job.companyName} has been flagged. Proceed with caution and verify before applying.
              </div>
              {scamWarning.sourceUrl && (
                <a href={scamWarning.sourceUrl} target="_blank" rel="noreferrer"
                  style={{ color: 'var(--red)', fontSize: '0.78rem', marginTop: 4, display: 'inline-block' }}>
                  View report →
                </a>
              )}
            </div>
          </div>
        )}

        {/* Top bar */}
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
          <div>
            <h2 style={{ fontFamily: 'var(--font-head)', fontSize: inline ? '2rem' : '1.3rem', fontWeight: 700, lineHeight: 1.3 }}>
              {job.jobTitle}
            </h2>
            <div style={{ color: 'var(--accent)', fontWeight: 600, marginTop: 4 }}>
              {job.companyName}
            </div>
          </div>
          {!inline && <button
            onClick={onClose}
            style={{
              background: 'var(--bg3)', color: 'var(--muted)',
              border: '1px solid var(--border)', borderRadius: 8,
              width: 34, height: 34, fontSize: '1.1rem',
              display: 'flex', alignItems: 'center', justifyContent: 'center',
              flexShrink: 0, cursor: 'pointer',
            }}
          >×</button>}
        </div>

        {/* Tabs */}
        <div style={{ display: 'flex', gap: 18, borderBottom: '1px solid var(--border)' }}>
          <TabButton active={tab === 'details'} onClick={() => setTab('details')}>Details</TabButton>
          <TabButton active={tab === 'match'}   onClick={() => setTab('match')}>AI Match</TabButton>
        </div>

        {tab === 'details' ? (
          <>
            {/* Meta */}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 10 }}>
              <MetaItem label="Source"   value={job.sourceName} />
              <MetaItem label="Type"     value={job.listingType} />
              <MetaItem label="Location" value={job.location} />
              <MetaItem label="Remote"   value={job.isRemote ? 'Yes' : 'No'} />
              {job.stipend && <MetaItem label="Stipend" value={job.stipend} color="var(--green)" />}
              {job.deadline && <MetaItem label="Deadline" value={new Date(job.deadline).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' })} color="var(--yellow)" />}
            </div>

            <hr style={{ border: 'none', borderTop: '1px solid var(--border)' }} />

            {/* Description */}
            {job.description && (
              <div style={{ color: 'var(--muted)', fontSize: '0.88rem', lineHeight: 1.75, whiteSpace: 'pre-wrap' }}>
                {job.description}
              </div>
            )}

            {/* CTAs */}
            <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginTop: 4 }}>
              {job.sourceUrl && (
                <a
                  href={job.sourceUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  style={{
                    display: 'inline-block',
                    background: 'var(--accent)', color: '#fff',
                    fontFamily: 'var(--font-head)', fontWeight: 600,
                    padding: '12px 24px', borderRadius: 10,
                    textAlign: 'center', transition: 'opacity 0.15s', textDecoration: 'none',
                  }}
                  onMouseEnter={e => e.currentTarget.style.opacity = '0.85'}
                  onMouseLeave={e => e.currentTarget.style.opacity = '1'}
                >
                  Apply on company site
                </a>
              )}

              {/* Track button — shown even when logged out, same as every
                  other personal-feature button in the header (Alerts,
                  Notifications, etc). Hiding it entirely used to mean a
                  logged-out visitor had zero indication this feature even
                  existed; now it prompts login instead, consistent with
                  the rest of the app's requireAuth pattern. */}
              <button
                onClick={trackApplication}
                disabled={tracked || tracking}
                style={{
                  background: tracked ? '#e3f4e8' : 'transparent',
                  color: tracked ? 'var(--green)' : 'var(--accent)',
                  border: `1px solid ${tracked ? 'var(--green)' : 'var(--accent)'}`,
                  borderRadius: 10, padding: '12px 20px',
                  fontWeight: 600, fontSize: '0.9rem',
                  cursor: tracked || tracking ? 'default' : 'pointer',
                  transition: 'all 0.15s',
                }}
              >
                {tracked ? '✓ Tracked' : tracking ? '...' : '+ Track Application'}
              </button>
            </div>

            {/* Report as scam — a small, low-emphasis link rather than a
                prominent button, since this isn't the primary action most
                people take. Submissions always start at `warning` severity
                server-side (see ScamReportService.submitUserReport) —
                nothing a user types here can immediately produce the red
                "Confirmed Scam" banner shown above; only an admin review
                can do that. */}
            {job.companyName && job.companyName !== 'Unknown' && !reportResult && (
              reportOpen ? (
                <div style={{ background: 'var(--bg3)', border: '1px solid var(--border)', borderRadius: 10, padding: 14, display: 'flex', flexDirection: 'column', gap: 8 }}>
                  <div style={{ fontSize: '0.82rem', color: 'var(--text)', fontWeight: 600 }}>
                    Report {job.companyName} as a scam
                  </div>
                  <textarea
                    value={reportReason}
                    onChange={e => setReportReason(e.target.value)}
                    placeholder="What happened? (optional, but helps admins review faster)"
                    rows={2}
                    style={{ background: 'var(--bg2)', border: '1px solid var(--border)', borderRadius: 8, padding: '8px 10px', color: 'var(--text)', fontSize: '0.82rem', resize: 'vertical', fontFamily: 'inherit' }}
                  />
                  <input
                    value={reportUrl}
                    onChange={e => setReportUrl(e.target.value)}
                    placeholder="Link to evidence (optional)"
                    style={{ background: 'var(--bg2)', border: '1px solid var(--border)', borderRadius: 8, padding: '8px 10px', color: 'var(--text)', fontSize: '0.82rem' }}
                  />
                  <div style={{ display: 'flex', gap: 8 }}>
                    <button onClick={submitReport} disabled={reportSubmitting}
                      style={{ background: 'var(--red)', color: '#fff', border: 'none', borderRadius: 8, padding: '7px 16px', fontSize: '0.8rem', fontWeight: 600, cursor: 'pointer' }}>
                      {reportSubmitting ? 'Submitting…' : 'Submit report'}
                    </button>
                    <button onClick={() => setReportOpen(false)} disabled={reportSubmitting}
                      style={{ background: 'none', color: 'var(--muted)', border: 'none', fontSize: '0.8rem', cursor: 'pointer' }}>
                      Cancel
                    </button>
                  </div>
                </div>
              ) : (
                <button
                  onClick={() => userId ? setReportOpen(true) : requireAuth(() => setReportOpen(true))}
                  style={{ alignSelf: 'flex-start', background: 'none', color: 'var(--muted)', border: 'none', fontSize: '0.76rem', cursor: 'pointer', textDecoration: 'underline', padding: 0 }}
                >
                  🚩 Report this company as a scam
                </button>
              )
            )}
            {reportResult && (
              <div style={{ fontSize: '0.8rem', color: reportResult.ok ? 'var(--green)' : 'var(--red)' }}>
                {reportResult.ok ? '✓ ' : ''}{reportResult.message}
              </div>
            )}
          </>
        ) : (
          <MatchPanel job={job} userId={userId} />
        )}
      </div>
    </div>
  )
}

function TabButton({ active, onClick, children }) {
  return (
    <button
      onClick={onClick}
      style={{
        background: 'none',
        color: active ? 'var(--accent)' : 'var(--muted)',
        borderBottom: active ? '2px solid var(--accent)' : '2px solid transparent',
        padding: '8px 2px',
        marginBottom: -1,
        fontSize: '0.88rem',
        fontWeight: active ? 700 : 500,
        fontFamily: 'var(--font-head)',
        cursor: 'pointer',
      }}
    >
      {children}
    </button>
  )
}

function MetaItem({ label, value, color = 'var(--text)' }) {
  if (!value || value === 'Unknown') return null
  return (
    <div style={{
      background: 'var(--bg3)', border: '1px solid var(--border)',
      borderRadius: 8, padding: '6px 12px',
      display: 'flex', flexDirection: 'column', gap: 1,
    }}>
      <span style={{ color: 'var(--muted)', fontSize: '0.68rem', textTransform: 'uppercase', letterSpacing: '0.06em' }}>
        {label}
      </span>
      <span style={{ color, fontWeight: 500, fontSize: '0.85rem' }}>
        {String(value).charAt(0).toUpperCase() + String(value).slice(1)}
      </span>
    </div>
  )
}
