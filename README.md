# InternHunt

A full-stack internship/job aggregation and tracking platform. Scrapes
listings from 13 sources, dedups the same posting across sources, tracks
applications through a pipeline, flags scam postings, sends deadline
reminders, and scores how well your skills match a job — all without
calling a single paid or external AI API.

Has real multi-user auth (JWT), password reset + email verification,
saved-search alerts, and basic admin/moderation tooling on top of the
scraping core.

Built solo, 1st year B.Tech CSE.

**Stack:** Java 21 · Spring Boot 3.3 · MySQL · React 18 + Vite · Docker

---

## What's actually in this repo

### Job listings
- CRUD + paginated search with filters (source, listing type, remote) - `GET /api/jobs`
- React dashboard: cards with match-score badges, modal detail view, filtering UI
- Filter sidebar mixes controls deliberately, not uniformly: **Source** (10 options) and **City** (dynamic, often 10+) are `<select>` dropdowns — a wrapping row of that many chips cost more clicks and more vertical space than one dropdown does. **Remote/Pay/Field/Companies** (2-3 options each) stay as chips on purpose — a chip there is one click, a dropdown is always "open, then select," so converting those would've added clicks in the name of "fewer clicks."
- `Dialog.jsx` (`PromptModal`/`ConfirmModal`) replaces the app's only two native browser dialogs — `window.prompt()` for naming a saved alert, `confirm()` for deleting a tracked application — with styled overlays matching the rest of the app instead of an unstyled OS dialog breaking the visual consistency. Found a real bug while building this: the backdrop click handler didn't stop event propagation, so dismissing the dialog would also bubble up and close whatever modal it was nested inside (e.g. cancelling the delete-confirmation inside Application Tracker would close the whole tracker too) — fixed before it shipped, not after.
- "Track Application" in the job modal used to be hidden entirely for logged-out visitors (`{userId && (...)}`) instead of following the same `requireAuth` pattern as every other personal-feature button (Alerts, Notifications, etc.) — a logged-out visitor had no way to even discover the feature existed. Now it always renders and prompts login on click, consistent with the rest of the app.
- "Extract now" in the AI Match tab used to call `window.location.reload()` after re-extracting skills — a full page reload to update one small panel, throwing away scroll position and anything else open on the page. Now it just refetches that panel's own data.
- Empty state ("No listings found") now offers an inline "Clear all filters" button when filters/search are the likely cause, instead of just telling you to go do it yourself in the sidebar.
- Card density toggle (Comfortable/Compact), persisted in `localStorage`. Compact drops the description preview and shrinks the title to one line — the two biggest space costs on a card — so more listings fit on screen at once for anyone scanning a lot of postings.
- Results grid fades in (`resultsFadeIn`, 0.3s) when replacing the loading skeleton or switching pages/density, instead of an abrupt swap.

### Scrapers

All 13 sources are wired up and run automatically. Naukri, Indeed, and
Wellfound were broken (SPA migrations broke the old HTML-parsing approach)
and stayed that way for a while — each has since been rewritten to read the
underlying JSON the site actually serves instead of parsing rendered HTML
that no longer contains the data. None of the three fixes involve defeating
active bot-detection (no CAPTCHA-solving, no header/TLS spoofing beyond a
normal browser User-Agent, no proxy rotation) — same technique the other
working scrapers already use, just aimed at the right place in each page.

| Source | Method | Status | Notes |
|---|---|---|---|
| Unstop | Internal API | Active | |
| Internshala | Jsoup | Active | |
| HackerNews | Jsoup | Active | Thread ID configurable via `scraper.hackernews.thread-id` |
| Reddit | OAuth2 API | Active | Requires `scraper.reddit.client-id` + `client-secret` in application.properties. Scans r/IndiaCSCareerQuestions, r/india, r/cscareerquestions for hiring posts + auto-flags scam reports |
| 20 company career pages | Jsoup | Active | Google, Microsoft, Amazon, Flipkart, Swiggy, Zomato, Razorpay, CRED, Meesho, PhonePe, Paytm, Ola, Zepto, BrowserStack, Freshworks, Zoho, Infosys, TCS, Wipro, Accenture |
| Engineering blogs (RSS) | ROME | Active | Netflix, Uber, Airbnb, Spotify, Stripe, GitHub, Razorpay, Swiggy. Filters every post for hiring-related keywords - a post titled "How we rewrote our caching layer" gets skipped |
| LinkedIn | Jsoup | Active | Confirmed working - 50 jobs on first run. Descriptions are null (LinkedIn guest pages don't expose full text without login). Was fully working but never actually added to the scheduler despite a comment claiming it was — fixed, see Scheduled automation below |
| RemoteOK | Public JSON API | Active | Official `remoteok.com/api` endpoint |
| Arbeitnow | Public JSON API | Active | Official Arbeitnow Job Board API |
| We Work Remotely | RSS (per-category) | Active | Pulls from multiple category feeds (full-stack, back-end, front-end, etc.) |
| Naukri | Internal JSON API | Active | Naukri's SPA populates itself by calling `naukri.com/jobapi/v3/search` with two identifying headers (`appid`, `systemid`) — no auth required. Reads that directly instead of the empty HTML shell Jsoup used to get |
| Indeed | `window._initialData` parser | Active | Indeed server-renders a full JSON blob (GraphQL response) into every page even though the visible cards need JS to build — reads that blob directly. Balanced-brace parsing, not regex, since the blob is too large/nested for that to be reliable |
| Wellfound | `__NEXT_DATA__` parser | Active, unreliable | Wellfound moved to Next.js behind DataDome + Cloudflare. Reads the `__NEXT_DATA__` script blob every Next.js page serializes, the same general technique used for Indeed — but DataDome can still block the request outright, in which case this returns an empty list and logs clearly rather than pretending it worked. `ScraperHealthService`'s 2-consecutive-empty-runs threshold is exactly the mechanism meant to catch this if it starts happening consistently, not a gap to fix separately |

`POST /api/scraper/run/{source}` to trigger one manually, `POST /api/scraper/run-all` for every active one. Listings are deduped both on `source_url` before insert and cross-source via `normalizedKey` — the same posting found on two different sites merges into one card with a "+N more sources" tag instead of showing twice.

> **Note on Reddit:** Reddit killed unauthenticated API access in 2023.
> The scraper uses the app-only OAuth2 flow. Register a free app at
> https://www.reddit.com/prefs/apps (type: script), then add
> `scraper.reddit.client-id` and `scraper.reddit.client-secret` to your
> `application.properties`. Without these, the scraper logs a clear warning
> and skips gracefully - it doesn't crash the scheduler.

### Scheduled automation (`SchedulerConfig`)
- **6 AM & 6 PM daily** - runs all 13 sources: unstop/internshala/hackernews/reddit/company_careers/rss_blogs/remoteok/arbeitnow/weworkremotely/linkedin/naukri/indeed/wellfound. (LinkedIn was fully working but never actually got added to this method despite a comment claiming it was — fixed. Naukri/Indeed/Wellfound were excluded here while genuinely broken; now that they're fixed, excluding them had no remaining justification.)
- **8 AM daily** - scans for jobs closing within 3 days, creates a notification per affected user, deduped so the same (user, job) pair doesn't get notified again within 20 hours
- **Midnight daily** - marks `ACTIVE` jobs past their deadline as `EXPIRED`

### Scraper health monitoring
- `ScraperHealthService` flags a source unhealthy after 2 consecutive runs that either failed or returned 0 results — catches a scraper silently going stale after a target site changes its markup
- Warns loudly in the server console the moment a source trips the threshold; `GET /api/scraper/health` feeds a ⚠ badge per source in the UI
- No email/SMS alerting yet — surfaces via console log + UI badge only

### Saved-search alerts
- `SavedSearch` entity — save a filter combination (keyword/source/type/remote), matched against every new listing as it comes in
- Matches create a `Notification`, surfaced in the same `NotificationsPanel` as deadline reminders
- Management UI lives in the header

### Auth, accounts, and admin
- JWT login/register (`AuthController`), passwords hashed with BCrypt
- Ownership checks on every user-scoped resource (`SavedSearch`, `User`, `Notification`, `Application`, `UserSkill`, `Matching`) — each request's JWT identity is checked against the resource owner server-side, not trusted from a client-supplied `userId`
- Password recovery + email verification — real token generation/expiry/validation; see **Email delivery** below for what actually sends the link
- `role` field (`USER`/`ADMIN`) on every user — the first account ever registered auto-promotes to `ADMIN` (the only bootstrap path; no UI yet to change a role after that, it's DB-only by design for now)
- `AdminController` — scam-report review queue, full user list, job-status moderation

### Admin mode
A genuinely separate full page (`/admin`, `AdminDashboard.jsx`), not a modal drawer bolted onto the consumer job board — the point was an actual distinct mode, not just gating an extra button. Three tabs:
- **Scam reports** — review queue + dismiss (existing).
- **Users** — read-only list, verified-email badge, admin badge. No role-change control on purpose (see the `role` bullet above — that's DB-only by design for now, so a button here would just fail against the backend).
- **Job moderation** — search active listings, set status to `CLOSED`/`EXPIRED`/`INVALID`. **This tab didn't exist at all before** — `PUT /api/admin/jobs/{id}/status` was already live on the backend with zero frontend UI to use it. Reuses the public job-search endpoint, which only ever returns `ACTIVE` listings — so there's no "undo" search once something's moderated off `ACTIVE`, a known limitation stated in the UI itself, not hidden.

Admins land in `/admin` automatically once per session on first hitting `/` (not on every navigation back to the board — a ref guard prevents re-triggering, so an admin can still browse listings normally afterward). Same as ever: this client-side gate is a UX convenience — the actual security boundary is `SecurityUtils.isAdmin()` on every `/api/admin/**` request, checked independently on the backend regardless of what the frontend renders.

### Fixed: profile save silently wiping unrelated fields
`PUT /api/users/{id}` used to take the whole `User` entity straight from the request body and persist it as-is. Since the frontend profile form only ever sends `{name, phone, college, graduationYear, resumeUrl, githubUrl, linkedinUrl}`, every field a freshly-deserialized `User()` defaults to — `role`, `emailVerified`, `phoneVerified`, `resumeText`, `verificationToken`, `resetToken` — got silently reset on **every single profile save**, because JPA's `save()` does a full-row `UPDATE` from the entity's in-memory fields, not a partial patch. **An admin clicking "Save Changes" on their own profile was demoting themselves to USER every time.** Found while building phone verification (which would've inherited the same bug for `phoneVerified`), not something that was already on a known-gaps list. Fixed by switching to a dedicated `UpdateProfileRequest` DTO containing only the editable fields, loading the existing entity, and patching just those onto it — structurally prevents this class of bug from recurring for any future field, since a field that isn't in the DTO can't accidentally get touched. Covered by `UserControllerTest`.

### Rate limiting
- `RateLimitFilter` — per-IP sliding-window limiter, runs before JWT auth so a throttled request never even reaches the DB
- Auth endpoints get tight, endpoint-specific limits (the ones a brute-force/credential-stuffing/spam attempt would actually hit): login 8/15min, register 5/hour, forgot-password 5/hour, reset-password 10/hour, resend-verification 5/hour, phone OTP send 5/hour, phone OTP verify 10/15min, scam-report submission 10/hour. Everything else shares one general 200/min-per-IP limit against obvious scripted abuse.
- Rules are method-scoped (POST-only for all of the above), not just path-prefix — `/api/scam-reports` is also the prefix for `/check` and `/search`, both high-frequency reads (`JobModal` calls `/check` on every job viewed), so a path-only match would've throttled normal browsing under the same small budget meant for report submissions. Caught this before it shipped, not after.
- In-memory, no new dependency (bucket4j/resilience4j weren't added — same hand-rolled approach as the JWT/encryption code, kept deliberately dependency-light). Toggle with `app.rate-limit.enabled` / `RATE_LIMIT_ENABLED` if it ever needs to be switched off.
- **Real limitation, not glossed over:** state is per-JVM-instance. Fine for the current single-container deployment; if this ever runs as multiple replicas behind a load balancer, each instance enforces its own independent budget instead of one shared global limit — would need Redis or similar to fix properly.
- IP is read from `X-Forwarded-For` if present, else the raw socket address — trusts that header at face value, which is fine with no reverse proxy in front of it today but would need a proxy that overwrites (not appends to) that header before this is exposed directly to the internet through one.

### Email delivery
- `EmailService` interface, two implementations selected via `app.email.provider`:
  - `console` (default) — logs the verification/reset link to the server console. No credentials needed, this is what runs out of the box.
  - `smtp` — sends real HTML email via Spring's `JavaMailSender`. Set `EMAIL_PROVIDER=smtp` plus `SMTP_HOST` / `SMTP_USERNAME` / `SMTP_PASSWORD` / `EMAIL_FROM` env vars. Works with Gmail (app password), SendGrid/Postmark/SES SMTP relays, or any standard SMTP host — see `SmtpEmailService`'s class comment for provider-specific notes.
- SMTP failures are logged, not thrown — a flaky mail provider doesn't turn a registration request into a 500
- **Fixed a real gap:** `SmtpEmailService`'s class comment claimed a failed send was fine because "the user can retry (resend verification email)" — but that endpoint didn't exist anywhere, and `emailVerified` status was only ever visible to admins (in the user list), never to the user it belongs to. If the initial email failed, landed in spam, or the link expired out of habit, there was no self-service recovery — permanently unverified with no way to fix it. Added `POST /api/auth/resend-verification` (issues a fresh token, invalidating the old one) and a status/resend widget in `ProfilePage`, mirroring what phone verification already had.

### Phone verification
- `SmsService` interface, mirroring `EmailService`'s pattern, selected via `app.sms.provider`:
  - `console` (default) — logs the 6-digit OTP to the server console. No credentials needed.
  - `twilio` — sends a real SMS via Twilio's REST API using plain `java.net.http.HttpClient`, no Twilio SDK dependency added. Set `SMS_PROVIDER=twilio` plus `TWILIO_ACCOUNT_SID` / `TWILIO_AUTH_TOKEN` / `TWILIO_FROM_NUMBER`. Trial Twilio accounts can only text numbers you've manually verified in their console first — see `TwilioSmsService`'s class comment.
- `PhoneVerificationService` — generates a 6-digit OTP, stores a BCrypt hash of it (same `PasswordEncoder` as login) with a 10-minute expiry, not the code itself
- `POST /api/auth/phone/send-otp` / `POST /api/auth/phone/verify-otp` — both require auth (phone verification attaches to an existing logged-in account, unlike email verification's pre-login link), both rate-limited (5/hr send, 10/15min verify — unthrottled OTP-send is a free SMS-bombing tool, and a 6-digit code is guessable if verify attempts aren't capped)
- Changing your phone number resets `phoneVerified` to false — verifying one number shouldn't silently carry over to whatever number you type next
- Frontend: inline widget under the Phone field in `ProfilePage` (send code → enter code → confirm), no separate page/modal needed
- **Known gap:** no full end-to-end test for this flow — the OTP is only observable via server logs (`ConsoleSmsService`), not the HTTP response, so a black-box integration test can't complete a real verify without scraping logs. `PhoneVerificationServiceTest` covers the actual logic (hashing, expiry, wrong-code, never-requested) directly instead.

### Resume text encryption at rest
- Full extracted resume text (`User.resumeText`) is encrypted in the database with AES-256-GCM via a JPA `AttributeConverter` (`EncryptedStringConverter`) — reads/writes stay plain Java `String`s everywhere else in the codebase, only the DB column is ciphertext
- Key comes from `app.encryption.key` / `RESUME_ENCRYPTION_KEY` (base64, must decode to exactly 32 bytes) — a fixed, clearly-labeled dev-only key ships by default so local setup needs zero config; **override it in any real deployment**
- No key-rotation tool yet — changing the key after real resumes exist makes that data permanently unreadable

### Scam reporting
- Reddit scraper auto-flags companies mentioned in scam/fraud posts, writing directly via the repository (bypasses the HTTP API entirely) with severity `warning` or `confirmed_scam` based on its own keyword heuristic
- `JobModal` checks `GET /api/scam-reports/check?company=...` and shows a warning banner if the company has been flagged
- **User-submitted reports, and a real fix along the way:** `POST /api/scam-reports` used to take a raw `ScamReport` entity straight from the request body and save it as-is — any logged-in user (a free registration) could set `severity=confirmed_scam` directly, live immediately, no review step, no rate limit, no duplicate check. Nothing in the frontend called it, so this was security-through-obscurity, not an actual control — anyone with `curl` and an account could've defamed a real company with a fake "Confirmed Scam" banner. Fixed: user submissions now go through `ScamReportService.submitUserReport`, which structurally can't accept a client-supplied severity (the method signature doesn't take one) — every user report starts at `warning`. Escalating to `confirmed_scam` is admin-only, via `PUT /api/admin/scam-reports/{id}/severity` (`AdminDashboard`'s "Confirm scam" button), after an actual human looks at it. Also added: a real "🚩 Report this company as a scam" flow in `JobModal` (previously nonexistent — the endpoint existed but nothing let a user reach it), a per-user duplicate check (can't report the same company twice), and a rate limit (10/hr per IP, method-scoped to POST only so it doesn't throttle the much more frequent `/check` reads every job card triggers)

### Skill matching (Phase 2 - no AI, fully offline)
- `KeywordSkillExtractor` - matches job descriptions against a static ~116-skill
  catalog (languages, frameworks, databases, cloud, devops, tools, AI/ML,
  security, soft skills). Splits mandatory vs. optional by detecting
  "nice to have / preferred / bonus" sections in the text. Runs `@Async`
  after every scrape.
- `SkillCatalog.ALIASES` - a synonym layer on top of the catalog: "JS" ->
  JavaScript, "K8s" -> Kubernetes, "Postgres" -> PostgreSQL, "GCP" ->
  Google Cloud Platform, "nodejs"/"vuejs"/"nextjs" (no dot) -> their
  canonical dotted names, and about 20 more. Before this, a resume or job
  description using any of these common real-world spellings got zero
  credit for that skill - not a scoring nuance, a straight-up false
  negative, since the catalog only ever recognized its own exact
  canonical spelling. This is closing that gap, not adding an LLM - still
  plain word-boundary regex, just against more input variations. `GCP`
  used to be a separate catalog entry from `Google Cloud Platform`
  (meaning the two could never match each other); it's an alias now.
  **Known gap:** any `Skill` row already in a live database from before
  this change (e.g. an existing "GCP" skill tagged on a user or job) keeps
  its old identity - there's no migration here to merge historical rows,
  only new extractions benefit.
- `MatchingService` - deterministic scoring: mandatory skill = 10pts, optional
  = 3pts, score = earned/total x 100. No ML model, no embeddings, no LLM calls.
  A user one proficiency level below a skill's minimum now earns half credit
  instead of the same zero as not having the skill at all (mandatory skills
  still don't count toward `meetsRequirements` on a partial match - this
  only softens the score, not the pass/fail signal). `SkillMatch.partial`
  flags which matches were full vs. partial; the summary text and the "You
  have" panel on the frontend show them differently (amber, not green).
- `GET /api/match/{userId}/{jobId}` - full breakdown (matched / missing / bonus skills)
- `GET /api/match/{userId}/scores?jobs=1,2,3` - batch scores for card badges
- `POST /api/skills/extract/{jobId}` / `POST /api/skills/backfill` - manual re-run
- Frontend: color-coded SVG ring badge on every job card, "AI Match" tab in the job modal with the full skill breakdown

### Profile, skills, and application tracking
- `ProfilePage` - edit your own profile (resume/GitHub/LinkedIn URLs, college, graduation year), manage skills with a 1-3 proficiency level. Reworked from an earlier "pick any user" screen (a real IDOR-style hole) into "edit my own profile," enforced by the ownership checks noted above
- `ApplicationTracker` - pipeline view: `pending -> applied -> rejected -> selected`. "+ Track Application" button right in the job modal
- `NotificationsPanel` - unread tracking, fed by the deadline scheduler and saved-search alerts above

### Testing
- Unit tests: `JwtServiceTest` (token issuance/validation/tampering/expiry), `EncryptedStringConverterTest` (round-trip, random-IV uniqueness, tamper detection, null handling), `SlidingWindowRateLimiterTest` (limit enforcement, per-key independence, sliding-window expiry, stale-entry eviction), `SkillCatalogTest` (alias/synonym matching, the CV/Computer-Vision false-positive guard, the GCP consolidation), `MatchingServiceTest` (full vs. partial vs. no credit, summary counts), `PhoneVerificationServiceTest` (hashing, expiry, wrong-code, never-requested), `UserControllerTest` (the profile-save field-wipe regression, phone-change resets verification, ownership check), `AdminControllerTest` and `ScamReportControllerTest` (every admin-gated endpoint actually rejects non-admins and unauthenticated requests; the scam-report lockdown specifically — a user submission can never carry a client-supplied severity, duplicates get a 409), `ScamReportServiceTest` (user reports always start at `warning`, admin escalation works, escalating a nonexistent report fails cleanly), `AuthControllerTest` (resend-verification issues a fresh token and skips already-verified users) — none need a Spring context or DB, all deterministic
- Integration tests: `SavedSearchOwnershipIT` (proves cross-user ownership checks are actually enforced, not just present in the code), `RateLimitFilterIT` (proves the limiter is really wired into the live request path and that different IPs get independent budgets)
- Rate limiting is disabled by default in test config (`app.rate-limit.enabled=false`) so unrelated integration tests that legitimately register/login several times aren't throttled by sharing the test runner's IP — `RateLimitFilterIT` turns it back on for itself via `@TestPropertySource`
- Coverage is still thin — this is a start on the highest-risk areas (auth token handling, at-rest encryption, cross-user data access, brute-force protection, skill matching, profile updates, admin-gating, user-generated content), not comprehensive. Scraper parsing and most controllers have no tests yet.

### CI/CD
- GitHub Actions workflow (`.github/workflows/ci.yml`) on every push/PR to `master`
- Backend job: spins up MySQL 8.0, loads `schema.sql` + `seed.sql`, runs the full `mvn test` suite against a real DB
- Frontend job: `npm ci` + `npm run build`

### Deployment
- `Dockerfile` (backend) + `internhunt-frontend/Dockerfile` + `docker-compose.yml`
- MySQL container auto-initializes from `src/main/resources/schema.sql` (real DDL) then `src/main/resources/db/seed.sql` (registers all 13 sources) — but only once, the first time the `mysql_data` volume is created (see troubleshooting note below)
- `ddl-auto=update` (see the comment on that setting in `application.properties`) — `docker-compose.yml` used to hardcode this back to `validate` via `SPRING_JPA_HIBERNATE_DDL_AUTO`, which silently overrode the properties-file default (env vars win) and defeated the whole point of that setting. Fixed; if you're on an older copy of this file, that's why "update the config" didn't seem to help.

**Troubleshooting: `Schema-validation: missing column [x] in table [y]` on startup.** This means MySQL's data directory already existed with an older table shape when the container last started — `docker-entrypoint-initdb.d` scripts (`schema.sql`/`seed.sql`) only run once, against a truly empty volume, so a schema change made after your volume was created never gets applied to it. With `ddl-auto=update` in place, a fresh `docker compose up` should now patch the existing tables automatically going forward. If you still see this (e.g. on a volume from before that fix), the reliable fix is `docker compose down -v && docker compose up --build` — `-v` removes the named volume so `schema.sql` runs fresh. Only do this if you don't need the existing data; there's no migration tool here (Flyway/Liquibase) tracking versioned changes, so `update`'s auto-migration is a convenience for solo dev iteration, not a substitute for one — see the Roadmap.

---

## Running locally

```bash
# Backend (set DB credentials as env vars - never hardcode them)
export DB_PASSWORD=your_password
./mvnw spring-boot:run

# Frontend
cd internhunt-frontend
npm install
npm run dev
```

Or `docker compose up --build` with `DB_PASSWORD` set - the DB container
self-initializes from `schema.sql` + `db/seed.sql` on first run.

`application.properties` is gitignored. Copy the template below into
`src/main/resources/application.properties` and fill in your values —
everything has a working default except the DB password, so this runs
out of the box for local dev:

```properties
spring.application.name=internhunt
server.port=${PORT:8080}
spring.task.scheduling.pool.size=2

spring.datasource.url=${DB_URL:jdbc:mysql://localhost:3306/internhunt}
spring.datasource.username=${DB_USER:root}
spring.datasource.password=${DB_PASSWORD:}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=false
spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.MySQLDialect
spring.jpa.open-in-view=false

spring.sql.init.mode=always
spring.sql.init.continue-on-error=false

app.cors.allowed-origins=${CORS_ORIGINS:http://localhost:5173,http://localhost:5174}

scraper.hackernews.thread-id=47975571
scraper.reddit.client-id=${REDDIT_CLIENT_ID:}
scraper.reddit.client-secret=${REDDIT_CLIENT_SECRET:}

# JWT — override JWT_SECRET before deploying anywhere real
app.jwt.secret=${JWT_SECRET:dev-only-insecure-secret-change-me-before-deploying-1234567890}
app.jwt.expiration-ms=${JWT_EXPIRATION_MS:604800000}
app.frontend-url=${FRONTEND_URL:http://localhost:5173}

# Email — "console" just logs verification/reset links, zero config.
# Set EMAIL_PROVIDER=smtp + the SMTP_* vars to send real mail.
app.email.provider=${EMAIL_PROVIDER:console}
app.email.from=${EMAIL_FROM:noreply@internhunt.app}
spring.mail.host=${SMTP_HOST:}
spring.mail.port=${SMTP_PORT:587}
spring.mail.username=${SMTP_USERNAME:}
spring.mail.password=${SMTP_PASSWORD:}

# Resume text encryption key (AES-256, base64, 32 bytes decoded).
# Fixed dev-only default below — override RESUME_ENCRYPTION_KEY for
# anything real: openssl rand -base64 32
app.encryption.key=${RESUME_ENCRYPTION_KEY:MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=}
```

After the backend is up, run `POST /api/skills/backfill` once to extract
skills for any jobs already in the DB. The first account you register
through `POST /api/auth/register` becomes the admin account.

---

## Honest gaps / not yet built

- **No SMTP provider configured by default** - email delivery works (`SmtpEmailService`) but ships pointed at the console-logging stub until you set `EMAIL_PROVIDER=smtp` + credentials. Nobody can actually receive a verification/reset email until that's done.
- **No key-rotation tool for resume encryption** - `resumeText` is encrypted at rest, but there's no re-encryption/rotation path. Change the key after real data exists and that data is gone for good.
- **No UI to change a user's role** - the first registered account auto-promotes to admin; every promotion after that is DB-only by design, no admin panel for it yet.
- **Reddit scraper needs API credentials** - the OAuth2 flow is fully implemented but requires a free Reddit app registration to activate. Without credentials it skips gracefully with a console warning.
- **Wellfound is inherently less reliable than the other 12 sources** - not a bug, a property of relying on DataDome/Cloudflare not flagging the request that particular run. `ScraperHealthService` will flag it with the same ⚠ badge any other source gets after 2 consecutive empty runs — treat that badge on Wellfound specifically as "check if this needs attention," not as evidence something's broken in the code.
- **No legal review of scraping ToS** - LinkedIn/Naukri/Indeed all prohibit scraping in their terms; this is a real risk once/if this is monetized, not just a hypothetical.
- **Rate limiting is in-memory, single-instance only** - see the "Rate limiting" section above. Fine for the current one-container deployment, needs a shared store (Redis) before running multiple backend replicas.
- **Test coverage is thin, not absent** - JWT handling, resume encryption, and the saved-search ownership fix now have real tests. Matching/scoring, scraper parsing, and most controllers still don't.
- **No performance SLAs or data-retention policy** - fine for a solo project at this stage, not fine to skip before real users' data is involved.
- **Docker production hardening** - current setup is fine for local dev, not hardened for a real production server.

## Roadmap

- Wire a real SMTP provider in whatever environment this actually deploys to
- Admin UI for role changes
- Reddit OAuth credentials (needs a Reddit account that can register an app)
- Redis-backed rate limiting if this ever runs as more than one backend instance
- A real migration tool (Flyway/Liquibase) instead of `ddl-auto=update` + a hand-maintained `schema.sql` — works fine for one actively-iterated dev database, but has no version history and won't handle a rename/drop cleanly
- Docker production hardening
- Legal review before any monetization

## Decisions made on purpose

- **No cover-letter generation** - not worth the complexity
- **No AI narrative for match results** - the skill breakdown list communicates the same thing without an LLM
- **Free and offline over paid APIs** - every working scraper uses Jsoup/HttpClient/RSS/public-JSON-API, nothing needs a subscription
- **RSS blog posts are filtered, not all ingested** - saving every blog post as a "job" would be wrong data; keyword filtering keeps the signal meaningful
- **Naukri/Indeed/Wellfound stayed in the codebase through a period where they were genuinely broken** - the code was correct, the target sites had changed; deleting working-but-blocked code would have erased real engineering for no gain. All three are fixed now (see Scrapers above), which is the outcome that not-deleting-it made possible.
