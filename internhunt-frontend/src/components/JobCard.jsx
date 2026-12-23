import { useState } from 'react'
import MatchScoreBadge from './MatchScoreBadge'

// Restrained source labels — one consistent visual language (thin outline
// tags) rather than a different saturated hue per source. The source still
// reads clearly as text; color is reserved for things that carry meaning
// (remote, paid, match tier, freshness), not for decoration.
const SOURCE_LABELS = {
  unstop:           'Unstop',
  internshala:      'Internshala',
  hackernews:       'HackerNews',
  reddit:           'Reddit',
  company_careers:  'Companies',
  rss_blogs:        'Eng Blog',
  linkedin:         'LinkedIn',
  naukri:           'Naukri',
  indeed:           'Indeed',
  wellfound:        'Wellfound',
}

function timeAgo(dateStr) {
  if (!dateStr) return ''
  const diff = Date.now() - new Date(dateStr).getTime()
  const h = Math.floor(diff / 3600000)
  const d = Math.floor(h / 24)
  if (d > 30) return `${Math.floor(d/30)}mo ago`
  if (d > 0)  return `${d}d ago`
  if (h > 0)  return `${h}h ago`
  return 'just now'
}

// Freshness -> blaze color, the same convention a trail blaze uses: the
// color itself tells you something before you read a word of the card.
function freshnessColor(dateStr) {
  if (!dateStr) return 'var(--muted)'
  const h = (Date.now() - new Date(dateStr).getTime()) / 3600000
  if (h < 6)  return 'var(--green)'
  if (h < 24) return 'var(--yellow)'
  return 'var(--muted)'
}

export default function JobCard({ job, onClick, matchScore, compact = false }) {
  const [hovered, setHovered] = useState(false)
  const sourceLabel = SOURCE_LABELS[job.sourceName] || job.sourceName
  const isIntern = job.listingType === 'internship'
  const isTopTier = job.companyTier === 'TOP'

  return (
    <div
      onClick={() => onClick(job)}
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      style={{
        position: 'relative',
        background: hovered ? 'var(--bg3)' : 'var(--card-bg)',
        border: `1px solid ${hovered ? 'var(--accent)' : isTopTier ? 'rgba(255,122,51,0.35)' : 'var(--border)'}`,
        borderRadius: 'var(--radius)',
        padding: compact ? '13px 16px 12px' : '19px 21px 17px',
        cursor: 'pointer',
        transition: 'border-color 0.18s ease, transform 0.18s ease, box-shadow 0.18s ease, background 0.18s ease',
        transform: hovered ? 'translateY(-2px)' : 'none',
        boxShadow: hovered ? '0 10px 28px rgba(4,8,3,0.45)' : 'none',
        display: 'flex',
        flexDirection: 'column',
        gap: compact ? '7px' : '11px',
        overflow: 'hidden',
      }}
    >
      {/* Top-tier flag — a small notched tag, like a trail marker nailed to
          a post, rather than a plain pill. The only place a hard-edged
          notch shape appears, so it stays legible as "worth a look". */}
      {isTopTier && (
        <div style={{
          position: 'absolute', top: 12, right: -1,
          background: 'var(--accent)', color: 'var(--on-accent)',
          fontFamily: 'var(--font-mono)', fontWeight: 700, fontSize: '0.65rem',
          letterSpacing: '0.04em', padding: '3px 10px 3px 8px',
          clipPath: 'polygon(0 0, 100% 0, 100% 100%, 0 100%, 8px 50%)',
        }}>
          TOP
        </div>
      )}

      {/* Header row */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{
            fontFamily: 'var(--font-head)',
            fontWeight: 600,
            fontSize: compact ? '0.98rem' : '1.14rem',
            letterSpacing: '0.002em',
            color: 'var(--text)',
            lineHeight: 1.28,
            overflow: 'hidden',
            display: '-webkit-box',
            WebkitLineClamp: compact ? 1 : 2,
            WebkitBoxOrient: 'vertical',
            paddingRight: isTopTier ? 46 : 0,
          }}>
            {job.jobTitle}
          </div>
          <div style={{ color: 'var(--accent)', fontSize: '0.86rem', marginTop: 4, fontWeight: 500 }}>
            {job.companyName}
          </div>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
          {typeof matchScore === 'number' && <MatchScoreBadge score={matchScore} />}
        </div>
      </div>

      {/* Source + meta row */}
      <div style={{ display: 'flex', gap: 7, flexWrap: 'wrap', alignItems: 'center' }}>
        <SourceTag>{sourceLabel}</SourceTag>
        {job.sourceCount > 1 && (
          <Tag color="var(--green)" title={`Also posted on ${job.sourceCount - 1} other source${job.sourceCount > 2 ? 's' : ''}`}>
            +{job.sourceCount - 1} more
          </Tag>
        )}
        {job.location && job.location !== 'Unknown' && (
          <Tag>{job.location.length > 28 ? job.location.slice(0,28)+'…' : job.location}</Tag>
        )}
        {job.isRemote && <Tag color="var(--green)">Remote</Tag>}
        <Tag color={isIntern ? 'var(--yellow)' : 'var(--text)'}>
          {isIntern ? 'Internship' : 'Full-time'}
        </Tag>
        {job.category === 'TECH' && <Tag color="var(--accent)">Tech</Tag>}
        {job.category === 'NON_TECH' && <Tag color="var(--text)">Non-tech</Tag>}
        {job.isPaid === true && <Tag color="var(--green)">{job.stipend || 'Paid'}</Tag>}
        {job.isPaid === false && <Tag color="var(--red)">Unpaid</Tag>}
      </div>

      {/* Description preview — hidden in compact mode, the single biggest
          space saver of anything density-related here. */}
      {job.description && !compact && (
        <p style={{
          color: 'var(--muted)',
          fontSize: '0.83rem',
          overflow: 'hidden',
          display: '-webkit-box',
          WebkitLineClamp: 2,
          WebkitBoxOrient: 'vertical',
          lineHeight: 1.5,
        }}>
          {job.description}
        </p>
      )}

      {/* Footer — timestamp in the mono/data face like a readout, with a
          blaze dot that colors itself by how fresh the listing is: green
          under 6h, amber under a day, then it fades to muted. */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: 2 }}>
        <span style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
          <span className="blaze-dot" style={{ '--dot-color': freshnessColor(job.scrapedAt) }} />
          <span style={{ color: 'var(--muted)', fontSize: '0.74rem', fontFamily: 'var(--font-mono)' }}>
            {timeAgo(job.scrapedAt)}
          </span>
        </span>
        <span style={{
          color: 'var(--accent)',
          fontSize: '0.78rem',
          fontWeight: 600,
          opacity: hovered ? 1 : 0,
          transition: 'opacity 0.15s',
        }}>
          View details →
        </span>
      </div>
    </div>
  )
}

function Tag({ children, color = 'var(--muted)', title }) {
  return (
    <span title={title} style={{
      display: 'inline-flex',
      alignItems: 'center',
      background: 'transparent',
      border: '1px solid var(--border)',
      borderRadius: 4,
      padding: '2px 8px',
      fontSize: '0.71rem',
      fontFamily: 'var(--font-mono)',
      letterSpacing: '0.01em',
      color,
      whiteSpace: 'nowrap',
    }}>
      {children}
    </span>
  )
}

function SourceTag({ children }) {
  return (
    <span style={{
      display: 'inline-flex',
      alignItems: 'center',
      background: 'var(--bg3)',
      border: '1px solid var(--border)',
      borderRadius: 4,
      padding: '2px 8px',
      fontSize: '0.71rem',
      fontFamily: 'var(--font-mono)',
      fontWeight: 500,
      letterSpacing: '0.03em',
      textTransform: 'uppercase',
      color: 'var(--muted)',
      whiteSpace: 'nowrap',
    }}>
      {children}
    </span>
  )
}
