# Event contracts

Machine-readable source of truth: `contracts/events/*.schema.json`. This document mirrors those schemas. Producers and consumers must validate the EventBridge `detail` object against the matching schema.

## Bus

| Item | Value |
|---|---|
| EventBridge bus | `teampulse-bus` |
| Detail document | the JSON object in `detail` (not the full EventBridge envelope) |

`source` and `detail-type` live on the envelope. They are not fields inside `detail`.

Identifiers are UUID strings. Optional fields are omitted when they do not apply (they are not `null`). Unknown properties are rejected (`additionalProperties: false`).

## Events

### `ActivityCompleted`

| | |
|---|---|
| detail-type | `ActivityCompleted` |
| source | `teampulse.tracking` |
| producer | Event Tracking Service (transactional outbox) |
| schema | `contracts/events/activity-completed.schema.json` |

| Field | Required | Type |
|---|---|---|
| `eventId` | yes | uuid |
| `userId` | yes | uuid |
| `teamId` | yes | uuid |
| `habitId` | yes | uuid |
| `challengeId` | no | uuid |
| `activityType` | yes | string (1–64) |
| `value` | yes | number `>= 0` |
| `occurredAt` | yes | date-time |
| `activityDate` | no | date (`YYYY-MM-DD`), calendar date of `occurredAt` in `TEAMPULSE_STREAK_ZONE` |

### `StreakUpdated`

| | |
|---|---|
| detail-type | `StreakUpdated` |
| source | `teampulse.processor` |
| producer | Lambda `streak-badge-processor` |
| schema | `contracts/events/streak-updated.schema.json` |

| Field | Required | Type |
|---|---|---|
| `userId` | yes | uuid |
| `activityType` | yes | string (1–64) |
| `currentStreak` | yes | integer `>= 0` |
| `milestone` | no | integer, one of `3`, `7`, `30` |

### `BadgeAwarded`

| | |
|---|---|
| detail-type | `BadgeAwarded` |
| source | `teampulse.processor` |
| producer | Lambda `streak-badge-processor` |
| schema | `contracts/events/badge-awarded.schema.json` |

| Field | Required | Type |
|---|---|---|
| `userId` | yes | uuid |
| `badgeCode` | yes | string (1–64) |
| `awardedAt` | yes | date-time |

### `ChallengeProgressUpdated`

| | |
|---|---|
| detail-type | `ChallengeProgressUpdated` |
| source | `teampulse.processor` |
| producer | Lambda `streak-badge-processor` |
| schema | `contracts/events/challenge-progress-updated.schema.json` |

| Field | Required | Type |
|---|---|---|
| `challengeId` | yes | uuid |
| `userId` | yes | uuid |
| `teamId` | yes | uuid |
| `deltaScore` | yes | number (may be negative) |
| `sourceEventId` | yes | uuid, the `eventId` of the `ActivityCompleted` event |
| `activityDate` | yes | date (`YYYY-MM-DD`) of that activity |
| `activityType` | yes | string (1–64), copied from the activity |

### `ReminderDue`

| | |
|---|---|
| detail-type | `ReminderDue` |
| source | `teampulse.scheduler` |
| producer | Lambda `reminder-scheduler` |
| schema | `contracts/events/reminder-due.schema.json` |

| Field | Required | Type |
|---|---|---|
| `userId` | yes | uuid |
| `habitId` | no | uuid |

## Routing

| Match | Target |
|---|---|
| `ActivityCompleted` | Lambda `streak-badge-processor` and Lambda `analytics-aggregator` |
| `ChallengeProgressUpdated` | SQS `challenge-progress-q` |
| `StreakUpdated`, `BadgeAwarded`, `ReminderDue` | SQS `notification-q` |
| `BadgeAwarded` | SQS `challenge-badge-q` as well as `notification-q` |

Each queue has a dead-letter queue with `maxReceiveCount=3`. A CloudWatch alarm fires when DLQ depth is greater than 0.

## Lambda behavior (contract-level)

- `streak-badge-processor`: skip the event if `eventId` is already in `ProcessedEvents`. Update `UserStreak` with consecutive-day logic. On milestone 3/7/30 or a matched badge rule, emit `StreakUpdated` and/or `BadgeAwarded`. If `challengeId` is present, emit `ChallengeProgressUpdated`.
- `analytics-aggregator`: idempotent upsert of `UserDailyStat` and atomic add into `TeamDailyAggregate`. Active-member counting must not double-count and must not store a raw `userId` on the aggregate item.
- `reminder-scheduler`: daily schedule. Emit `ReminderDue` for users who have reminders enabled and no activity today.

Wiring rules, queues, and the three Lambdas is `scripts/localstack-init.sh`. It runs when LocalStack is ready. Terraform for the same resources is Phase 11.
