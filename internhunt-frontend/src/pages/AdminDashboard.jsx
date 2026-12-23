import { useState, useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../AuthContext'
import { fetchAdminScamReports, fetchAdminUsers, dismissScamReport, updateScamReportSeverity, fetchJobs, moderateJobStatus } from '../api'

/**
 * Admin mode — a genuinely separate full page (route: /admin), not a
 * modal drawer over the consumer job board. Regular users never see this
 * route render anything (see the access-denied branch below); admins get
 * routed here automatically once per session (see App.jsx's Board
 * component). This client-side gate is a UX convenience only — the real
 * security boundary is SecurityUtils.isAdmin() on every /api/admin/**
 * request, enforced independently on the backend regardless of what this
 * page does or doesn't render.
 */
export default function AdminDashboard() {
  const { user, loading: authLoading, logout } = useAuth()
  const navigate = useNavigate()
  const [tab, setTab] = useState('reports') // 'reports' | 'users' | 'jobs'

  if (authLoading) return null

  if (!user || user.role !== 'ADMIN') {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', flexDirection: 'column', gap: 12 }}>
        <div style={{ fontFamily: 'var(--font-head)', fontSize: '1.1rem' }}>Admin access required</div>
        <button onClick={() => navigate('/')} style={{
          background: 'var(--accent)', color: 'var(--on-accent)', border: 'none',
          borderRadius: 8, padding: '8px 18px', fontSize: '0.85rem', fontWeight: 600, cursor: 'pointer',
        }}>Back to job board</button>
      </div>
    )
  }

  return (
    <div style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <header style={{
        background: 'var(--bg2)', borderBottom: '1px solid var(--border)',
        padding: '0 28px', height: 60, display: 'flex', alignItems: 'center', gap: 20,
      }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 9, fontFamily: 'var(--font-head)', fontWeight: 600, fontSize: '1.2rem' }}>
          <span className="blaze-mark" />
          Intern<span style={{ color: 'var(--accent)' }}>Hunt</span>
          <span style={{
            marginLeft: 6, background: 'var(--accent)', color: 'var(--on-accent)',
            borderRadius: 20, padding: '2px 10px', fontSize: '0.68rem', fontWeight: 700, letterSpacing: '0.03em',
          }}>🛡 ADMIN MODE</span>
        </div>
        <div style={{ marginLeft: 'auto', display: 'flex', gap: 10, alignItems: 'center' }}>
          <span style={{ color: 'var(--muted)', fontSize: '0.82rem' }}>{user.name}</span>
          <button onClick={() => navigate('/')} style={{
            background: 'none', color: 'var(--text)', border: '1px solid var(--border)',
            borderRadius: 8, padding: '6px 14px', fontSize: '0.82rem', cursor: 'pointer',
          }}>View job board</button>
          <button onClick={logout} style={{
            background: 'none', color: 'var(--muted)', border: '1px solid var(--border)',
            borderRadius: 8, padding: '6px 14px', fontSize: '0.82rem', cursor: 'pointer',
          }}>Log out</button>
        </div>
      </header>

      <div style={{ maxWidth: 900, margin: '0 auto', width: '100%', padding: '28px 24px', flex: 1 }}>
        <div style={{ display: 'flex', gap: 4, marginBottom: 20, borderBottom: '1px solid var(--border)' }}>
          {[['reports', 'Scam reports'], ['users', 'Users'], ['jobs', 'Job moderation']].map(([t, label]) => (
            <button key={t} onClick={() => setTab(t)} style={{
              padding: '10px 16px', background: 'none', border: 'none',
              borderBottom: tab === t ? '2px solid var(--accent)' : '2px solid transparent',
              color: tab === t ? 'var(--text)' : 'var(--muted)',
              fontWeight: tab === t ? 700 : 500, fontSize: '0.88rem', cursor: 'pointer',
            }}>{label}</button>
          ))}
        </div>

        {tab === 'reports' && <ReportsTab />}
        {tab === 'users' && <UsersTab />}
        {tab === 'jobs' && <JobsTab />}
      </div>
    </div>
  )
}

function Card({ children }) {
  return (
    <div style={{ background: 'var(--bg2)', border: '1px solid var(--border)', borderRadius: 'var(--radius)', overflow: 'hidden' }}>
      {children}
    </div>
  )
}

function ReportsTab() {
  const [reports, setReports] = useState([])
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState(null)

  useEffect(() => { load() }, [])

  async function load() {
    setLoading(true)
    try { setReports(await fetchAdminScamReports()) } catch (e) { console.error(e) }
    setLoading(false)
  }

  async function dismiss(id) {
    setBusyId(id)
    try {
      await dismissScamReport(id)
      setReports(rs => rs.filter(r => r.id !== id))
    } catch (e) { console.error(e) }
    setBusyId(null)
  }

  async function escalate(id) {
    setBusyId(id)
    try {
      const updated = await updateScamReportSeverity(id, 'confirmed_scam')
      setReports(rs => rs.map(r => r.id === id ? updated : r))
    } catch (e) { console.error(e) }
    setBusyId(null)
  }

  if (loading) return <div style={{ padding: 28, color: 'var(--muted)' }}>Loading…</div>
  if (reports.length === 0) return <div style={{ padding: 40, textAlign: 'center', color: 'var(--muted)', fontSize: '0.88rem' }}>No open scam reports.</div>

  return (
    <Card>
      {reports.map(r => (
        <div key={r.id} style={{ padding: '14px 20px', borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
          <div>
            <div style={{ fontWeight: 600, fontSize: '0.9rem' }}>{r.companyName}</div>
            <div style={{ color: 'var(--muted)', fontSize: '0.76rem', marginTop: 2, fontFamily: 'var(--font-mono)' }}>
              {r.severity} · {r.reportedAt ? new Date(r.reportedAt).toLocaleDateString() : ''}
              {r.reportedByUserId && ` · filed by user #${r.reportedByUserId}`}
            </div>
            {r.reason && (
              <div style={{ color: 'var(--text)', fontSize: '0.8rem', marginTop: 4, maxWidth: 480 }}>{r.reason}</div>
            )}
            {r.sourceUrl && (
              <a href={r.sourceUrl} target="_blank" rel="noreferrer" style={{ color: 'var(--accent)', fontSize: '0.76rem' }}>{r.sourceUrl}</a>
            )}
            {/* Scam reports aren't linked to a specific JobListing row in
                the data model, so there's no "mark this job invalid"
                shortcut here — find and moderate the listing directly in
                the Job moderation tab if the report checks out. */}
          </div>
          <div style={{ display: 'flex', gap: 10, alignItems: 'center', flexShrink: 0 }}>
            {/* User submissions always start at `warning` (see
                ScamReportService.submitUserReport) — this is the only UI
                path that can move one to confirmed_scam, and it only
                exists here in the admin queue, after a human's looked at it. */}
            {r.severity === 'warning' && (
              <button onClick={() => escalate(r.id)} disabled={busyId === r.id} style={{
                background: 'none', color: 'var(--yellow)', border: '1px solid var(--yellow)', borderRadius: 6,
                padding: '4px 10px', fontSize: '0.74rem', cursor: 'pointer',
              }}>{busyId === r.id ? '…' : 'Confirm scam'}</button>
            )}
            <button onClick={() => dismiss(r.id)} disabled={busyId === r.id} style={{
              background: 'none', color: 'var(--red)', border: 'none', fontSize: '0.78rem', cursor: 'pointer',
            }}>{busyId === r.id ? '…' : 'Dismiss'}</button>
          </div>
        </div>
      ))}
    </Card>
  )
}

function UsersTab() {
  const [users, setUsers] = useState([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    fetchAdminUsers().then(setUsers).catch(console.error).finally(() => setLoading(false))
  }, [])

  if (loading) return <div style={{ padding: 28, color: 'var(--muted)' }}>Loading…</div>

  return (
    <Card>
      {users.map(u => (
        <div key={u.id} style={{ padding: '12px 20px', borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <div style={{ fontWeight: 600, fontSize: '0.85rem' }}>{u.name}</div>
            <div style={{ color: 'var(--muted)', fontSize: '0.75rem' }}>{u.email}</div>
          </div>
          <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
            {u.emailVerified && <span style={{ color: 'var(--green)', fontSize: '0.7rem' }}>✓ email</span>}
            {u.role === 'ADMIN' && (
              <span style={{ background: 'var(--accent)', color: 'var(--on-accent)', borderRadius: 20, padding: '1px 8px', fontSize: '0.65rem', fontWeight: 700 }}>ADMIN</span>
            )}
          </div>
        </div>
      ))}
      {/* No role-change control here on purpose — see AdminController's
          class comment: promotion is DB-only by design for now, so this
          list stays read-only rather than offering a button that'd fail
          against the backend. */}
    </Card>
  )
}

const STATUS_OPTIONS = ['ACTIVE', 'CLOSED', 'EXPIRED', 'INVALID']

function JobsTab() {
  const [search, setSearch] = useState('')
  const [jobs, setJobs] = useState([])
  const [loading, setLoading] = useState(false)
  const [busyId, setBusyId] = useState(null)
  const [message, setMessage] = useState('')

  useEffect(() => {
    const t = setTimeout(() => { if (search.trim()) doSearch() }, 350)
    return () => clearTimeout(t)
  }, [search])

  async function doSearch() {
    setLoading(true)
    try {
      const data = await fetchJobs({ search: search.trim(), size: 30 })
      setJobs(data.content || [])
    } catch (e) { console.error(e) }
    setLoading(false)
  }

  async function setStatus(jobId, status) {
    setBusyId(jobId)
    setMessage('')
    try {
      await moderateJobStatus(jobId, status)
      // The public search only ever returns ACTIVE listings (see
      // JobListingService), so moving something off ACTIVE makes it
      // disappear from this exact list immediately — there's no "undo"
      // search here, that's a known limitation of reusing the public
      // endpoint for this rather than building a separate admin-only one.
      setJobs(js => js.filter(j => j.id !== jobId))
      setMessage(`Job #${jobId} set to ${status}.`)
    } catch (e) {
      setMessage(e.message)
    }
    setBusyId(null)
  }

  return (
    <div>
      <input
        value={search}
        onChange={e => setSearch(e.target.value)}
        placeholder="Search active listings by title, company, or keyword…"
        style={{
          width: '100%', background: 'var(--bg3)', border: '1px solid var(--border)',
          borderRadius: 9, padding: '9px 14px', color: 'var(--text)', fontSize: '0.88rem',
          outline: 'none', marginBottom: 14,
        }}
      />
      <p style={{ color: 'var(--muted)', fontSize: '0.76rem', marginBottom: 14 }}>
        Search only returns currently-active listings — same search the public board uses. Setting a status other than ACTIVE removes it from this list (and the public board) immediately.
      </p>
      {message && <p style={{ color: 'var(--accent)', fontSize: '0.8rem', marginBottom: 10 }}>{message}</p>}

      {loading ? (
        <div style={{ padding: 20, color: 'var(--muted)' }}>Searching…</div>
      ) : jobs.length === 0 ? (
        search.trim() && <div style={{ padding: 20, color: 'var(--muted)', fontSize: '0.85rem' }}>No active listings match "{search}".</div>
      ) : (
        <Card>
          {jobs.map(j => (
            <div key={j.id} style={{ padding: '12px 20px', borderBottom: '1px solid var(--border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12 }}>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontWeight: 600, fontSize: '0.85rem', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>{j.jobTitle}</div>
                <div style={{ color: 'var(--muted)', fontSize: '0.75rem' }}>{j.companyName} · {j.sourceName}</div>
              </div>
              <select
                defaultValue=""
                disabled={busyId === j.id}
                onChange={e => { if (e.target.value) setStatus(j.id, e.target.value) }}
                style={{
                  background: 'var(--bg3)', border: '1px solid var(--border)', borderRadius: 6,
                  color: 'var(--text)', fontSize: '0.78rem', padding: '5px 8px', flexShrink: 0, cursor: 'pointer',
                }}
              >
                <option value="" disabled>{busyId === j.id ? 'Saving…' : 'Set status…'}</option>
                {STATUS_OPTIONS.map(s => <option key={s} value={s}>{s}</option>)}
              </select>
            </div>
          ))}
        </Card>
      )}
    </div>
  )
}
