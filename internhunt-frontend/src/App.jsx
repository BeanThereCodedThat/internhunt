import { useState, useEffect, useCallback, useRef } from 'react'
import { Routes, Route, useNavigate, useLocation } from 'react-router-dom'
import { fetchJobs, fetchMatchScores, fetchLocations, createSavedSearch, fetchUnreadNotifications } from './api'
import { useAuth } from './AuthContext'
import { JobRow, DeadlineBoard, daysLeft } from './components/Views'
import JobModal from './components/JobModal'
import ScraperPanel from './components/ScraperPanel'
import NotificationsPanel from './components/NotificationsPanel'
import SavedSearchesPanel from './components/SavedSearchesPanel'
import ApplicationTracker from './components/ApplicationTracker'
import AuthModal from './components/AuthModal'
import { PromptModal } from './components/Dialog'
import AdminDashboard from './pages/AdminDashboard'
import ResetPasswordPage from './pages/ResetPasswordPage'
import VerifyEmailPage from './pages/VerifyEmailPage'
import ProfilePage from './pages/ProfilePage'

const PAGE_SIZE = 20
const BOARD_SIZE = 500

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<Board routeType="" />} />
      <Route path="/internships" element={<Board routeType="internship" />} />
      <Route path="/jobs" element={<Board routeType="full_time" />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/admin" element={<AdminDashboard />} />
    </Routes>
  )
}

// Outside Board so it survives Board unmounting when we go to /admin
let adminRedirected = false

function Board({ routeType }) {
  const navigate = useNavigate()
  const location = useLocation()
  const { user, loading: authLoading, logout } = useAuth()
  const userId = user?.id ?? null

  const [view, setView] = useState('list')
  const [more, setMore] = useState(false)
  const [jobs,       setJobs]       = useState([])
  const [total,      setTotal]      = useState(0)
  const [page,       setPage]       = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [loading,    setLoading]    = useState(true)
  const [selected,   setSelected]   = useState(null)
  const [statsKey,   setStatsKey]   = useState(0)
  const [scores,     setScores]     = useState({})

  const [search, setSearch] = useState('')
  const [source, setSource] = useState('')
  const [remote, setRemote] = useState('')
  const [paid, setPaid] = useState('')
  const [category, setCategory] = useState('')
  const [locationFilter, setLocationFilter] = useState('')
  const [featured, setFeatured] = useState(false)
  const [locationOptions, setLocationOptions] = useState([])
  const [alertStatus, setAlertStatus] = useState('') // '', 'saving', 'saved', 'error'
  // type is now driven by the route, not local filter state
  const type = routeType

  const [showProfile,      setShowProfile]      = useState(false)
  const [showNotifs,       setShowNotifs]       = useState(false)
  const [showAlerts,       setShowAlerts]       = useState(false)
  const [showApplications, setShowApplications] = useState(false)
  const [showAuth,         setShowAuth]         = useState(false)
  const [showAlertPrompt,  setShowAlertPrompt]   = useState(false)
  const [unreadCount,      setUnreadCount]      = useState(0)

  // Browsing the board never requires login — this only gates the
  // personal features (alerts, applications, profile, notifications).
  const requireAuth = (action) => {
    if (!userId) { setShowAuth(true); return }
    action()
  }

  const searchTimeout = useRef(null)

  const load = useCallback(async (pg = 0) => {
    setLoading(true)
    try {
      const data = await fetchJobs({
        page: pg, size: view === 'list' ? PAGE_SIZE : BOARD_SIZE,
        search: search.trim(), source, type,
        remote: remote === '' ? null : remote === 'true',
        paid: paid === '' ? null : paid === 'true',
        category,
        location: locationFilter,
        featured,
      })
      setJobs(data.content || [])
      setTotal(data.page?.totalElements || 0)
      setTotalPages(data.page?.totalPages || 0)
      setPage(pg)

      const ids = (data.content || []).map(j => j.id)
      fetchMatchScores(ids, userId).then(setScores)
    } catch (e) {
      console.error(e)
    } finally {
      setLoading(false)
    }
  }, [search, source, type, remote, paid, category, locationFilter, featured, userId, view])

  useEffect(() => {
    clearTimeout(searchTimeout.current)
    searchTimeout.current = setTimeout(() => { load(0) }, 300)
    return () => clearTimeout(searchTimeout.current)
  }, [load])

  useEffect(() => {
    fetchLocations(12).then(setLocationOptions).catch(() => {})
  }, [])

  // Admins land in Admin Mode by default rather than the consumer board —
  // that's the actual point of "distinct admin vs user mode," not just
  // gating an extra button. Fires once per session (the ref guard), not on
  // every render, so an admin who deliberately navigates back to "/" to
  // browse listings isn't bounced back to /admin every time.
  useEffect(() => {
    if (!authLoading && user?.role === 'ADMIN' && location.pathname === '/' && !adminRedirected) {
      adminRedirected = true
      navigate('/admin')
    }
  }, [authLoading, user, location.pathname, navigate])

  useEffect(() => {
    if (!userId) { setUnreadCount(0); return }
    async function checkUnread() {
      try {
        const data = await fetchUnreadNotifications(userId)
        setUnreadCount(Array.isArray(data) ? data.length : 0)
      } catch {}
    }
    checkUnread()
    const interval = setInterval(checkUnread, 60000)
    return () => clearInterval(interval)
  }, [userId])

  const handleScraped = () => {
    setStatsKey(k => k + 1)
    setTimeout(() => load(0), 5000)
  }

  const hasActiveFilters = !!(source || remote || paid || category || locationFilter || featured)
  const clearAllFilters = () => { setSource(''); setRemote(''); setPaid(''); setCategory(''); setLocationFilter(''); setFeatured(false) }

  // Saves the current filter combination as an alert — a new listing that
  // matches these filters will trigger a notification instead of requiring
  // someone to come back and check. Opens the styled PromptModal rather
  // than window.prompt(), which used to be the one native browser dialog
  // in an otherwise fully custom-styled app.
  const saveAsAlert = () => requireAuth(() => setShowAlertPrompt(true))

  const defaultAlertLabel = [search, source, category, remote === 'true' ? 'remote' : '', paid === 'true' ? 'paid' : '']
    .filter(Boolean).join(', ') || 'New listings'

  async function confirmSaveAlert(label) {
    setShowAlertPrompt(false)
    setAlertStatus('saving')
    try {
      await createSavedSearch(userId, {
        label,
        keyword: search || null,
        source: source || null,
        listingType: routeType || null,
        remote: remote === '' ? null : remote === 'true',
        paid: paid === '' ? null : paid === 'true',
        category: category || null,
        location: locationFilter || null,
        featuredOnly: featured,
      })
      setAlertStatus('saved')
      setTimeout(() => setAlertStatus(''), 2500)
    } catch {
      setAlertStatus('error')
      setTimeout(() => setAlertStatus(''), 2500)
    }
  }

  const current = jobs.find(j => j.id === selected?.id) || jobs[0]
  const left = daysLeft(current?.deadline)
  const open = job => { setSelected(job) }
  const narrow = window.matchMedia('(max-width: 800px)').matches
  const switchView = v => { setSelected(null); setJobs([]); setView(v) }

  return (
    <div className="shell">
      <header className="top">
        <button className="brand" onClick={() => { switchView('list'); navigate('/') }}>
          InternHunt
          <svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true" fill="none" stroke="#000" strokeWidth="4.5">
            <path d="M5 19 18 6M8 5h11v11" />
          </svg>
        </button>
        <nav>
          <button className={view === 'list' ? 'on' : ''} onClick={() => switchView('list')}>List</button>
          <button className={view === 'deadlines' ? 'on' : ''} onClick={() => switchView('deadlines')}>Deadlines</button>
          <button onClick={() => requireAuth(() => setShowApplications(true))}>Applications</button>
          <button onClick={() => requireAuth(() => setShowAlerts(true))}>Alerts</button>
        </nav>
        <input className="search" aria-label="Search" placeholder="Search roles or companies" value={search} onChange={e => setSearch(e.target.value)} />
        <div className="account">
          {userId && <button onClick={() => requireAuth(() => setShowNotifs(true))}>Notifications{unreadCount > 0 && ` (${unreadCount})`}</button>}
          {user?.role === 'ADMIN' && <button onClick={() => navigate('/admin')}>Admin</button>}
          {authLoading ? null : userId ? (
            <>
              <button onClick={() => setShowProfile(true)}>{user.name?.split(' ')[0] || 'Profile'}</button>
              <button onClick={logout}>Log out</button>
            </>
          ) : <button className="cta" onClick={() => setShowAuth(true)}>Log in</button>}
        </div>
      </header>

      <div className="chips">
        <FilterChip active={type === 'internship'} onClick={() => navigate(type === 'internship' ? '/' : '/internships')}>Internship</FilterChip>
        <FilterChip active={paid === 'true'} onClick={() => setPaid(paid === 'true' ? '' : 'true')}>Paid</FilterChip>
        <FilterChip active={category === 'TECH'} onClick={() => setCategory(category === 'TECH' ? '' : 'TECH')}>Tech</FilterChip>
        <FilterChip active={more} onClick={() => setMore(!more)}>More filters</FilterChip>
        {(hasActiveFilters || search) && <button className="link" onClick={() => { clearAllFilters(); setSearch('') }}>Clear filters</button>}
        <span className="count">{total.toLocaleString()} listings</span>
      </div>

      {more && (
        <div className="panel">
              <FilterDropdown
                label="Source"
                value={source}
                onChange={setSource}
                options={[
                  ['', 'All'],
                  ['unstop', 'Unstop'], ['internshala', 'Internshala'], ['hackernews', 'Hackernews'],
                  ['reddit', 'Reddit'], ['company_careers', 'Companies'], ['rss_blogs', 'Eng Blogs'],
                  ['linkedin', 'Linkedin'], ['naukri', 'Naukri'], ['indeed', 'Indeed'], ['wellfound', 'Wellfound'],
                ]}
              />

              {/* Type filter only shown on the "All" route — /internships and /jobs already lock it */}
              {routeType === '' && (
                <FilterGroup label="Type">
                  {[['', 'All'], ['internship', 'Internship'], ['full_time', 'Full-time'], ['contract', 'Contract']].map(([v, l]) => (
                    <FilterChip key={v} active={false} onClick={() => navigate(v === 'internship' ? '/internships' : v === 'full_time' ? '/jobs' : '/')}>{l}</FilterChip>
                  ))}
                </FilterGroup>
              )}

              <FilterGroup label="Location">
                {[['', 'All'], ['true', 'Remote'], ['false', 'Onsite']].map(([v, l]) => (
                  <FilterChip key={v} active={remote === v} onClick={() => setRemote(v)}>{l}</FilterChip>
                ))}
              </FilterGroup>

              {locationOptions.length > 0 && (
                <FilterDropdown
                  label="City"
                  value={locationFilter}
                  onChange={setLocationFilter}
                  options={[
                    ['', 'All'],
                    ...locationOptions.map(({ location: loc, count }) => [
                      loc,
                      `${loc.length > 20 ? loc.slice(0, 20) + '…' : loc} (${count})`,
                    ]),
                  ]}
                />
              )}

              <FilterGroup label="Pay">
                {[['', 'All'], ['true', 'Paid'], ['false', 'Unpaid']].map(([v, l]) => (
                  <FilterChip key={v} active={paid === v} onClick={() => setPaid(v)}>{l}</FilterChip>
                ))}
              </FilterGroup>

              <FilterGroup label="Field">
                {[['', 'All'], ['TECH', 'Tech'], ['NON_TECH', 'Non-tech']].map(([v, l]) => (
                  <FilterChip key={v} active={category === v} onClick={() => setCategory(v)}>{l}</FilterChip>
                ))}
              </FilterGroup>

              <FilterGroup label="Companies">
                <FilterChip active={!featured} onClick={() => setFeatured(false)}>All</FilterChip>
                <FilterChip active={featured} onClick={() => setFeatured(true)}>⭐ Top only</FilterChip>
              </FilterGroup>
            
          <button className="cta" onClick={saveAsAlert} disabled={alertStatus === 'saving'}>
            {alertStatus === 'saved' ? 'Alert saved' : alertStatus === 'error' ? 'Could not save. Try again' : 'Save as alert'}
          </button>
          {user?.role === 'ADMIN' && <ScraperPanel onScraped={handleScraped} requireAuth={requireAuth} />}
        </div>
      )}

      {loading && !jobs.length ? <p className="note">Loading listings…</p>
      : !jobs.length ? <Empty hasActiveFilters={hasActiveFilters || !!search} onClearFilters={() => { clearAllFilters(); setSearch('') }} />
      : view === 'deadlines' ? <DeadlineBoard jobs={jobs} total={total} scores={scores} onOpen={open} />
      : (
        <div className="split">
          <aside className="list">
            {jobs.map(j => <JobRow key={j.id} job={j} score={scores[j.id]} active={j.id === current.id} onClick={open} />)}
            {totalPages > 1 && (
              <div className="pager">
                <PageBtn disabled={page === 0} onClick={() => load(page - 1)}>Previous</PageBtn>
                <span>{page + 1} of {totalPages}</span>
                <PageBtn disabled={page >= totalPages - 1} onClick={() => load(page + 1)}>Next</PageBtn>
              </div>
            )}
          </aside>
          {!narrow && (
            <main className="detail">
              {left !== null && <span className="badge">{left <= 0 ? 'Closes today' : `Closes in ${left} day${left > 1 ? 's' : ''}`}</span>}
              <JobModal key={current.id} inline job={current} onClose={() => {}} userId={userId} requireAuth={requireAuth} />
            </main>
          )}
        </div>
      )}

      {selected && (view === 'deadlines' || narrow) && <JobModal job={selected} onClose={() => setSelected(null)} userId={userId} requireAuth={requireAuth} />}
      {showProfile && userId && <ProfilePage onClose={() => setShowProfile(false)} />}
      {showNotifs && userId && (
        <NotificationsPanel
          userId={userId}
          onClose={() => { setShowNotifs(false); setUnreadCount(0) }}
        />
      )}
      {showApplications && userId && (
        <ApplicationTracker
          userId={userId}
          onClose={() => setShowApplications(false)}
        />
      )}
      {showAlerts && userId && (
        <SavedSearchesPanel
          userId={userId}
          onClose={() => setShowAlerts(false)}
        />
      )}
      {showAuth && <AuthModal onClose={() => setShowAuth(false)} />}
      {showAlertPrompt && (
        <PromptModal
          title="Name this alert"
          message='e.g. "Tech internships, remote, paid"'
          defaultValue={defaultAlertLabel}
          confirmLabel="Save alert"
          onConfirm={confirmSaveAlert}
          onCancel={() => setShowAlertPrompt(false)}
        />
      )}
    </div>
  )
}

// --- Sub-components -----------------------------------------

function FilterGroup({ label, children }) {
  return (
    <div>
      <div style={{ color: 'var(--muted)', fontSize: '0.72rem', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 7 }}>{label}</div>
      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 5 }}>{children}</div>
    </div>
  )
}

// Dropdown, not chips, for filters with a long option list (Source, City)
// — a wrapping row of 10+ chips costs more clicks and more vertical space
// to scan than one <select>. Kept as a distinct component from
// FilterGroup/FilterChip rather than a variant, since the short
// binary/ternary filters (Remote, Pay, Field, Companies) are genuinely
// better as chips: a chip there is one click, a dropdown is always
// "open, then select" — two. Only use this where the option count
// actually justifies the tradeoff.
function FilterDropdown({ label, value, onChange, options }) {
  return (
    <div>
      <div style={{ color: 'var(--muted)', fontSize: '0.72rem', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 7 }}>{label}</div>
      <select
        value={value}
        onChange={e => onChange(e.target.value)}
        style={{
          width: '100%', background: 'var(--bg3)', border: '1px solid var(--border)',
          borderRadius: 8, padding: '7px 10px', color: 'var(--text)', fontSize: '0.82rem',
          outline: 'none', cursor: 'pointer',
        }}
      >
        {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </select>
    </div>
  )
}

function FilterChip({ active, onClick, children }) {
  return (
    <button onClick={onClick} style={{
      background: active ? 'var(--accent)' : 'var(--bg3)',
      color: active ? 'var(--on-accent)' : 'var(--muted)',
      border: `1px solid ${active ? 'var(--accent)' : 'var(--border)'}`,
      borderRadius: 20, padding: '3px 10px', fontSize: '0.75rem',
      fontWeight: active ? 600 : 400, transition: 'all 0.15s', cursor: 'pointer',
    }}>
      {children}
    </button>
  )
}

function PageBtn({ active, disabled, onClick, children }) {
  return (
    <button disabled={disabled} onClick={onClick} style={{
      background: active ? 'var(--accent)' : 'var(--bg2)',
      color: active ? 'var(--on-accent)' : disabled ? 'var(--muted)' : 'var(--text)',
      border: `1px solid ${active ? 'var(--accent)' : 'var(--border)'}`,
      borderRadius: 8, padding: '7px 14px', fontSize: '0.85rem',
      fontWeight: active ? 600 : 400, cursor: disabled ? 'not-allowed' : 'pointer',
      opacity: disabled ? 0.4 : 1, transition: 'all 0.15s',
    }}>
      {children}
    </button>
  )
}

function Empty({ hasActiveFilters, onClearFilters }) {
  return (
    <div style={{ textAlign: 'center', padding: '80px 20px', color: 'var(--muted)' }}>
      <span className="blaze-mark" style={{ marginBottom: 16, width: 12, height: 20 }} />
      <div style={{ fontFamily: 'var(--font-head)', fontSize: '1.2rem', color: 'var(--text)', margin: '14px 0 8px' }}>No listings found</div>
      <div style={{ fontSize: '0.9rem' }}>
        {hasActiveFilters ? 'Try adjusting or clearing filters, or run a scraper to fetch new listings.' : 'Try running a scraper to fetch new listings.'}
      </div>
      {hasActiveFilters && (
        <button
          onClick={onClearFilters}
          style={{
            marginTop: 18, background: 'var(--accent)', color: 'var(--on-accent)',
            border: 'none', borderRadius: 8, padding: '9px 20px',
            fontSize: '0.85rem', fontWeight: 600, cursor: 'pointer',
          }}
        >
          Clear all filters
        </button>
      )}
    </div>
  )
}
