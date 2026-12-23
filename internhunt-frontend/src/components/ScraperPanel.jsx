import { useState, useEffect } from 'react'
import { triggerScraper, triggerAllScrapers, fetchScraperHealth } from '../api'

// Restrained signal colors instead of one arbitrary hue per source — an
// active scraper reads as "on" (brass), inactive/manual-only sources are
// just muted text. Color is reserved for state, not decoration.
const SCRAPERS = [
  { id: 'company_careers',  label: 'Company Careers',   desc: '20+ Indian tech companies (Greenhouse/Lever/SmartRecruiters)' },
  { id: 'unstop',           label: 'Unstop',             desc: 'Competitions & internships' },
  { id: 'internshala',      label: 'Internshala',        desc: 'India internship listings' },
  { id: 'naukri',           label: 'Naukri',             desc: 'Internal jobapi/v3 search' },
  { id: 'remoteok',         label: 'RemoteOK',           desc: 'Public API — remote tech roles' },
  { id: 'arbeitnow',        label: 'Arbeitnow',          desc: 'Public API — remote + EU tech jobs' },
  { id: 'weworkremotely',   label: 'We Work Remotely',   desc: '6 category RSS feeds' },
  { id: 'hackernews',       label: 'HackerNews',         desc: "Current \"Who's Hiring\" thread" },
  { id: 'rss_blogs',        label: 'Eng Blogs (RSS)',    desc: '8 blogs, filtered for hiring posts' },
  { id: 'reddit',           label: 'Reddit',             desc: 'r/IndiaCSCareerQuestions' },
  { id: 'wellfound',        label: 'Wellfound',          desc: 'Runs on schedule — bot-protection dependent, may return 0 results some runs' },
  { id: 'linkedin',         label: 'LinkedIn',           desc: 'Guest search API' },
  { id: 'indeed',           label: 'Indeed',             desc: 'Embedded JSON scrape' },
]

// requireAuth: passed down from App so triggering a scraper prompts login
// instead of silently 401ing — scraper triggers require an account now.
export default function ScraperPanel({ onScraped, requireAuth }) {
  const [running, setRunning] = useState({})
  const [runningAll, setRunningAll] = useState(false)
  const [health, setHealth] = useState({}) // { [sourceName]: SourceHealth }

  useEffect(() => {
    loadHealth()
  }, [])

  function loadHealth() {
    fetchScraperHealth()
      .then(rows => setHealth(Object.fromEntries(rows.map(r => [r.sourceName, r]))))
      .catch(() => {})
  }

  async function runOne(id) {
    requireAuth(async () => {
      setRunning(r => ({ ...r, [id]: true }))
      try {
        await triggerScraper(id)
        onScraped?.()
      } catch (e) {
        console.error(e)
      } finally {
        // Keep showing "running" for 3s (it's async in the backend)
        setTimeout(() => {
          setRunning(r => ({ ...r, [id]: false }))
          loadHealth()
        }, 3000)
      }
    })
  }

  async function runAll() {
    requireAuth(async () => {
      setRunningAll(true)
      try {
        await triggerAllScrapers()
        onScraped?.()
      } catch (e) {
        console.error(e)
      } finally {
        setTimeout(() => { setRunningAll(false); loadHealth() }, 5000)
      }
    })
  }

  const unhealthyCount = Object.values(health).filter(h => !h.healthy).length

  return (
    <div style={{
      background: 'var(--bg2)',
      border: '1px solid var(--border)',
      borderRadius: 'var(--radius)',
      padding: '18px 20px',
    }}>
      <div style={{
        fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '0.95rem',
        marginBottom: 14, color: 'var(--muted)',
        letterSpacing: '0.05em', textTransform: 'uppercase',
        display: 'flex', alignItems: 'center', justifyContent: 'space-between',
      }}>
        <span style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          Scrapers
          {unhealthyCount > 0 && (
            <span title={`${unhealthyCount} source${unhealthyCount > 1 ? 's have' : ' has'} gone quiet — check the server logs`} style={{
              background: 'var(--red)', color: 'var(--on-accent)', borderRadius: 20,
              padding: '1px 7px', fontSize: '0.65rem', fontWeight: 700, textTransform: 'none',
              letterSpacing: 0,
            }}>
              ⚠ {unhealthyCount}
            </span>
          )}
        </span>
        <span style={{ fontSize: '0.65rem', color: 'var(--border)', fontFamily: 'var(--font-mono)' }}>auto / 12h</span>
      </div>

      {/* Run All button */}
      <button
        onClick={runAll}
        disabled={runningAll}
        style={{
          width: '100%',
          background: runningAll ? 'var(--bg3)' : 'var(--accent)',
          color: runningAll ? 'var(--muted)' : 'var(--on-accent)',
          border: `1px solid ${runningAll ? 'var(--border)' : 'var(--accent)'}`,
          borderRadius: 8,
          padding: '9px 0',
          fontSize: '0.8rem',
          fontWeight: 700,
          cursor: runningAll ? 'not-allowed' : 'pointer',
          marginBottom: 12,
          transition: 'all 0.15s',
          letterSpacing: '0.03em',
          fontFamily: 'var(--font-head)',
        }}
      >
        {runningAll ? 'RUNNING ALL…' : '▶ RUN ALL SCRAPERS'}
      </button>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
        {SCRAPERS.map(s => (
          <ScraperButton
            key={s.id}
            scraper={s}
            running={!!running[s.id]}
            unhealthy={health[s.id] && !health[s.id].healthy}
            onClick={() => runOne(s.id)}
          />
        ))}
      </div>

      <div style={{
        marginTop: 12, color: 'var(--muted)', fontSize: '0.72rem', lineHeight: 1.5,
        borderTop: '1px solid var(--border)', paddingTop: 10,
      }}>
        Scrapers run in the background. Stats update after ~30s.
        {unhealthyCount > 0 && (
          <> A source marked ⚠ has returned 0 results (or failed) on its last couple of runs — it may need attention.</>
        )}
      </div>
    </div>
  )
}

function ScraperButton({ scraper, running, unhealthy, onClick }) {
  const [hovered, setHovered] = useState(false)
  const color = scraper.manual ? 'var(--muted)' : 'var(--accent)'

  return (
    <button
      onClick={onClick}
      disabled={running}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      style={{
        background: running ? 'var(--bg3)' : hovered ? 'var(--bg3)' : 'transparent',
        border: `1px solid ${running || hovered ? color : unhealthy ? 'var(--red)' : 'var(--border)'}`,
        borderRadius: 6,
        padding: '7px 11px',
        cursor: running ? 'not-allowed' : 'pointer',
        transition: 'all 0.15s',
        display: 'flex',
        alignItems: 'center',
        gap: 10,
        textAlign: 'left',
      }}
    >
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{
          color: running ? 'var(--muted)' : 'var(--text)',
          fontWeight: 600,
          fontSize: '0.78rem',
          display: 'flex', alignItems: 'center', gap: 6,
        }}>
          {running ? 'Running…' : scraper.label}
          {!running && unhealthy && <span title="Returned 0 results (or failed) on recent runs" style={{ color: 'var(--red)' }}>⚠</span>}
        </div>
        <div style={{ color: 'var(--muted)', fontSize: '0.66rem', marginTop: 1, fontFamily: 'var(--font-mono)', overflowWrap: 'anywhere' }}>
          {scraper.desc}
        </div>
      </div>
      {!running && (
        <span style={{ color, fontSize: '0.75rem', opacity: hovered ? 1 : 0.4, transition: 'opacity 0.15s' }}>▶</span>
      )}
    </button>
  )
}
