import { useState, useEffect } from 'react'
import { api, uploadResume, fetchSuggestedJobs, sendPhoneOtp, verifyPhoneOtp, resendVerification } from '../api'
import { useAuth } from '../AuthContext'

const PROFICIENCY_LABELS = { 1: 'Beginner', 2: 'Intermediate', 3: 'Advanced' }
const PROFICIENCY_COLORS = { 1: 'var(--muted)', 2: 'var(--yellow)', 3: 'var(--green)' }

// Now scoped to "edit my own profile" — the app used to let anyone list and
// edit *any* user's record here (no auth existed yet). With real login in
// place, the person editing is always the logged-in user, so there's no
// more picker: this opens straight to their own profile.
export default function ProfilePage({ onClose }) {
  const { user, refreshUser } = useAuth()
  const [form, setForm] = useState(formFromUser(user))
  const [userSkills, setUserSkills] = useState([])
  const [allSkills, setAllSkills] = useState([])
  const [saving, setSaving] = useState(false)
  const [view, setView] = useState('edit')         // 'edit' | 'skills'
  const [skillSearch, setSkillSearch] = useState('')
  const [msg, setMsg] = useState(null)
  const [parsingResume, setParsingResume] = useState(false)
  const [suggestions, setSuggestions] = useState([])
  const [loadingSuggestions, setLoadingSuggestions] = useState(false)

  useEffect(() => {
    api.get('/skills').then(setAllSkills).catch(() => {})
    api.get(`/users/${user.id}/skills`).then(setUserSkills).catch(() => {})
  }, [user.id])

  function formFromUser(u) {
    return {
      name: u.name || '', phone: u.phone || '',
      college: u.college || '', graduationYear: u.graduationYear || '',
      resumeUrl: u.resumeUrl || '', githubUrl: u.githubUrl || '', linkedinUrl: u.linkedinUrl || '',
    }
  }

  async function saveProfile() {
    setSaving(true)
    try {
      const payload = { ...form, graduationYear: form.graduationYear ? parseInt(form.graduationYear) : null }
      await api.put(`/users/${user.id}`, payload)
      flash('✅ Profile saved!')
      setView('skills')
    } catch (e) {
      flash('❌ Failed to save: ' + e.message)
    }
    setSaving(false)
  }

  // ─── Resume upload ──────────────────────────────────────────────────────

  async function handleResumeUpload(file) {
    if (!file) return
    setParsingResume(true)
    try {
      // Parses + persists in one call — the account already exists (you're
      // logged in), so this always fills blanks and adds skills directly.
      const result = await uploadResume(user.id, file)
      setForm(f => ({
        ...f,
        phone: f.phone || result.parsed.phone,
        githubUrl: f.githubUrl || result.parsed.githubUrl,
        linkedinUrl: f.linkedinUrl || result.parsed.linkedinUrl,
      }))
      const refreshed = await api.get(`/users/${user.id}/skills`)
      setUserSkills(refreshed)
      flash(`✅ Resume parsed — ${result.skillsAdded} new skill${result.skillsAdded === 1 ? '' : 's'} added`)
      setView('skills')
    } catch (e) {
      flash('❌ ' + e.message)
    }
    setParsingResume(false)
  }

  useEffect(() => {
    if (view === 'skills') {
      setLoadingSuggestions(true)
      fetchSuggestedJobs(user.id, 6)
        .then(setSuggestions)
        .finally(() => setLoadingSuggestions(false))
    }
  }, [view, user.id, userSkills.length])

  async function addSkill(skillId) {
    try {
      const added = await api.post(`/users/${user.id}/skills`, { skillId, proficiency: 1 })
      setUserSkills(us => [...us, added])
    } catch (e) { flash('❌ ' + e.message) }
  }

  async function removeSkill(skillId) {
    try {
      await api.delete(`/users/${user.id}/skills/${skillId}`)
      const refreshed = await api.get(`/users/${user.id}/skills`)
      setUserSkills([...refreshed])
    } catch (e) { flash('❌ ' + e.message) }
  }

  async function updateProficiency(skillId, proficiency) {
    try {
      const updated = await api.put(`/users/${user.id}/skills/${skillId}`, { proficiency })
      setUserSkills(us => us.map(u => u.skill.id === skillId ? updated : u))
    } catch (e) { flash('❌ ' + e.message) }
  }

  function flash(message) {
    setMsg(message)
    setTimeout(() => setMsg(null), 3000)
  }

  const userSkillIds = new Set(userSkills.map(us => us.skill.id))
  const filteredSkills = allSkills.filter(s =>
    s.name.toLowerCase().includes(skillSearch.toLowerCase())
  )

  // Group skills by category
  const grouped = filteredSkills.reduce((acc, s) => {
    const cat = s.category || 'other'
    if (!acc[cat]) acc[cat] = []
    acc[cat].push(s)
    return acc
  }, {})

  return (
    <div style={{
      position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.7)',
      display: 'flex', alignItems: 'center', justifyContent: 'center',
      zIndex: 200, padding: 24,
    }} onClick={onClose}>
      <div style={{
        background: 'var(--bg2)', border: '1px solid var(--border)',
        borderRadius: 16, width: '100%', maxWidth: 680,
        maxHeight: '90vh', overflow: 'hidden', display: 'flex', flexDirection: 'column',
      }} onClick={e => e.stopPropagation()}>

        {/* Header */}
        <div style={{
          display: 'flex', alignItems: 'center', justifyContent: 'space-between',
          padding: '20px 28px', borderBottom: '1px solid var(--border)',
        }}>
          <div style={{ fontFamily: 'var(--font-head)', fontWeight: 700, fontSize: '1.15rem' }}>
            {view === 'edit' ? '✏️ Your Profile' : '🛠 My Skills'}
          </div>
          <div style={{ display: 'flex', gap: 10, alignItems: 'center' }}>
            {view === 'edit' ? (
              <button onClick={() => setView('skills')} style={btnStyle('var(--accent)')}>Manage Skills</button>
            ) : (
              <button onClick={() => setView('edit')} style={btnStyle('var(--muted)')}>← Edit details</button>
            )}
            <button onClick={onClose} style={{ background: 'none', color: 'var(--muted)', fontSize: '1.3rem', border: 'none', cursor: 'pointer' }}>✕</button>
          </div>
        </div>

        {/* Flash message */}
        {msg && (
          <div style={{
            padding: '10px 28px', background: msg.startsWith('✅') ? '#1a2a1a' : '#2a1a1a',
            color: msg.startsWith('✅') ? 'var(--green)' : '#f87171', fontSize: '0.88rem',
          }}>{msg}</div>
        )}

        <div style={{ overflowY: 'auto', flex: 1 }}>

          {/* VIEW: Edit profile form */}
          {view === 'edit' && (
            <div style={{ padding: 28 }}>
              <p style={{ color: 'var(--muted)', fontSize: '0.84rem', marginBottom: 4 }}>
                Signed in as <strong style={{ color: 'var(--text)' }}>{user.email}</strong>
              </p>
              <EmailVerifyStatus verified={!!user.emailVerified} />
              <ResumeDropzone
                parsing={parsingResume}
                hasFile={false}
                onFile={handleResumeUpload}
              />

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 16, marginTop: 20 }}>
                <Field label="Full Name *" value={form.name} onChange={v => setForm(f => ({...f, name: v}))} placeholder="Your name" />
                <div>
                  <Field label="Phone" value={form.phone} onChange={v => setForm(f => ({...f, phone: v}))} placeholder="+91 XXXXX XXXXX" />
                  <PhoneVerifyStatus
                    phone={form.phone}
                    verified={!!(user.phoneVerified && user.phone === form.phone)}
                    onVerified={async () => { await refreshUser(); flash('✅ Phone verified!') }}
                  />
                </div>
                <Field label="College" value={form.college} onChange={v => setForm(f => ({...f, college: v}))} placeholder="Your college" />
                <Field label="Graduation Year" value={form.graduationYear} onChange={v => setForm(f => ({...f, graduationYear: v}))} placeholder="2026" type="number" />
                <Field label="GitHub URL" value={form.githubUrl} onChange={v => setForm(f => ({...f, githubUrl: v}))} placeholder="https://github.com/..." />
                <Field label="LinkedIn URL" value={form.linkedinUrl} onChange={v => setForm(f => ({...f, linkedinUrl: v}))} placeholder="https://linkedin.com/in/..." />
                <Field label="Resume URL" value={form.resumeUrl} onChange={v => setForm(f => ({...f, resumeUrl: v}))} placeholder="https://drive.google.com/..." />
              </div>
              <div style={{ marginTop: 24, display: 'flex', gap: 12 }}>
                <button onClick={saveProfile} disabled={saving || !form.name}
                  style={btnStyle('var(--accent)', true)}>
                  {saving ? 'Saving...' : 'Save Changes'}
                </button>
              </div>
            </div>
          )}

          {/* VIEW: Skills */}
          {view === 'skills' && (
            <div style={{ padding: 28 }}>

              {/* Current skills */}
              {userSkills.length > 0 && (
                <div style={{ marginBottom: 24 }}>
                  <div style={{ fontWeight: 600, marginBottom: 12 }}>Your Skills ({userSkills.length})</div>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                    {userSkills.map(us => (
                      <div key={us.id} style={{
                        display: 'flex', alignItems: 'center', gap: 8,
                        background: 'var(--bg3)', border: '1px solid var(--border)',
                        borderRadius: 20, padding: '4px 12px 4px 4px',
                      }}>
                        <div style={{ display: 'flex', gap: 4 }}>
                          {[1,2,3].map(p => (
                            <button key={p} onClick={() => updateProficiency(us.skill.id, p)} style={{
                              width: 18, height: 18, borderRadius: '50%',
                              background: us.proficiency >= p ? PROFICIENCY_COLORS[p] : 'var(--border)',
                              border: 'none', cursor: 'pointer', padding: 0,
                            }} title={PROFICIENCY_LABELS[p]} />
                          ))}
                        </div>
                        <span style={{ fontSize: '0.82rem', color: 'var(--text)' }}>{us.skill.name}</span>
                        <button onClick={() => removeSkill(us.skill.id)}
                          style={{ background: 'none', color: 'var(--muted)', border: 'none', cursor: 'pointer', fontSize: '0.9rem', lineHeight: 1 }}>
                          ×
                        </button>
                      </div>
                    ))}
                  </div>
                  <div style={{ fontSize: '0.75rem', color: 'var(--muted)', marginTop: 8 }}>
                    Dots: ⚪ beginner · 🟡 intermediate · 🟢 advanced — click to change
                  </div>
                </div>
              )}

              {/* Suggested matching jobs, based on current skills */}
              {(loadingSuggestions || suggestions.length > 0) && (
                <div style={{ marginBottom: 24 }}>
                  <div style={{ fontWeight: 600, marginBottom: 12 }}>🎯 Suggested Matches</div>
                  {loadingSuggestions ? (
                    <div style={{ color: 'var(--muted)', fontSize: '0.82rem' }}>Finding matches…</div>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: 8 }}>
                      {suggestions.map(({ job, score }) => (
                        <a key={job.id} href={job.sourceUrl} target="_blank" rel="noreferrer"
                          style={{
                            display: 'flex', alignItems: 'center', justifyContent: 'space-between',
                            background: 'var(--bg3)', border: '1px solid var(--border)',
                            borderRadius: 8, padding: '10px 14px', textDecoration: 'none',
                          }}
                          onMouseEnter={e => e.currentTarget.style.borderColor = 'var(--accent)'}
                          onMouseLeave={e => e.currentTarget.style.borderColor = 'var(--border)'}
                        >
                          <div style={{ minWidth: 0 }}>
                            <div style={{ color: 'var(--text)', fontWeight: 600, fontSize: '0.86rem', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                              {job.jobTitle}
                            </div>
                            <div style={{ color: 'var(--accent)', fontSize: '0.78rem' }}>{job.companyName}</div>
                          </div>
                          <div style={{
                            flexShrink: 0, marginLeft: 12, fontFamily: 'var(--font-mono)', fontWeight: 700,
                            fontSize: '0.85rem',
                            color: score >= 80 ? 'var(--green)' : score >= 60 ? 'var(--yellow)' : score >= 40 ? 'var(--orange)' : 'var(--red)',
                          }}>
                            {score}%
                          </div>
                        </a>
                      ))}
                    </div>
                  )}
                </div>
              )}

              {/* Search & add skills */}
              <div style={{ fontWeight: 600, marginBottom: 12 }}>Add Skills</div>
              <input
                value={skillSearch}
                onChange={e => setSkillSearch(e.target.value)}
                placeholder="Search skills (Java, React, SQL...)"
                style={{
                  width: '100%', background: 'var(--bg3)', border: '1px solid var(--border)',
                  borderRadius: 9, padding: '8px 14px', color: 'var(--text)', fontSize: '0.88rem',
                  outline: 'none', marginBottom: 16,
                }}
              />

              {Object.entries(grouped).map(([category, catSkills]) => (
                <div key={category} style={{ marginBottom: 16 }}>
                  <div style={{ color: 'var(--muted)', fontSize: '0.72rem', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>
                    {category.replace('_', ' ')}
                  </div>
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 7 }}>
                    {catSkills.map(skill => {
                      const has = userSkillIds.has(skill.id)
                      return (
                        <button key={skill.id} onClick={() => !has && addSkill(skill.id)}
                          style={{
                            background: has ? 'var(--bg3)' : 'transparent',
                            border: `1px solid ${has ? 'var(--green)' : 'var(--border)'}`,
                            color: has ? 'var(--green)' : 'var(--muted)',
                            borderRadius: 20, padding: '4px 12px', fontSize: '0.78rem',
                            cursor: has ? 'default' : 'pointer',
                            transition: 'all 0.15s',
                          }}>
                          {has ? '✓ ' : '+ '}{skill.name}
                        </button>
                      )
                    })}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}

function ResumeDropzone({ parsing, hasFile, onFile }) {
  const [dragOver, setDragOver] = useState(false)
  const inputId = 'resume-upload-input'

  function handleFiles(fileList) {
    const file = fileList?.[0]
    if (file) onFile(file)
  }

  return (
    <div
      onDragOver={e => { e.preventDefault(); setDragOver(true) }}
      onDragLeave={() => setDragOver(false)}
      onDrop={e => { e.preventDefault(); setDragOver(false); handleFiles(e.dataTransfer.files) }}
      style={{
        border: `1.5px dashed ${dragOver ? 'var(--accent)' : 'var(--border)'}`,
        borderRadius: 10,
        padding: '20px',
        textAlign: 'center',
        background: dragOver ? 'var(--bg3)' : 'transparent',
        transition: 'all 0.15s',
      }}
    >
      <input
        id={inputId}
        type="file"
        accept=".pdf,.docx"
        style={{ display: 'none' }}
        onChange={e => handleFiles(e.target.files)}
      />
      <div style={{ fontSize: '1.6rem', marginBottom: 6 }}>📄</div>
      {parsing ? (
        <div style={{ color: 'var(--accent)', fontSize: '0.85rem', fontWeight: 600 }}>Parsing resume…</div>
      ) : (
        <>
          <label htmlFor={inputId} style={{
            color: 'var(--accent)', fontWeight: 600, fontSize: '0.88rem', cursor: 'pointer',
          }}>
            {hasFile ? 'Resume uploaded — upload a different one' : 'Upload your resume'}
          </label>
          <div style={{ color: 'var(--muted)', fontSize: '0.76rem', marginTop: 4 }}>
            or drag a .pdf / .docx here — we'll auto-fill your details and skills
          </div>
        </>
      )}
    </div>
  )
}

function Field({ label, value, onChange, placeholder, type = 'text' }) {
  return (
    <div>
      <label style={{ display: 'block', color: 'var(--muted)', fontSize: '0.75rem', marginBottom: 5, textTransform: 'uppercase', letterSpacing: '0.05em' }}>{label}</label>
      <input type={type} value={value} onChange={e => onChange(e.target.value)} placeholder={placeholder} style={{
        width: '100%', background: 'var(--bg3)', border: '1px solid var(--border)',
        borderRadius: 8, padding: '8px 12px', color: 'var(--text)', fontSize: '0.88rem',
        outline: 'none', boxSizing: 'border-box',
      }}
        onFocus={e => e.target.style.borderColor = 'var(--accent)'}
        onBlur={e => e.target.style.borderColor = 'var(--border)'}
      />
    </div>
  )
}

function btnStyle(color, primary = false) {
  return {
    background: primary ? color : 'transparent',
    color: primary ? 'var(--on-accent)' : color,
    border: `1px solid ${color}`,
    borderRadius: 8, padding: '8px 18px', fontSize: '0.85rem',
    fontWeight: 600, cursor: 'pointer', transition: 'all 0.15s',
  }
}

// Inline phone-verify widget shown under the Phone field. Three states:
// unverified+no code sent yet ("Verify phone" button), code sent (6-digit
// input + Confirm/Resend), already verified (a static badge, no controls).
// Email-verify status shown right under "Signed in as {email}" — before
// this, emailVerified was only ever visible to admins (in the user list),
// never to the user it actually belongs to, and there was no way to
// request a second email if the first failed, landed in spam, or the
// person just missed it. No code to enter here (unlike phone) — the link
// in the email does the verifying, this just triggers a fresh send.
function EmailVerifyStatus({ verified }) {
  const [sending, setSending] = useState(false)
  const [sent, setSent] = useState(false)
  const [error, setError] = useState(null)

  if (verified) {
    return <p style={{ color: 'var(--green)', fontSize: '0.78rem', marginBottom: 16 }}>✅ Email verified</p>
  }

  async function handleResend() {
    setSending(true); setError(null)
    try {
      await resendVerification()
      setSent(true)
    } catch (e) {
      setError(e.message)
    }
    setSending(false)
  }

  return (
    <div style={{ marginBottom: 16 }}>
      {sent ? (
        <p style={{ color: 'var(--green)', fontSize: '0.78rem' }}>✓ Verification email sent — check your inbox.</p>
      ) : (
        <button onClick={handleResend} disabled={sending} style={{
          background: 'none', color: 'var(--yellow)', border: '1px solid var(--yellow)', borderRadius: 6,
          padding: '4px 10px', fontSize: '0.75rem', cursor: sending ? 'default' : 'pointer',
        }}>
          {sending ? 'Sending…' : '⚠ Email not verified — resend link'}
        </button>
      )}
      {error && <p style={{ color: 'var(--red)', fontSize: '0.72rem', marginTop: 4 }}>{error}</p>}
    </div>
  )
}

function PhoneVerifyStatus({ phone, verified, onVerified }) {
  const [otpSent, setOtpSent] = useState(false)
  const [code, setCode] = useState('')
  const [sending, setSending] = useState(false)
  const [verifying, setVerifying] = useState(false)
  const [error, setError] = useState(null)

  if (verified) {
    return <p style={{ color: 'var(--green)', fontSize: '0.78rem', marginTop: 6 }}>✅ Verified</p>
  }

  async function handleSend() {
    if (!phone || phone.trim().length < 8) { setError('Enter a valid phone number first.'); return }
    setSending(true); setError(null)
    try {
      await sendPhoneOtp(phone.trim())
      setOtpSent(true)
    } catch (e) {
      setError(e.message)
    }
    setSending(false)
  }

  async function handleVerify() {
    setVerifying(true); setError(null)
    try {
      await verifyPhoneOtp(code.trim())
      setOtpSent(false)
      setCode('')
      await onVerified()
    } catch (e) {
      setError(e.message)
    }
    setVerifying(false)
  }

  return (
    <div style={{ marginTop: 6 }}>
      {!otpSent ? (
        <button onClick={handleSend} disabled={sending}
          style={{ ...btnStyle('var(--accent)'), padding: '4px 10px', fontSize: '0.75rem' }}>
          {sending ? 'Sending...' : 'Verify phone'}
        </button>
      ) : (
        <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
          <input
            value={code}
            onChange={e => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
            placeholder="6-digit code"
            style={{
              width: 100, background: 'var(--bg3)', border: '1px solid var(--border)',
              borderRadius: 6, padding: '5px 8px', color: 'var(--text)', fontSize: '0.8rem', outline: 'none',
            }}
          />
          <button onClick={handleVerify} disabled={verifying || code.length !== 6}
            style={{ ...btnStyle('var(--green)', true), padding: '4px 10px', fontSize: '0.75rem' }}>
            {verifying ? 'Checking...' : 'Confirm'}
          </button>
          <button onClick={handleSend} disabled={sending}
            style={{ ...btnStyle('var(--muted)'), padding: '4px 10px', fontSize: '0.75rem' }}>
            Resend
          </button>
        </div>
      )}
      {error && <p style={{ color: 'var(--red)', fontSize: '0.72rem', marginTop: 4 }}>{error}</p>}
    </div>
  )
}


