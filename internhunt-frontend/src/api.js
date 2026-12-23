const BASE = '/api'
const TOKEN_KEY = 'internhunt_token'

// ─── Auth token storage ─────────────────────────────────────────────────────────
// Kept in localStorage so a login survives a page reload.

export function getToken()        { return localStorage.getItem(TOKEN_KEY) }
function setToken(token)   { localStorage.setItem(TOKEN_KEY, token) }
function clearToken()      { localStorage.removeItem(TOKEN_KEY) }

function authHeaders() {
  const token = getToken()
  return token ? { Authorization: `Bearer ${token}` } : {}
}

// ─── Generic fetch helpers ─────────────────────────────────────────────────────

async function request(method, path, body) {
  const opts = {
    method,
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
  }
  if (body !== undefined) opts.body = JSON.stringify(body)
  const res = await fetch(BASE + path, opts)
  if (res.status === 401) clearToken() // token expired/invalid — drop it so the UI can prompt login again
  if (!res.ok) {
    let msg = `HTTP ${res.status}`
    try { const j = await res.json(); msg = j.error || j.message || msg } catch {}
    throw new Error(msg)
  }
  if (res.status === 204) return null
  return res.json()
}

export const api = {
  get:    (path)        => request('GET',    path),
  post:   (path, body)  => request('POST',   path, body),
  put:    (path, body)  => request('PUT',    path, body),
  delete: (path)        => request('DELETE', path),
}

// ─── Auth ─────────────────────────────────────────────────────────────────────

export async function register(name, email, password) {
  const data = await api.post('/auth/register', { name, email, password })
  setToken(data.token)
  return data.user
}

export async function login(email, password) {
  const data = await api.post('/auth/login', { email, password })
  setToken(data.token)
  return data.user
}

export function logout() {
  clearToken()
}

export async function fetchMe() {
  return api.get('/auth/me')
}

export async function forgotPassword(email) {
  return api.post('/auth/forgot-password', { email })
}

export async function resetPassword(token, newPassword) {
  return api.post('/auth/reset-password', { token, newPassword })
}

export async function verifyEmail(token) {
  return api.get(`/auth/verify-email?token=${encodeURIComponent(token)}`)
}

export async function resendVerification() {
  return api.post('/auth/resend-verification')
}

export async function sendPhoneOtp(phone) {
  return api.post('/auth/phone/send-otp', { phone })
}

export async function verifyPhoneOtp(code) {
  return api.post('/auth/phone/verify-otp', { code })
}

// ─── Jobs ─────────────────────────────────────────────────────────────────────

export async function fetchJobs({
  page = 0, size = 20, search = '', source = '', type = '', remote = null, paid = null, category = '', location = '', featured = false
} = {}) {
  const params = new URLSearchParams({ page, size })
  if (search)          params.set('search', search)
  if (source)          params.set('source', source)
  if (type)            params.set('type', type)
  if (remote !== null) params.set('remote', remote)
  if (paid !== null)   params.set('paid', paid)
  if (category)        params.set('category', category)
  if (location)        params.set('location', location)
  if (featured)        params.set('featured', 'true')
  const res = await fetch(`${BASE}/jobs?${params}`)
  if (!res.ok) throw new Error('Failed to fetch jobs')
  return res.json()
}

export async function fetchLocations(limit = 15) {
  const res = await fetch(`${BASE}/jobs/locations?limit=${limit}`)
  if (!res.ok) throw new Error('Failed to fetch locations')
  return res.json()
}

// ─── Stats ────────────────────────────────────────────────────────────────────

export async function fetchStats() {
  return api.get('/stats')
}

// ─── Scrapers ─────────────────────────────────────────────────────────────────

export async function triggerScraper(source) {
  return api.post(`/scraper/run/${source}`)
}

export async function triggerAllScrapers() {
  return api.post('/scraper/run-all')
}
export async function fetchScraperHealth() {
  return api.get('/scraper/health')
}

// ─── Skill matching (Phase 2 — offline keyword extractor + scoring) ───────────

// Batch match scores for job-card badges. Returns { [jobId]: score }; score -1 = no data yet.
export async function fetchMatchScores(jobIds, userId) {
  if (!jobIds || jobIds.length === 0 || !userId) return {}
  return api.get(`/match/${userId}/scores?jobs=${jobIds.join(',')}`).catch(() => ({}))
}

// Suggested job profiles — the user's best-matching active listings, ranked
// by the same skill-match score used on job cards.
export async function fetchSuggestedJobs(userId, limit = 10) {
  if (!userId) return []
  return api.get(`/match/${userId}/suggestions?limit=${limit}`).catch(() => [])
}

// ─── Resume upload ──────────────────────────────────────────────────────────────

// Parse + persist against an existing user: fills blank profile fields,
// caches resume text, and adds any newly-recognized skills. Requires auth —
// it's writing to a specific user's record.
export async function uploadResume(userId, file) {
  const formData = new FormData()
  formData.append('file', file)
  const res = await fetch(`${BASE}/users/${userId}/resume`, { method: 'POST', body: formData, headers: authHeaders() })
  const data = await res.json().catch(() => ({}))
  if (res.status === 401) clearToken()
  if (!res.ok) throw new Error(data.error || 'Failed to upload resume')
  return data
}

// ─── Applications ─────────────────────────────────────────────────────────────

export async function createApplication(data) {
  return api.post('/applications', data)
}

// ─── Notifications ────────────────────────────────────────────────────────────

export async function fetchUnreadNotifications(userId) {
  return api.get(`/notifications/user/${userId}/unread`)
}

// ─── Saved searches / alerts ───────────────────────────────────────────────────

export async function fetchSavedSearches(userId) {
  return api.get(`/saved-searches/user/${userId}`)
}
export async function createSavedSearch(userId, filters) {
  return api.post('/saved-searches', { userId, ...filters })
}
export async function deleteSavedSearch(id) {
  return api.delete(`/saved-searches/${id}`)
}

// ─── Scam Reports ─────────────────────────────────────────────────────────────

export async function reportScam({ companyName, sourceUrl, reason }) {
  return api.post('/scam-reports', { companyName, sourceUrl, reason })
}

// ─── Admin ─────────────────────────────────────────────────────────────────────
// Every call here 403s unless the logged-in user has the ADMIN role — see
// AdminController and SecurityConfig's "/api/admin/**" rule.

export async function fetchAdminUsers()       { return api.get('/admin/users') }
export async function fetchAdminScamReports() { return api.get('/admin/scam-reports') }
export async function dismissScamReport(id)   { return api.delete(`/scam-reports/${id}`) }
export async function updateScamReportSeverity(id, severity) {
  return api.put(`/admin/scam-reports/${id}/severity`, { severity })
}
export async function moderateJobStatus(jobId, status) {
  return api.put(`/admin/jobs/${jobId}/status`, { status })
}
