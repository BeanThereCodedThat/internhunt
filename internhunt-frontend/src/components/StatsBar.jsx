import { useEffect, useState } from 'react'
import { fetchStats } from '../api'

export default function StatsBar() {
  const [stats, setStats] = useState(null)

  useEffect(() => {
    fetchStats().then(setStats).catch(() => {})
  }, [])

  if (!stats) return null

  const total = (stats.totalJobs || 0) + (stats.totalInternships || 0)

  return (
    <div style={{
      display: 'flex',
      gap: 14,
      flexWrap: 'wrap',
      padding: '13px 20px',
      background: 'var(--bg2)',
      borderBottom: '1px solid var(--border)',
    }}>
      <Stat label="Total listings" value={total.toLocaleString()} color="var(--text)" />
      <Stat label="Internships"    value={stats.totalInternships?.toLocaleString()} color="var(--yellow)" />
      <Stat label="Jobs"           value={stats.totalJobs?.toLocaleString()} color="var(--green)" />
      <Stat label="Remote"         value={stats.totalRemote?.toLocaleString()} color="var(--accent)" />
      <Stat label="Added today"    value={stats.savedToday?.toLocaleString()} color="var(--red)" />

      <div style={{ flex: 1 }} />

      {stats.bySource?.map(s => (
        <Stat key={s.name} label={cap(s.name)} value={s.count?.toLocaleString()} color="var(--muted)" />
      ))}
    </div>
  )
}

function Stat({ label, value, color }) {
  return (
    <div style={{ display: 'flex', alignItems: 'center', gap: 7 }}>
      <span key={value} className="flap" style={{ color, fontFamily: 'var(--font-mono)', fontWeight: 600, fontSize: '1rem' }}>
        {value ?? '—'}
      </span>
      <span style={{ color: 'var(--muted)', fontSize: '0.76rem' }}>{label}</span>
      <span style={{ color: 'var(--border)', marginLeft: 5 }}>·</span>
    </div>
  )
}

function cap(s) { return s ? s.charAt(0).toUpperCase() + s.slice(1) : '' }
