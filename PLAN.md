# TeamPulse — Master Build Plan (paste into Cursor)

> **How to use this file:** Put it in the repo root as `PLAN.md`. Copy section 2 ("Cursor Rules") into `.cursor/rules/teampulse.mdc`. Then tell Cursor: *"Read PLAN.md fully. Execute ONE phase at a time. After each phase, run the phase's Verification checklist, fix anything failing, and stop for my approval before starting the next phase."*

---

## 1. Project Brief

**TeamPulse** is an internal corporate wellness platform. Employees build healthy habits and compete in team challenges. Managers see **only aggregated team trends, never personal wellness data.**

**Business goal:** engagement and cross-team visibility without exposing personal data across the organization.

### Hard requirements (from the assignment — every one must be traceable in the final build)

| # | Requirement | Where satisfied |
|---|---|---|
| R1 | 6 microservices: Identity, Habit, Challenge, Event Tracking, Insight, Notification | `services/*` |
| R2 | SvelteKit dashboard, role-based navigation (employee / manager / admin) | `apps/web` |
| R3 | File-based routes: challenges, personal habits, analytics, admin | `apps/web/src/routes` |
| R4 | Reusable web components: leaderboard table, progress ring, progress card, trend chart | `packages/ui-components` |
| R5 | Reactive search/filter: activity type, challenge status, date range | habits/challenges/analytics pages |
| R6 | **Implemented with Svelte 5 runes** (`$state`, `$derived`, `$effect`, `$props`, `$bindable`) — no legacy `export let`, `$:`, or stores for local state | everywhere in frontend |
| R7 | S3 frontend hosting + global distribution (CloudFront) | `infra/modules/frontend` |
| R8 | VPC split into public / application / data segments | `infra/modules/network` |
| R9 | ALB in public subnets → ECS services in private subnets | `infra/modules/alb`, `ecs` |
| R10 | ECS with Auto Scaling | `infra/modules/ecs` |
| R11 | ECR private registry | `infra/modules/ecr` |
| R12 | RDS (transactional) + DynamoDB (events/aggregates) | `infra/modules/rds`, `dynamodb` |
| R13 | EventBridge + Lambda for event-driven automation | `infra/modules/eventing`, `lambdas/*` |
| R14 | Secrets Manager + env-var config separate from code/images | ECS task definitions |
| R15 | Least-privilege IAM role per service | `infra/modules/iam` |
| R16 | Security Groups, NACLs, private subnets, HTTPS/TLS | `infra/modules/network`, `alb` |
| R17 | CloudWatch logs, metrics, dashboards, alarms (latency, API failures, auth issues, queue depth, service restarts) | `infra/modules/observability` |
| R18 | Managers see only aggregates | Insight Service enforcement + tests |
| R19 | Trade-offs documented (permissions, design tokens governance, infra complexity) | `docs/TRADEOFFS.md` |

### End-to-end flow (the system must actually do this)

1. Employee signs in and joins a challenge.
2. Frontend renders personal goals + team progress widgets.
3. Activity completion → **Event Tracking Service** → stored in **RDS** (+ outbox row, same transaction).
4. Outbox publisher puts the event on **EventBridge**.
5. **Lambda** calculates streaks, updates badges, triggers challenge progress updates.
6. Analytics stored in **DynamoDB**, aggregated for team reporting.
7. Managers see only aggregated trends.
8. **Notification Service** sends reminders and milestone messages.
9. **CloudWatch** collects logs/metrics from ECS and Lambda.

---

## 2. Cursor Rules (copy into `.cursor/rules/teampulse.mdc`)

```
---
description: TeamPulse project rules
alwaysApply: true
---
- Follow PLAN.md. Work one phase at a time. Never start the next phase without my approval.
- Never leave the repo in a broken state: after every phase `make verify` must pass (build + unit tests + lint).
- Frontend: Svelte 5 runes ONLY. Use $state/$derived/$effect/$props/$bindable. Do NOT use `export let`, `$:`, `createEventDispatcher`, or svelte/store for local component state. Use callback props for events.
- Backend: Java 21, Spring Boot 3.x, Maven multi-module. Each service owns its own DB schema; no cross-service DB access, no shared entity classes. Services talk via REST (sync) or events (async).
- Never put secrets in code, Dockerfiles, or committed .env files. Use env vars locally, Secrets Manager in AWS.
- Privacy invariant: no endpoint reachable by a MANAGER may return per-user wellness data. Enforce in the Insight Service AND test it.
- Every new endpoint needs: DTO validation, authz check, and at least one test (happy path + forbidden path).
- Prefer small, reviewable commits (conventional commits). Do not refactor unrelated code.
- Git: work ONLY on branch `feature/teampulse-build`. After a phase's verification passes, make ONE conventional commit for that phase (`feat(phase-N): ...`), tag it `phase-N`, and push. NEVER push if `make verify` fails. NEVER force-push, rebase pushed commits, or commit to main/master.
- If a requirement is ambiguous, pick the simplest option consistent with PLAN.md, note it in docs/DECISIONS.md, and continue.
```

---

## 3. Technology Choices (decided — don't relitigate)

| Layer | Choice | Reason |
|---|---|---|
| Services | Java 21 + Spring Boot 3 (Web, Security, Data JPA, Validation, Actuator) | Mature, ECS-friendly |
| Build | Maven multi-module + Dockerfile per service (multi-stage, non-root user) | |
| Relational DB | PostgreSQL (RDS), **one instance, one schema per service** (identity, habit, challenge, tracking, notification) | cheaper than 5 instances; still isolated by credentials per schema |
| Migrations | Flyway (or Liquibase) per service | |
| NoSQL | DynamoDB (on-demand billing) | |
| Eventing | EventBridge custom bus `teampulse-bus` → rules → Lambda + SQS | |
| Lambdas | Python 3.12 (fast cold start, small) with `boto3` | |
| Auth | JWT (RS256), issued by Identity Service, validated by every service via JWKS or shared public key | |
| Frontend | SvelteKit + Svelte 5 + TypeScript, `adapter-static` (SPA fallback) | S3 hosting |
| Web components | Svelte `customElement` compile target in a separate package | requirement R4 |
| Charts | Lightweight: `layerchart` or hand-rolled SVG (preferred for web components, zero deps) | |
| IaC | Terraform with modules | |
| Local dev | docker-compose: Postgres, LocalStack (DynamoDB, EventBridge, SQS, Lambda, Secrets Manager) | |
| CI | GitHub Actions: build, test, docker build, terraform fmt/validate | |

### Edge routing decision (avoids CORS and cookie headaches)
**CloudFront** has two origins: **S3** (default, static frontend) and **ALB** (`/api/*`). Browser sees one origin → JWT in `HttpOnly; Secure; SameSite=Lax` cookie works, no CORS.
ALB path routing: `/api/identity/*`, `/api/habits/*`, `/api/challenges/*`, `/api/events/*`, `/api/insights/*`, `/api/notifications/*` → corresponding ECS target groups.

---

## 4. Repository Layout

```
teampulse/
├── PLAN.md
├── Makefile                      # make up | down | verify | test | build
├── docker-compose.yml
├── .cursor/rules/teampulse.mdc
├── .github/workflows/ci.yml
├── docs/
│   ├── ARCHITECTURE.md           # diagrams (mermaid) + service responsibilities
│   ├── EVENTS.md                 # event contracts (single source of truth)
│   ├── API.md                    # endpoint list per service
│   ├── SECURITY.md               # privacy model, IAM matrix, SG matrix
│   ├── TRADEOFFS.md              # the 3 trade-offs from the assignment, expanded
│   └── DECISIONS.md
├── contracts/
│   ├── events/*.schema.json      # JSON Schema per event
│   └── openapi/*.yaml            # one per service
├── services/
│   ├── pom.xml                   # parent
│   ├── identity-service/
│   ├── habit-service/
│   ├── challenge-service/
│   ├── event-tracking-service/
│   ├── insight-service/
│   └── notification-service/
├── lambdas/
│   ├── streak-badge-processor/   # python
│   ├── analytics-aggregator/     # python
│   └── reminder-scheduler/       # python (scheduled rule)
├── packages/
│   └── ui-components/            # svelte custom elements + design tokens
├── apps/
│   └── web/                      # SvelteKit app
├── infra/
│   ├── modules/{network,alb,ecs,ecr,rds,dynamodb,eventing,secrets,iam,observability,frontend}
│   └── envs/{dev}/main.tf
└── scripts/                      # seed data, local event simulator
```

---

## 5. Domain Model & Ownership

### Roles
`EMPLOYEE`, `MANAGER`, `ADMIN`. A user belongs to one `team` (and `managerId` for managers → team).

### Service responsibilities and data

**Identity Service** (`:8081`, schema `identity`)
- Tables: `users(id, email, password_hash, display_name, role, team_id, created_at)`, `teams(id, name, manager_id)`
- Endpoints: `POST /auth/login`, `POST /auth/logout`, `GET /auth/me`, `GET /.well-known/jwks.json`, `POST /admin/users` (ADMIN), `GET /admin/users` (ADMIN), `GET/POST /admin/teams` (ADMIN)
- JWT claims: `sub`, `role`, `teamId`, `exp`. Short TTL (15 min) + refresh token (optional stretch).
- Emits auth failure log lines in a structured format (CloudWatch metric filter will count them).

**Habit Service** (`:8082`, schema `habit`)
- Tables: `habits(id, owner_id, team_id, title, activity_type, visibility ENUM(PRIVATE, TEAM), target_per_week, created_at, archived)`
- Endpoints: `GET /habits?activityType=&status=&from=&to=&q=` (own + team-shared only), `POST /habits`, `PATCH /habits/{id}`, `DELETE /habits/{id}`
- Rule: PRIVATE habits are only returned to the owner. TEAM habits visible to same-team members (title only, not completions).
- Managers: **no endpoint returns another user's PRIVATE habit.**

**Challenge Service** (`:8083`, schema `challenge`)
- Tables: `challenges(id, title, activity_type, start_date, end_date, status, rules_json)`, `challenge_participants(challenge_id, user_id, team_id, joined_at)`, `team_scores(challenge_id, team_id, score)`, `individual_scores(challenge_id, user_id, score)`, `badges(id, code, name, rule_json)`, `user_badges(user_id, badge_id, awarded_at)`
- Endpoints: `GET /challenges?status=&activityType=&from=&to=&q=`, `POST /challenges` (ADMIN/MANAGER), `POST /challenges/{id}/join`, `GET /challenges/{id}/leaderboard?scope=team|individual`, `GET /badges/me`
- Leaderboard shows display names + scores only (a deliberate, opt-in-by-joining exposure — document in SECURITY.md).
- Consumes `ChallengeProgressUpdated` / `BadgeAwarded` events from SQS queue `challenge-progress-q` to update scores.

**Event Tracking Service** (`:8084`, schema `tracking`)
- Tables: `activity_events(id uuid, user_id, team_id, habit_id, challenge_id nullable, activity_type, value, occurred_at, idempotency_key unique)`, `outbox(id, event_type, payload_json, created_at, published_at nullable)`
- Endpoints: `POST /events` (idempotent via `Idempotency-Key` header), `GET /events/me?from=&to=&activityType=`
- Writes event + outbox row in ONE transaction. A scheduled publisher (`@Scheduled`, every 2s) sends unpublished outbox rows to EventBridge `PutEvents`, then marks `published_at`. (Transactional outbox → no lost events.)

**Insight Service** (`:8085`, no RDS; reads DynamoDB)
- Endpoints:
  - `GET /insights/me` — own streaks, completion rate, trend (any role, own data only)
  - `GET /insights/team/{teamId}?from=&to=&activityType=` — **aggregate only** (MANAGER of that team, ADMIN)
  - `GET /insights/org` — org-level aggregates (ADMIN)
- **Privacy guards (must be tested):**
  1. Team endpoints query only `TeamDailyAggregate`, which structurally contains no `userId`.
  2. **Minimum cohort size k = 5**: if a team has fewer than 5 active members in the window, return `{"suppressed": true}` instead of numbers (prevents inferring an individual).
  3. MANAGER may only query their own `teamId` (claim check).

**Notification Service** (`:8086`, schema `notification`)
- Tables: `notifications(id, user_id, type, title, body, created_at, read_at)`, `notification_prefs(user_id, reminders_enabled, reminder_time)`
- Endpoints: `GET /notifications/me`, `POST /notifications/{id}/read`, `GET/PUT /notifications/prefs`
- Consumes SQS `notification-q` (milestones, badges, challenge updates, reminders). "Sending" = persist in-app notification + log; optional SES/SNS email as stretch.

### DynamoDB tables (owned by Lambdas + Insight Service)

| Table | PK | SK | Attributes | Purpose |
|---|---|---|---|---|
| `UserStreak` | `userId` | `activityType` | `currentStreak, longestStreak, lastActivityDate` | streak calc (Lambda), `/insights/me` |
| `UserDailyStat` | `userId` | `date#activityType` | `count, value` | personal trend |
| `TeamDailyAggregate` | `teamId` | `date#activityType` | `activeMembers, totalCount, totalValue` — **no userId** | manager analytics |
| `ProcessedEvents` | `eventId` | — | `ttl` | Lambda idempotency |

---

## 6. Event Contracts (`contracts/events/`, mirror in `docs/EVENTS.md`)

EventBridge bus `teampulse-bus`, `source = "teampulse.tracking"` etc.

| detail-type | source | Producer | Payload |
|---|---|---|---|
| `ActivityCompleted` | `teampulse.tracking` | Event Tracking | `eventId, userId, teamId, habitId, challengeId?, activityType, value, occurredAt` |
| `StreakUpdated` | `teampulse.processor` | Lambda | `userId, activityType, currentStreak, milestone?` |
| `BadgeAwarded` | `teampulse.processor` | Lambda | `userId, badgeCode, awardedAt` |
| `ChallengeProgressUpdated` | `teampulse.processor` | Lambda | `challengeId, userId, teamId, deltaScore` |
| `ReminderDue` | `teampulse.scheduler` | Lambda (scheduled) | `userId, habitId?` |

**Routing rules (EventBridge):**
- `ActivityCompleted` → Lambda `streak-badge-processor` and Lambda `analytics-aggregator`
- `ChallengeProgressUpdated` → SQS `challenge-progress-q`
- `StreakUpdated`, `BadgeAwarded`, `ReminderDue` → SQS `notification-q`
- Each SQS has a DLQ (`maxReceiveCount=3`) — CloudWatch alarm on DLQ depth > 0.

**Lambda behavior:**
- `streak-badge-processor`: idempotency check in `ProcessedEvents` → update `UserStreak` (consecutive-day logic using user's date) → if milestone (3/7/30) or badge rule matched → `PutEvents` for `StreakUpdated`/`BadgeAwarded` → if `challengeId` present, `PutEvents` `ChallengeProgressUpdated`.
- `analytics-aggregator`: idempotent upsert into `UserDailyStat` and atomic `ADD` into `TeamDailyAggregate`. Active-member count uses a conditional marker item per (team, date, user hash) so counts don't double — or store `activeMembers` via a set of salted hashes that's never exposed.
- `reminder-scheduler`: scheduled EventBridge rule (daily) → finds users with reminders enabled and no activity today (calls Notification prefs via internal endpoint or reads a DynamoDB prefs copy) → emits `ReminderDue`.

---

## 7. Frontend Plan (`apps/web`) — Svelte 5 runes

### Routes (file-based)
```
src/routes/
├── +layout.svelte                 # shell, role-based nav
├── +layout.ts                     # ssr=false, prerender=false (SPA)
├── login/+page.svelte
├── (app)/
│   ├── +layout.svelte             # auth guard + nav
│   ├── dashboard/+page.svelte     # personal goals + team progress widgets
│   ├── habits/+page.svelte        # personal habits, filters
│   ├── habits/[id]/+page.svelte
│   ├── challenges/+page.svelte    # list + status/activity/date filters
│   ├── challenges/[id]/+page.svelte  # leaderboard, join
│   ├── analytics/+page.svelte     # MANAGER/ADMIN: aggregated only; EMPLOYEE: own insights
│   ├── notifications/+page.svelte
│   └── admin/
│       ├── +layout.svelte         # ADMIN-only guard
│       ├── users/+page.svelte
│       └── teams/+page.svelte
```

### Role-based navigation
| Item | EMPLOYEE | MANAGER | ADMIN |
|---|---|---|---|
| Dashboard, Habits, Challenges, Notifications | ✔ | ✔ | ✔ |
| Analytics | "My insights" | "Team trends (aggregate)" | "Org trends" |
| Admin | ✘ | ✘ | ✔ |

Guard in `(app)/+layout.ts` load: call `/api/identity/auth/me`; redirect to `/login` if 401; role stored in a **runes-based auth module** (`auth.svelte.ts` exporting a class with `$state` fields). Frontend guards are UX only — the backend enforces authz.

### Runes usage rules (be explicit with Cursor)
- State: `let query = $state('')`, objects via `$state({...})`.
- Derived: `const filtered = $derived(items.filter(...))` / `$derived.by(() => ...)`.
- Effects: `$effect(() => { ... })` only for side effects (URL sync, fetching with abort), never to derive state.
- Props: `let { value = $bindable(), items, onselect }: Props = $props();`
- Shared state: `*.svelte.ts` files with classes/closures using `$state` (e.g. `filters.svelte.ts`, `auth.svelte.ts`). No `writable`/`readable` stores.
- Events: callback props (`onselect`, `onchange`), not `createEventDispatcher`.
- Snippets (`{#snippet}` / `{@render}`) instead of slots in app components.

### Reactive search & filters
A single `filters.svelte.ts`: `activityType`, `status`, `dateFrom`, `dateTo`, `q` as `$state`; URL search params synced (read on load, `$effect` writes via `goto(..., {replaceState: true, keepFocus: true})`); debounce `q` (300ms); fetch via `$effect` with `AbortController`; list rendering via `$derived` for client-side filtering of already-loaded data.

### Reusable web components (`packages/ui-components`)
Built with Svelte `<svelte:options customElement="tp-..."/>`, compiled with `compilerOptions: { customElement: true }` in its own Vite config, output as ES module bundle consumed by the app (`import '@teampulse/ui-components'`).

| Tag | Props (attributes/properties) | Notes |
|---|---|---|
| `<tp-progress-ring>` | `value`, `max`, `label`, `size` | SVG circle, `aria-valuenow` etc. |
| `<tp-progress-card>` | `title`, `subtitle`, `value`, `max`, `trend` | uses progress ring internally |
| `<tp-leaderboard-table>` | `rows` (array prop: rank, name, score, you?), `caption` | sortable, highlights current user, keyboard accessible |
| `<tp-trend-chart>` | `points` (array: x, y), `title`, `unit` | SVG line/area, responsive, tooltips |

Design tokens: `packages/ui-components/src/tokens.css` defines CSS custom properties (`--tp-color-primary`, `--tp-space-2`, `--tp-radius-md`, `--tp-font-size-sm`, light/dark). Components only read tokens (they pierce shadow DOM via inherited custom properties). **Tokens are owned in one file and versioned** → this is the "governed centrally" trade-off.
Add a minimal Storybook-like demo page in `apps/web/src/routes/(app)/_components-demo` (or plain HTML in the package) to show each component in isolation.

**Known gotcha to handle:** passing arrays/objects to custom elements must be done as **properties**, not attributes. In Svelte templates use `<tp-leaderboard-table {rows} />` (Svelte sets as property on custom elements) — verify this in a test, and add `customElements.get()` guards in SSR-disabled app.

### Frontend tests
Vitest + `@testing-library/svelte` for filter logic and auth guard; Playwright smoke: login → join challenge → log activity → see progress update.

---

## 8. AWS Architecture & Security (`infra/`)

### Network (module `network`) — 2 AZs
| Tier | Subnets | Contains | Route |
|---|---|---|---|
| Public | 2 (`10.0.0.0/24`, `10.0.1.0/24`) | ALB, NAT Gateway | IGW |
| App (private) | 2 (`10.0.10.0/24`, `10.0.11.0/24`) | ECS Fargate tasks | NAT (outbound only), VPC endpoints |
| Data (private) | 2 (`10.0.20.0/24`, `10.0.21.0/24`) | RDS | no internet route |

VPC endpoints (reduce NAT use + keep traffic private): S3 (gateway), DynamoDB (gateway), ECR api+dkr, CloudWatch Logs, Secrets Manager, EventBridge, SQS.
*Cost note:* use **1 NAT** in dev; document the 2-NAT HA option in TRADEOFFS.

### Security Groups (chain, no CIDR-based trust inside VPC)
| SG | Inbound | Outbound |
|---|---|---|
| `alb-sg` | 443 from CloudFront (managed prefix list) or `0.0.0.0/0` for dev | app-sg on service ports |
| `app-sg` | service ports **only from alb-sg** (and app-sg for service-to-service) | 443 to endpoints, 5432 to db-sg |
| `db-sg` | 5432 **only from app-sg** | none |

### NACLs
- Public: allow 443/80 in, ephemeral ports out/in.
- App: allow from public subnet CIDR on service ports + ephemeral returns; deny all else.
- Data: allow 5432 only from app subnet CIDRs; deny everything else.
(NACLs are stateless → remember ephemeral port ranges 1024–65535.)

### Compute
- **ECR:** one repo per service, scan-on-push, lifecycle policy (keep last 10).
- **ECS Fargate cluster**, one service per microservice, task definitions with: non-root, `readonlyRootFilesystem` where possible, CloudWatch log driver, health check `/actuator/health`, Container Insights on.
- **Auto Scaling:** target tracking on CPU 60% (min 1 / max 4 per service for dev; Event Tracking & Insight get an extra ALB-request-count policy).
- **ALB:** HTTPS listener (ACM cert), HTTP→HTTPS redirect, path-based rules to 6 target groups, health checks. *If no domain available:* ALB with self-signed/imported cert for dev, and note it in docs; CloudFront → ALB uses HTTPS with a custom header secret (`X-Origin-Verify`) that the ALB rule requires.

### Data
- **RDS PostgreSQL** (single-AZ in dev / Multi-AZ flag as variable), encrypted at rest (KMS), in data subnets, credentials generated into **Secrets Manager** (rotation noted), per-service DB users with schema-only grants.
- **DynamoDB** tables above, on-demand, PITR on, encryption on, TTL on `ProcessedEvents`.

### Eventing (module `eventing`)
Custom bus, rules per section 6, Lambda targets with retry + DLQ, SQS queues + DLQs, scheduled rule (`rate(1 day)`) for reminders. Lambda in the **private app subnets only if** it needs RDS; the planned Lambdas use DynamoDB/EventBridge only, so keep them **outside the VPC** (simpler, no NAT cost) — document this decision.

### Secrets & Config
- Secrets Manager: DB credentials, JWT signing private key (Identity only), internal API tokens.
- ECS task definition `secrets` block injects them as env vars at runtime (never baked into image). Non-secret config (service URLs, table names, bus name, `MIN_COHORT_SIZE`) via plain `environment`. *Note:* "ConfigMaps" is Kubernetes terminology; on ECS the equivalent is task-definition environment variables / SSM Parameter Store — mention this in docs.

### IAM (module `iam`) — least privilege matrix (document in SECURITY.md)
| Role | Allowed |
|---|---|
| ECS execution role (shared) | pull ECR images, write logs, read **only** the specific secrets for that service |
| identity-task-role | read JWT key secret |
| habit-task-role | none beyond logs (DB via credentials) |
| challenge-task-role | `sqs:ReceiveMessage/DeleteMessage` on `challenge-progress-q` |
| tracking-task-role | `events:PutEvents` on `teampulse-bus` only |
| insight-task-role | `dynamodb:Query/GetItem` on `UserStreak`, `UserDailyStat`, `TeamDailyAggregate` — **no scan, no write** |
| notification-task-role | `sqs:Receive/Delete` on `notification-q` |
| lambda streak role | `dynamodb:*Item` on `UserStreak`, `ProcessedEvents`; `events:PutEvents` |
| lambda aggregator role | `dynamodb:UpdateItem/PutItem` on `UserDailyStat`, `TeamDailyAggregate` |
| CloudFront OAC | `s3:GetObject` on frontend bucket only |

### Frontend hosting
S3 bucket (block public access, OAC), CloudFront distribution with default behavior → S3, `/api/*` → ALB, SPA fallback (403/404 → `/index.html`), TLS 1.2+, security headers policy (CSP, HSTS, X-Content-Type-Options).

### Observability (module `observability`)
- Log groups per service (30-day retention), structured JSON logs.
- **Metric filters:** `AuthFailure` (Identity log pattern), `ApiError5xx`.
- **Alarms:** ALB `TargetResponseTime p95 > 1s`; ALB `HTTPCode_Target_5XX_Count`; `AuthFailure > 10/5min`; SQS `ApproximateNumberOfMessagesVisible` on both queues + DLQs; ECS service restarts (EventBridge rule on task `STOPPED` with non-zero exit → SNS, or `RunningTaskCount` drop); Lambda `Errors`/`Throttles`/`Duration`; RDS CPU/free storage.
- SNS topic `teampulse-alerts` as alarm action.
- **Dashboard** `TeamPulse-Overview`: latency, 5xx, per-service CPU/mem, queue depth, Lambda errors, auth failures, running task counts.

---

## 8.5 Git Workflow (validate, then push, phase by phase)

**One-time setup (run yourself, once, before Phase 0):**
```bash
git init                                  # skip if the repo already exists
git remote add origin https://github.com/rahljoshi/TeamPulse.git     # skip if already set
git checkout -b feature/teampulse-build
printf "node_modules/\ntarget/\n.env\n*.tfstate*\n.terraform/\ndist/\n.svelte-kit/\n" > .gitignore
git add -A && git commit -m "chore: bootstrap repo with PLAN.md and cursor rules"
git push -u origin feature/teampulse-build
```

**Gate: a local pre-push hook that blocks pushes when verification fails** (`.githooks/pre-push`):
```bash
#!/usr/bin/env bash
set -e
echo "Running make verify before push..."
make verify
```
Enable once: `chmod +x .githooks/pre-push && git config core.hooksPath .githooks`

**Per-phase loop (Cursor does this at the end of every phase, after you say "next"):**
```bash
make verify                                # must be green
git status                                 # confirm only intended files changed
git add -A
git commit -m "feat(phase-N): <short summary>"
git tag phase-N
git push origin feature/teampulse-build --follow-tags
```

**Rules**
- One commit (or a few small ones) per phase, one push per phase, only after verification is green.
- If verification fails: fix, re-run, then commit. Do not push red.
- If a later phase breaks something, fix forward with a new commit or `git revert <sha>`; no force-push, no history rewriting after push.
- Roll back to a known good state any time: `git checkout phase-N` (inspect) or `git revert` (undo on branch).
- Secrets check before every commit: `git diff --cached | grep -iE "secret|password|AKIA|BEGIN .*PRIVATE KEY"` should show nothing sensitive (Phase 12 adds gitleaks in CI).
- At the end: open a PR `feature/teampulse-build` → `main`, CI green, then merge.

| Phase | Commit message | Tag |
|---|---|---|
| 0 | `feat(phase-0): scaffold, contracts, docker-compose, CI` | `phase-0` |
| 1 | `feat(phase-1): identity service with JWT and RBAC` | `phase-1` |
| 2 | `feat(phase-2): habit service with visibility rules` | `phase-2` |
| 3 | `feat(phase-3): event tracking with transactional outbox` | `phase-3` |
| 4 | `feat(phase-4): lambdas, dynamodb, eventbridge wiring` | `phase-4` |
| 5 | `feat(phase-5): challenge service and leaderboards` | `phase-5` |
| 6 | `feat(phase-6): insight service with k-anonymity` | `phase-6` |
| 7 | `feat(phase-7): notification service` | `phase-7` |
| 8 | `feat(phase-8): ui component library` | `phase-8` |
| 9 | `feat(phase-9): sveltekit app with runes` | `phase-9` |
| 10 | `feat(phase-10): dockerize and full-stack compose` | `phase-10` |
| 11 | `feat(phase-11): terraform infrastructure` | `phase-11` |
| 12 | `feat(phase-12): ci/cd and documentation` | `phase-12` |

---

## 9. Build Phases (execute in order; each ends with Verification)

### Phase 0 — Foundation
- Create repo layout, Maven parent, Makefile, docker-compose (Postgres + LocalStack), CI skeleton, `.cursor/rules`.
- Write `contracts/events/*.schema.json` and `docs/EVENTS.md` **first** (contracts before code).
- **Verify:** `make up` starts Postgres + LocalStack healthy; `make verify` passes on empty skeleton.

### Phase 1 — Identity Service
- Entities, Flyway, login (BCrypt), JWT RS256 issue, JWKS endpoint, `/auth/me`, admin user/team CRUD, role-based method security. Seed: 1 admin, 2 managers, 12 employees across 2 teams (≥5 each, so k-anonymity works; add 1 tiny team of 3 to demo suppression).
- Create a shared tiny library `services/common-security` (JWT validation filter, `@CurrentUser` resolver) used by all services — this is the **only** shared module (no shared domain code).
- **Verify:** unit + integration (Testcontainers) tests; curl login → token → `/auth/me`; employee gets 403 on admin endpoints.

### Phase 2 — Habit Service
- CRUD + visibility rules + filters.
- **Verify:** tests prove manager/other employee cannot see PRIVATE habits; filters work.

### Phase 3 — Event Tracking Service (+ outbox)
- `POST /events` with idempotency, outbox, publisher to EventBridge (LocalStack).
- **Verify:** duplicate `Idempotency-Key` returns same result and creates one row; killing the app mid-publish and restarting still delivers (outbox test).

### Phase 4 — Lambdas + DynamoDB + eventing (local first)
- Implement 3 Lambdas with unit tests (moto or LocalStack), deploy to LocalStack, rules wired by a `scripts/localstack-init.sh`.
- **Verify:** `scripts/simulate-activity.sh` for a user across consecutive days → correct streak, badge at milestone, `TeamDailyAggregate` updated, replaying the same event changes nothing (idempotency).

### Phase 5 — Challenge Service
- CRUD, join, SQS consumer for progress, leaderboards (team + individual).
- **Verify:** end-to-end: log activity → event → Lambda → SQS → leaderboard score increases.

### Phase 6 — Insight Service
- DynamoDB reads, k-anonymity suppression, claim checks.
- **Verify (privacy test suite — mandatory):** manager token → `/insights/team/{own}` ok; other team → 403; team with <5 → suppressed; no response body from any manager-accessible endpoint contains a `userId`/email/display name (automated JSON scan test).

### Phase 7 — Notification Service
- SQS consumer, in-app notifications, prefs, reminder flow.
- **Verify:** badge earned → notification appears in `GET /notifications/me`.

### Phase 8 — UI component library
- Tokens + 4 custom elements + demo page + unit tests (Vitest/jsdom or Playwright component).
- **Verify:** components render in the demo page; array props work as properties; keyboard/ARIA basics.

### Phase 9 — SvelteKit app
- Routes, auth module, role-based nav, filters module (runes), all pages wired to real APIs through a typed `api.ts` client (fetch wrapper, 401 handling).
- Run `grep -rn "export let\|\$:\|writable(\|createEventDispatcher" apps/web/src packages/ui-components/src` → must return nothing (runes compliance check; add to `make verify`).
- **Verify:** Playwright full-flow smoke test against docker-compose stack.

### Phase 10 — Containerize
- Dockerfile per service, `docker-compose.full.yml` running everything + nginx mimicking CloudFront routing (`/api/*` → services, `/` → static app).
- **Verify:** `make up-full` → full browser flow works with zero manual steps.

### Phase 11 — Terraform
- Modules in the order: network → ecr → rds/secrets → dynamodb → eventing → iam → alb → ecs → frontend → observability.
- **Verify:** `terraform fmt -check`, `terraform validate`, `terraform plan` clean; `tflint`/`checkov` run with findings documented. (Apply only if I have AWS credits/account — otherwise the plan output + diagrams are the deliverable.)

### Phase 12 — CI/CD & Docs
- GitHub Actions: build/test → docker build → (optional) push to ECR → ECS deploy; frontend `npm run build` → S3 sync + CloudFront invalidation.
- Finish `ARCHITECTURE.md` (mermaid diagrams: container view, network view, event flow sequence), `SECURITY.md`, `TRADEOFFS.md`, README with screenshots and run instructions.

---

## 10. Definition of Done ("nothing is broken" checklist)

- [ ] `make verify` green (build, unit, integration, lint, runes-grep check, terraform validate)
- [ ] `make up-full` + Playwright smoke passes
- [ ] End-to-end flow steps 1–9 from section 1 demonstrably work locally
- [ ] Privacy test suite passes (manager never sees personal data; k=5 suppression works)
- [ ] No secrets in git (`gitleaks` clean), no `.env` committed
- [ ] Every endpoint has authz + tests; OpenAPI files match implementation
- [ ] Each of requirements R1–R19 has a pointer in README's "Requirements traceability" table
- [ ] Event contracts in `contracts/` validated by tests on both producer and consumer
- [ ] Terraform validates; IAM matrix in SECURITY.md matches the policies in code

---

## 11. Trade-offs to write up in `docs/TRADEOFFS.md`

1. **Visibility vs. privacy:** leaderboards expose display names + scores (opt-in by joining); managers get aggregates only; k-anonymity threshold prevents small-team inference. Cost: managers can't drill down; more permission code and tests.
2. **Web components & design tokens:** framework-agnostic reuse across apps vs. shadow-DOM styling limits, array-prop quirks, and bundle duplication of Svelte runtime per component bundle. Mitigation: single token file, semantic versioning, one owning team.
3. **Private networking & role separation:** compliance + blast-radius reduction vs. NAT/endpoint cost, harder debugging (no SSH, need ECS Exec), more Terraform, more IAM policies.
4. Bonus: transactional outbox vs. direct publish; Lambda outside VPC; single RDS instance with schema-per-service vs. instance-per-service; 1 NAT vs. 2 NAT.

---

## 12. Kickoff Prompt (paste this as your first Cursor message)

```
Read PLAN.md completely. We are building TeamPulse exactly as specified.
Rules: follow .cursor/rules/teampulse.mdc; Svelte 5 runes only; one phase at a time;
run the phase's verification before reporting done; do not start the next phase
until I say "next". Start with Phase 0. Before writing code, list the files you
will create and any assumptions you're making (log them in docs/DECISIONS.md).
```