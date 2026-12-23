import MatchScoreBadge from './MatchScoreBadge'

export const daysLeft = d => d ? Math.ceil((new Date(d) - Date.now()) / 86400000) : null
const due = job => { const n = daysLeft(job.deadline); return n === null ? 'No date given' : n <= 0 ? 'Closes today' : `${n} day${n > 1 ? 's' : ''} left` }

export function JobRow({ job, score, active, onClick }) {
  return (
    <button className={`job${active ? ' active' : ''}`} onClick={() => onClick(job)}>
      <span className="job-top"><strong>{job.jobTitle}</strong>{score > 0 && <MatchScoreBadge score={score} />}</span>
      <span>{[job.companyName, job.location].filter(Boolean).join(', ')}</span>
      <span>{[job.stipend, due(job)].filter(Boolean).join(', ')}</span>
    </button>
  )
}

const COLUMNS = [
  ['Next 3 days', 'c1', n => n !== null && n <= 3],
  ['This week',   'c2', n => n > 3 && n <= 7],
  ['Later',       'c3', n => n > 7],
  ['No date given', 'c4', n => n === null],
]

export function DeadlineBoard({ jobs, total, scores, onOpen }) {
  const groups = COLUMNS.map(([label, cls, test]) => [label, cls, jobs.filter(j => test(daysLeft(j.deadline)))])
  const week = groups[0][2].length + groups[1][2].length
  return (
    <section className="deadlines">
      <h1>{week} role{week === 1 ? '' : 's'} close this week</h1>
      {total > jobs.length && <p>Showing {jobs.length} of {total} listings. Filter to narrow them down.</p>}
      <div className="columns">
        {groups.map(([label, cls, list]) => (
          <div key={cls} className={`column ${cls}`}>
            <h2>{label}<span>{list.length}</span></h2>
            {list.sort((a, b) => (daysLeft(a.deadline) ?? 0) - (daysLeft(b.deadline) ?? 0))
              .map(j => <JobRow key={j.id} job={j} score={scores[j.id]} onClick={onOpen} />)}
            {!list.length && <p>Nothing here right now.</p>}
          </div>
        ))}
      </div>
    </section>
  )
}
