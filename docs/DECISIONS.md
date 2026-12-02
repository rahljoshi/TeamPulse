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

## D5 — Local Postgres has no committed password

One Postgres 16 instance, database `teampulse`, schemas `identity`, `habit`, `challenge`, `tracking`, `notification`. Auth is `trust` on the published port so the compose file does not contain a password. This is local-only. Per-service database roles and Secrets Manager credentials arrive with the services and Terraform, not in Phase 0.

Insight Service has no schema (it uses DynamoDB).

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

The workspace is not a git repository. PLAN.md section 8.5 says the one-time `git init`, remote, branch, and `git config core.hooksPath .githooks` are run by the owner before Phase 0. This phase does not initialize git, does not change git config, and does not commit. The pre-push hook file is in the tree for that setup. The phase commit, tag `phase-0`, and push happen after you say "next", once the repo and branch exist.

## D9 — Docker is not installed here

Docker is not on PATH, and Docker Desktop was not installed as part of this phase (it needs an elevated installer and usually a new WSL distro). `make up` is implemented with healthchecks and `docker compose up -d --wait`. It could not be executed on this machine. `make verify` does not need Docker.

## D10 — Docs and OpenAPI deferred

`docs/EVENTS.md` and `docs/DECISIONS.md` are written now. `ARCHITECTURE.md`, `API.md`, `SECURITY.md`, and `TRADEOFFS.md` are Phase 12. `contracts/openapi/` is an empty directory until each service exists.

## D11 — Contract lint uses Node

Python is not installed. `make lint` / `make verify` run `node scripts/validate-contracts.mjs`, which checks that each schema parses, is strict, and has the required fields from D7. Node is already installed, including on GitHub-hosted runners.

## D12 — `PLAN.md.md` kept

`PLAN.md` is the file the layout specifies. `PLAN.md.md` was already in the workspace and is left in place so the original paste is not deleted.

## D13 — CI skeleton scope

`.github/workflows/ci.yml` checks out the repo, uses Temurin 21 and Node 22, and runs `make verify`. Image publish, Terraform, and deploy wait for later phases.
