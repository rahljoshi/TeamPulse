# Decisions

Ambiguities resolved with the simplest option that still matches PLAN.md.

## D1 — Phase 0 files

Created for Phase 0 (foundation only):

- `PLAN.md` — canonical plan (copied from the existing `PLAN.md.md`)
- `Makefile` — `up`, `down`, `build`, `test`, `lint`, `verify`
- `docker-compose.yml` — Postgres 16 + LocalStack
- `.gitignore`
- `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties` — Maven Wrapper 3.3.2, Maven 3.9.9
- `scripts/mvn.ps1` — Windows launcher that fixes a `JAVA_HOME` pointing at `bin`
- `scripts/init-schemas.sql` — one schema per RDS-backed service
- `scripts/validate-contracts.mjs` — contract lint used by `make verify`
- `.githooks/pre-push` — blocks a push when `make verify` fails (not enabled; see D8)
- `.github/workflows/ci.yml` — CI skeleton
- `.cursor/rules/teampulse.mdc` — synced to PLAN.md section 2
- `docs/EVENTS.md`
- `docs/DECISIONS.md`
- `contracts/events/activity-completed.schema.json`
- `contracts/events/streak-updated.schema.json`
- `contracts/events/badge-awarded.schema.json`
- `contracts/events/challenge-progress-updated.schema.json`
- `contracts/events/reminder-due.schema.json`
- `services/pom.xml` — parent POM, no child modules yet
- `.gitkeep` placeholders for `services/*`, `lambdas/*`, `packages/ui-components`, `apps/web`, `contracts/openapi`, `infra/modules/*`, `infra/envs/dev`

No service implementation, Terraform, frontend, or OpenAPI in this phase.

## D2 — Spring Boot 3.5.16

PLAN.md requires Spring Boot 3.x. Maven Central's current Boot release is 4.2.0. The parent BOM is pinned to **3.5.16**, the newest 3.x line, with Java 21. Boot 4 is out of scope unless the plan is changed.

## D3 — Maven Wrapper, no global Maven

`mvn` is not installed on this machine. The repo uses the Maven Wrapper so `make verify` and CI do not depend on a preinstalled Maven. Distribution: Apache Maven **3.9.9**.

## D4 — Empty service directories, modules added later

Phase 0 asks for the repo layout and a Maven parent, and for `make verify` to pass on an empty skeleton. The six service directories exist so the layout matches PLAN.md, but `services/pom.xml` does not list `<modules>` yet. Each service module (and `common-security`) is added in the phase that implements it. Placeholder Spring Boot apps would be thrown away in those phases.

Migrations will use **Flyway** (PLAN.md allows Flyway or Liquibase).

## D5 — Local Postgres user is `teampulse`

One Postgres 16 instance, database `teampulse`, login user **`teampulse`** (not `postgres`). Schemas: `identity`, `habit`, `challenge`, `tracking`, `notification`. Auth is `trust` on the published port, so the compose file has no password. JDBC locally: `jdbc:postgresql://localhost:5433/teampulse` with username `teampulse` and an empty password. Host port **5433** maps to container port 5432 so it does not collide with a Windows PostgreSQL already bound to 5432. This is local-only. Per-service database roles and Secrets Manager credentials arrive with Terraform.

Insight Service has no schema (it uses DynamoDB).

Testcontainers starts its own Postgres. Tests log in as `teampulse` to database `teampulse` with a password the container generates for that ephemeral instance. They do not use a `postgres` superuser login.

## D6 — LocalStack image and services

Compose uses `localstack/localstack:4` with `dynamodb,events,sqs,lambda,secretsmanager`. Init of buses, queues, and tables is Phase 4 (`scripts/localstack-init.sh`), not Phase 0. Health is HTTP 200 from `/_localstack/health`.

## D7 — Event contract shape

- Each schema is the EventBridge `detail` object. `source` and `detail-type` are documented in `docs/EVENTS.md`, not duplicated inside `detail`.
- Fields match PLAN.md section 6. No extra envelope fields.
- Identifiers are UUID strings.
- Absent optional fields are omitted. They are not JSON `null`. Optional fields: `challengeId` on `ActivityCompleted`, `milestone` on `StreakUpdated`, `habitId` on `ReminderDue`.
- `milestone`, when present, is `3`, `7`, or `30`.
- `activityType` and `badgeCode` are open non-empty strings (max 64). No closed enum, so a new activity does not require a schema change.
- `value` and `deltaScore` are JSON numbers. `value` is `>= 0`. `deltaScore` may be negative (a correction). `currentStreak` is an integer `>= 0`.
- `additionalProperties` is `false`.
- Schemas do not `$ref` each other, so a producer can vendor one file.

## D8 — Git, hooks, and commits

Superseded. The repo, the remote, branch `feature/teampulse-build`, and the phase tags exist. `git config` is still untouched, so `.githooks/pre-push` is present and not enabled.

Historical: at Phase 0 the workspace was not a git repository. PLAN.md section 8.5 says the one-time `git init`, remote, branch, and `git config core.hooksPath .githooks` are run by the owner. That phase did not initialize git, did not change git config, and did not commit.

## D9 — Docker is not installed here

Historical for the Phase 0 session: Docker was not on PATH then. Docker is installed now, and `make up` is the local dependency for Identity Service curl checks and Testcontainers.

## D10 — Docs and OpenAPI deferred

`docs/EVENTS.md` and `docs/DECISIONS.md` are written now. `ARCHITECTURE.md`, `API.md`, `SECURITY.md`, and `TRADEOFFS.md` are Phase 12. `contracts/openapi/` is an empty directory until each service exists.

## D11 — Contract lint uses Node

`make lint` / `make verify` run `node scripts/validate-contracts.mjs`, which checks that each schema parses, is strict, and has the required fields from D7. Python 3.12 is installed; contract lint stays on Node so CI does not need Python.

## D13 — CI skeleton scope

`.github/workflows/ci.yml` checks out the repo, uses Temurin 21 and Node 22, and runs `make verify`. Image publish, Terraform, and deploy wait for later phases.

## D14 — Phase 1 Identity Service

Files:

- `services/pom.xml` — add modules `common-security`, `identity-service`; apply the Java 21 compiler plugin to every module
- `services/common-security/**` — JWT bearer/cookie resolver, role conversion, `@CurrentUser`, PEM helpers, autoconfiguration
- `services/identity-service/**` — Flyway schema and seed, login/logout/`/auth/me`/JWKS, admin user and team APIs, Testcontainers and unit tests
- `services/identity-service/.gitkeep` — removed once the module exists

Assumptions:

- Servlet context path is `/api/identity`, so local and future CloudFront URLs match (`/api/identity/auth/login`). Controller mappings stay `/auth/login`, `/auth/logout`, `/auth/me`, `/.well-known/jwks.json`, `/admin/users`, `/admin/teams`.
- Login returns the JWT in the JSON body and in an `HttpOnly`, `SameSite=Lax` cookie named `tp_access` (path `/`). `Secure` is off unless `teampulse.security.cookie-secure=true`, because local HTTP would drop a Secure cookie. No refresh token and no server-side denylist: logout clears the cookie; a copied Bearer token stays valid until the 15-minute `exp`.
- CSRF is disabled. The API is stateless, and `SameSite=Lax` blocks cross-site POSTs. Same-site CSRF is accepted for this phase.
- Signing key: `IDENTITY_JWT_PRIVATE_KEY_PEM` (PKCS#8) when set. Otherwise the process generates an ephemeral RSA-2048 key and logs that tokens will not survive a restart. The private key is never written into the repo. Other services will validate later via JWKS or `teampulse.security.public-key-pem`. `common-security` only validates; Identity is the only signer.
- Claims are `sub` (user id), `role` (`ADMIN` | `MANAGER` | `EMPLOYEE`), `teamId` (omitted when null), `exp`, `iss=teampulse-identity`. Spring authorities are `ROLE_<role>`.
- Admin has no team. The two large teams each have a manager plus 6 employees. The tiny team has 3 employees and a null `manager_id`, so it stays at 3 members for later k-anonymity. `EMPLOYEE` and `MANAGER` accounts created through the API must name an existing team. `ADMIN` may omit `team_id`. `POST /admin/teams` does not change the manager user's `team_id`.
- Seed login password for every seeded user is `teampulse-dev` (local demo only). The migration stores a BCrypt hash, not the plaintext. Emails are `@teampulse.local`.
- Auth failures log one JSON line containing `AuthFailure` and the email, never the password.
- Admin routes are `ADMIN` only, enforced by the filter chain and `@PreAuthorize`. Managers and employees receive 403. `/admin/users` is identity administration, not wellness data.
- Flyway owns the `identity` schema. Hibernate `ddl-auto` is `validate`.
- OpenAPI for this service waits until the API doc pass. No refresh-token, profile, or password-change endpoints.

D15 supersedes the cookie `Secure` flag, the ephemeral signing key, and unconditional seeding.

## D15 — Phase 1 follow-up

- Compose publishes Postgres on host port **5433** (container port stays 5432). Identity's JDBC URL uses `localhost:5433` and user `teampulse`. A local Windows `postgres.exe` already owns 5432.
- The access cookie is always `HttpOnly`, `Secure`, and `SameSite=Lax`. Logout sends the same attributes with `Max-Age=0`. Chrome, Edge, and Firefox accept a `Secure` cookie on `http://localhost`. Safari does not.
- The process does not generate an RSA key. It loads PKCS#8 PEM from `IDENTITY_JWT_PRIVATE_KEY_PEM`, or else from `teampulse.security.private-key-location`. The dev profile reads `file:dev-keys/identity-jwt-private.pem` with the repo root as the working directory. That file is a local development key only. `.gitleaks.toml` allowlists that one path. Compose does not run Identity yet, so it does not mount the file. Any other profile must set the environment variable (Secrets Manager in AWS). An inline PEM wins over the file when the location exists. A missing location file still fails startup.
- Flyway seed (`V2__Seed`) is on the Flyway location list only in the `dev` profile. The default profile migrates the schema and leaves `users` empty. Local runs that need the demo accounts use `--spring.profiles.active=dev`.
- Employee and manager tokens include `sub`, `role`, and `teamId`. An admin token includes `sub` and `role` and omits `teamId` because the admin has no team. `GET /admin/users` with an admin token stays 200. Failed logins still log one JSON line with `AuthFailure` and no password.

## D16 — Team membership comes from the JWT

Services other than Identity authorize team membership from the JWT `teamId` claim only. They do not call Identity and do not read the `identity` schema. A missing or blank `teamId` means the caller has no team. Team-scoped rows stay hidden, and the claim is read without a null-pointer exception.

Identity is the only writer of that membership. Its admin API keeps `users.team_id` and `teams.manager_id` consistent:

- Creating a `MANAGER` with a `teamId` sets that team's `manager_id` to the new user. The team must not already have a manager.
- Creating a team with a `managerId` sets that user's `team_id` to the new team. The user must already have role `MANAGER` and must not already belong to a team.
- An employee gets `team_id` only. An admin has a null `team_id` and is never a `manager_id`.

This supersedes the D14 note that `POST /admin/teams` leaves the manager user's `team_id` unchanged.

## D17 — GET does not change state

No GET endpoint may insert, update, or delete persisted state. Changes go through POST, PATCH, PUT, or DELETE.

## D18 — Phase 2 Habit Service

Files:

- `services/pom.xml` — module `habit-service`
- `services/habit-service/**` — Flyway schema, dev-only seed, CRUD, visibility, filters, Testcontainers tests
- `services/habit-service/.gitkeep` — removed once the module exists
- `services/identity-service` admin create paths — keep `users.team_id` and `teams.manager_id` consistent (D16)

Assumptions:

- Context path is `/api/habits`. Controller mappings stay `/habits`.
- Any authenticated role may create a habit. `owner_id` and `team_id` come from the JWT. The body cannot name another owner. A missing token is 401. That is the rejected path for POST, because no role is forbidden from creating its own habit.
- PATCH and DELETE are owner-only. A non-owner, including MANAGER and ADMIN, receives 403 and the habit is not in the body. An unknown id is 404.
- GET returns the caller's habits in full, plus same-team TEAM habits as `id`, `title`, `visibility`, and `teamId` only. `ownerId`, `activityType`, `targetPerWeek`, `createdAt`, and `archived` are omitted for those rows. PRIVATE habits of anyone else are never returned.
- A missing `teamId` claim hides every team-shared habit and does not throw. Creating a TEAM habit without that claim is 400 `team_required`. PRIVATE habits may have a null `team_id`.
- `status` is `active` or `archived`. Omitting it returns both. `activityType` is a case-insensitive exact match. `from` and `to` are inclusive calendar dates on `created_at` in UTC. `q` is a case-insensitive substring of the title.
- `targetPerWeek` is 1 through 7. DELETE is a hard delete. There is no `GET /habits/{id}`.
- The service validates tokens with `common-security` from the cookie or the Authorization header. Local config uses the Identity JWKS URL. Tests supply `teampulse.security.public-key-pem` and do not call Identity.
- Seed rows copy the Identity user and team UUIDs. The habit module does not depend on the identity module. The seed runs only under the `dev` profile.
- Habit has no foreign key into the `identity` schema.

D19 supersedes the notes that there is no `GET /habits/{id}` and that every non-owner PATCH or DELETE is 403.

## D19 — Phase 2 follow-up

- `GET /habits/{id}` returns the caller's own habit in full. A same-team `TEAM` habit owned by someone else returns 200 with `id`, `title`, `visibility`, and `teamId` only. PATCH and DELETE of that habit return 403.
- A missing id, someone else's `PRIVATE` habit, and a `TEAM` habit from another team all return 404 with the body `{"error":"not_found"}`. The same method builds that error for "does not exist" and "not visible", so the bodies match. This applies to GET, PATCH, and DELETE, including MANAGER and ADMIN.
- `GET /habits` returns a JSON array of the visible rows. It has no `total`, page count, or `hasMore`. `page` and `sort` are not bound, so they cannot change which rows are returned or reveal a hidden habit.
- `q` is a parameterized `LIKE`, with escape character `!`, applied in the same query as the visibility predicate. `\`, `%`, `_`, and `!` in `q` are escaped and matched literally.
- Authorization uses the JWT `teamId` claim. That claim can be up to 15 minutes stale after an admin moves a user. This is an accepted trade-off: services do not call Identity on each request, and the access token TTL is 15 minutes.

## D20 — Phase 3 Event Tracking

Files:

- `services/pom.xml` — module `event-tracking-service`
- `services/event-tracking-service/**` — events, transactional outbox, publisher, tests
- `scripts/localstack-init.sh` — creates the EventBridge bus only. Phase 4 adds rules, queues, and Lambdas
- `docker-compose.yml` — mounts that script into LocalStack's ready hook

Assumptions:

- Context path is `/api/events`. Mappings are `POST /events` and `GET /events/me`.
- `userId` and `teamId` come from the JWT. A body that includes either field is 400 `rejected_field`. A missing `teamId` claim is 400 `team_required`, because the `ActivityCompleted` schema requires `teamId`.
- The service does not call Habit Service. `habitId` is stored as given. The caller can only attribute the event to themselves, because the user id is the JWT subject. A later phase can check that the habit belongs to that user.
- Idempotency-Key is required. Uniqueness is `(user_id, idempotency_key)`, not the key alone. A repeat with the same body returns the original event. D21 changes a different body to 409.
- `occurredAt` is stored as `timestamptz` in UTC. It may be up to 2 minutes ahead of the server clock and no more than 7 days old.
- The event row and the outbox row commit in one transaction. The publisher runs every 2 seconds in its own transaction, locks unpublished rows with `FOR UPDATE SKIP LOCKED`, and sets `published_at` only for entries EventBridge accepts. A thrown `PutEvents` rolls the publisher transaction back, so a crash mid-publish leaves the rows unpublished. Delivery is at-least-once. Phase 4 Lambdas dedupe by `eventId`.
- A streak day is the UTC calendar date of `occurredAt`. D21 makes that zone configurable and supersedes this bullet.
- EventBridge endpoint, bus name, region, source, and detail-type are configuration. LocalStack dummy credentials `test`/`test` are placeholders for the local bus, not AWS keys.
- `GET /events/me` returns only the caller's rows. `from` and `to` are inclusive UTC dates on `occurredAt`. `activityType` is a case-insensitive exact match.

## D21 — Phase 3 follow-up

- A repeated idempotency key with a different body returns 409. The same body returns the original event. A concurrent pair with the same key and body produces one row. The unique-constraint violation is caught and resolved to that result, not a 500.
- `eventId` in the outbox payload is the activity row id chosen at insert. Republishing the same row sends that same payload. Lambdas can dedupe on it.
- Each unpublished row has `attempts`, `next_attempt_at`, and `failed_at`. A failed entry backs off and is retried. After 5 attempts, or immediately when the payload is over 256 KB, the row is marked failed and one JSON line is logged: `{"event":"OutboxPublishFailed","outboxId":"...","attempts":N}`. A failed or backed-off row is not selected, so it does not block the rest of the batch. A thrown `PutEvents` still rolls back without incrementing attempts, so a crash is retried.
- Each publish call sends at most 10 entries, which is EventBridge's `PutEvents` limit.
- A scheduled cleanup deletes rows whose `published_at` is older than 7 days. Unpublished and failed rows stay.
- `TEAMPULSE_STREAK_ZONE` selects the streak calendar, default `UTC`. A demo in India should set `Asia/Kolkata`. With UTC, an activity before 05:30 IST falls on the previous streak day.
- Approved and applied: `activityDate` is an optional `YYYY-MM-DD` string on `ActivityCompleted`. Event Tracking sets it to the calendar date of `occurredAt` in `TEAMPULSE_STREAK_ZONE` when it writes the outbox payload. Payloads written before this field stay valid because it is not required. Consumers use `activityDate` when it is present and otherwise the UTC date of `occurredAt`. They do not recompute the date in another zone.

## D22 — Phase 4 Lambdas

Files:

- `lambdas/streak-badge-processor`, `lambdas/analytics-aggregator`, `lambdas/reminder-scheduler`, `lambdas/common`
- `scripts/localstack-init.sh` — tables, queues, rules, and the three functions
- `scripts/simulate-activity.sh` and `scripts/simulate-activity.ps1` — put `ActivityCompleted` on the local bus
- `docker-compose.yml` — Docker socket so LocalStack can start Lambda containers on Docker Desktop

Assumptions:

- Handlers are Python 3.12 and are tested with moto. `make test` and `make verify` run pytest. They do not need LocalStack.
- `streak-badge-processor` validates `detail` against `contracts/events/activity-completed.schema.json`. The streak day is `activityDate` when present, otherwise the UTC date of `occurredAt`. The Lambda does not read `TEAMPULSE_STREAK_ZONE`.
- The same calendar day does not increment a streak. A gap of more than one day resets it to 1. An older day never lowers it. Milestones 3, 7, and 30 emit `StreakUpdated` once each for that user and activity type.
- Badge rules ship in the function: `FIRST_ACTIVITY`, `STREAK_3`, `STREAK_7`, `STREAK_30`. `BADGE_RULES` can replace that JSON.
- A present `challengeId` emits `ChallengeProgressUpdated` with `deltaScore` 1 per activity, not the activity `value`. One completed activity is one point.
- Idempotency is a conditional write to `ProcessedEvents`. The streak update and the stored outcome commit together. A retry after a crash before the emit still finishes the emit and does not apply the streak twice. Analytics claims `analytics#` plus the event id so it does not collide with the streak claim. A finished event is a no-op.
- `TeamDailyAggregate` stores `teamId`, `sk`, `activeMembers`, `totalCount`, and `totalValue` only. Active members are counted by a conditional write of a salted SHA-256 of the user id and the date into `TeamActiveMarker`. That table is separate. The Insight role is not granted access to it.
- `reminder-scheduler` runs daily. It emits `ReminderDue` for a `UserStreak` row whose streak is above 0 and whose last activity is not today. It does not read notification preferences. The Notification Service applies those later. A second run the same day does not emit again.
- Invalid details are logged as `PoisonMessage` and raised. EventBridge retries at most twice, then the Lambda target DLQ receives the event. Both worker queues use a DLQ with `maxReceiveCount` 3. Logs are one JSON object per line.
- LocalStack's Lambda executor needs the Docker socket, which Compose mounts. If function deploy fails, the init script logs `LocalStackLambdaSkipped` and leaves the bus, tables, and queues in place. The handlers remain fully covered by pytest.

## D23 — Phase 4 follow-up

- `MARKER_SALT` is required. Locally it is an environment variable (`MARKER_SALT` in Compose, overridable). In AWS the function reads `MARKER_SALT_SECRET` from Secrets Manager when the env var is absent. The hash function has no built-in salt.
- Reminder selection queries the `reminder-index` on `UserStreak` (`reminderPk = ACTIVE`, `lastActivityDate` before today). It does not scan the table. "Today" is the calendar date in `TEAMPULSE_STREAK_ZONE`, and that zone defaults to UTC.
- Streak dedupe lives only on `ProcessedEvents`. `UserStreak` no longer appends `appliedEventIds`, so the row does not grow with every event.
- Each Lambda target retries at most twice and then sends the event to `lambda-dlq`. A handler that rejects a detail also sends that message to `lambda-dlq` and returns, so a poison event is not retried forever.

## D24 — Challenge progress and the name claim

- `ChallengeProgressUpdated` requires `sourceEventId` (the `ActivityCompleted` `eventId`) and `activityDate` (`YYYY-MM-DD`). The streak Lambda copies both from the activity it just processed.
- The Identity access token includes `name`, the user's display name. Challenge joins and individual leaderboards use that claim. They do not trust a name sent in the body.

## D25 — Phase 5 Challenge Service

Joining a challenge is an opt-in to showing your display name and score. The team leaderboard (`scope=team`) is visible to every authenticated user and returns `teamId` and `score`. The individual leaderboard (`scope=individual`) is visible only to participants of that challenge and returns `displayName` and `score`. It has no email and no user id. A manager who has not joined gets the same `{"error":"not_found"}` body as a missing challenge. A missing challenge and a hidden leaderboard are not distinguishable.

Assumptions:

- The service listens on port 8083 with context path `/api/challenges`. Controller mappings follow the habit service, so the public paths are `/api/challenges/challenges` and `/api/challenges/badges/me`. The application enables scheduling itself so the SQS poller runs. A blank queue URL makes that poll a no-op.
- Challenge status is derived from the UTC date and `start_date` / `end_date`. It is not stored. `UPCOMING` is before the start, `ACTIVE` includes both endpoints, and `ENDED` is after the end. `q` is a case-insensitive literal contains on the title, so `%`, `_`, and `\` are not wildcards. `from` and `to` keep a challenge when its window overlaps that inclusive range.
- `POST /challenges` is ADMIN or MANAGER. `userId`, `teamId`, and `name` on a join come from the JWT. A body that includes any of those fields is 400 `rejected_field`. A missing `teamId` is 400 `team_required`. A missing `name` is 400 `name_required`. A second join by the same user returns 200 and does not add a row.
- Progress is an SQS poll of `challenge-progress-q`. The body is the EventBridge envelope. `detail` may be an object or a JSON string. Dedupe inserts `processed_events.source_event_id` in the same transaction as the `team_scores` and `individual_scores` updates. A duplicate key rolls that transaction back, so a redelivery adds the score once. A non-participant, an unknown challenge, or an `activityDate` outside the challenge window is logged as one JSON line (`ProgressIgnored`) and the source id is recorded, so the message is acknowledged and not retried. A malformed body is not recorded and is not deleted. The queue's existing redrive policy (`maxReceiveCount` 3) sends it to `challenge-progress-dlq`. The poller does not loop on it.
- The score is the event `deltaScore`, added to the event's `teamId` and to the participant. The display name is the name stored at join.
- `BadgeAwarded` handling and the daily point cap are in D26. `GET /badges/me` returns the caller's awards.
- Demo challenges are inserted by Flyway `V2__Seed` only when the `dev` profile adds that migration location. Tests and local dev use it. Other profiles do not. Dates are computed from the UTC date at startup: one window contains today, one starts later, and one has already ended.

## D26 — Phase 5 follow-up

- Every challenge endpoint requires a valid JWT. A missing or invalid token is 401.
- `ChallengeProgressUpdated` requires `activityType`. The streak Lambda copies it from the activity. The consumer ignores a message whose type does not match the challenge, unless the challenge activity type is blank, and logs `ProgressIgnored` with reason `activity_type`.
- `BadgeAwarded` is delivered to `notification-q` and to `challenge-badge-q`. The badge queue has a DLQ with `maxReceiveCount` 3. The Challenge Service writes `user_badges` and dedupes on `(user_id, badge_id)` for the catalog code. The catalog rows are `FIRST_ACTIVITY`, `STREAK_3`, `STREAK_7`, and `STREAK_30`, the same codes the Lambda emits. `GET /badges/me` returns those awards.
- Activity is self-reported. The mitigation is a cap on points per user, per challenge, per activity date. The default is 10 (`CHALLENGE_DAILY_POINT_CAP`). Points above the cap are not added, and the consumer logs `DailyCap`. The source event is still recorded so a redelivery does not retry the overflow.
- An `activityDate` before the participant's join date does not count. The join date is the UTC calendar date of `joined_at`. The same day counts. The consumer logs `ProgressIgnored` with reason `before_join`.

## D27 — Phase 6 Insight Service

The team and org endpoints read `TeamDailyAggregate` only. They do not read `UserStreak`, `UserDailyStat`, or `TeamActiveMarker`. `/insights/me` queries the caller's `UserStreak` and `UserDailyStat` by the JWT `sub`. A day is `{"date", "activityType", "suppressed": true}` with no numbers when `activeMembers` is below `MIN_COHORT_SIZE` (default 5). Totals add only the days that are not suppressed. If every returned day is suppressed, the body says so and omits totals.

Assumptions:

- The service listens on port 8085 with context path `/api/insights`. Mappings follow the other services, so the public paths are `/api/insights/insights/me`, `/api/insights/insights/team/{teamId}`, and `/api/insights/insights/org`.
- There is no RDS schema. DynamoDB access is `Query` and `GetItem` only. The IAM policy is `infra/policies/insight-service.json`: those two actions on `UserStreak`, `UserDailyStat`, and `TeamDailyAggregate`. It does not allow `Scan` and it does not name `TeamActiveMarker`.
- The org view needs the set of team ids. Scanning `TeamDailyAggregate` is not allowed. The analytics Lambda adds each team id to one item, `teamId=__registry__`, `sk=teams`, with a string set `teamIds`. The Insight Service loads that item with `GetItem` and then queries each team. The registry id is not a team, and it is not returned as a leaderboard or a user.
- A missing `from` or `to` means the last 30 days through today UTC, inclusive. A window longer than 90 days is 400 `window_too_large`.
- A manager may read only `teamId` from the JWT. A manager with no `teamId` is 403, as is an employee on the team or org endpoints. Admin may read any team and the org view.
- `scripts/seed-insights.py` is a dev-only loader for local DynamoDB. It writes 14 days for Alpha and Tiny, plus one caller's streak and daily counts. It is not part of startup.

## D28 — Phase 6 follow-up

- The k check counts distinct people. The analytics Lambda writes `sk = {date}#ALL` on `TeamDailyAggregate`. Its `activeMembers` increases once per person per day, using the existing `TeamActiveMarker` (one marker per person and date, whatever the activity type). When `activityType` is omitted, team and org views use that row. A filtered view still uses `{date}#{activityType}`. The Insight Service does not read `TeamActiveMarker`.
- Org totals add a team-day only when that team's own cohort is at least k. A suppressed team's counts are not in the org numbers, so they cannot be recovered by subtracting the visible teams.
- `__registry__` is skipped when listing teams and is not a valid path id. A path `teamId` that is not a UUID is 400.
- Every insight response sets `Cache-Control: no-store`. `from` after `to`, an unparseable date, and an `activityType` longer than 64 characters are 400.
- The privacy scan walks the JSON. Seeded user ids, emails, and display names must be absent. So must any other UUID, except the `teamId` field, and any email-shaped string.
- `scripts/seed-insights.py` alternates visible Alpha days (6 people) with suppressed ones (2) and always writes Tiny at 3. It exits if the endpoint host is not `localhost`, `127.0.0.1`, or `host.docker.internal`.

