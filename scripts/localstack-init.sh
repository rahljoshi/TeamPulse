#!/bin/sh
# Creates the bus, DynamoDB tables, queues, rules, and Lambdas.
# Phase 4 extends the Phase 3 bus step. A failed Lambda deploy does not remove the bus.
set -eu
BUS_NAME="${EVENTBRIDGE_BUS_NAME:-teampulse-bus}"
REGION="${AWS_DEFAULT_REGION:-us-east-1}"
ROOT="${TEAMPULSE_ROOT:-/opt/teampulse}"
ROLE="arn:aws:iam::000000000000:role/teampulse-lambda"
ENDPOINT="${AWS_ENDPOINT_URL:-http://host.docker.internal:4566}"

if ! awslocal events describe-event-bus --name "$BUS_NAME" --region "$REGION" >/dev/null 2>&1; then
  awslocal events create-event-bus --name "$BUS_NAME" --region "$REGION"
fi

table_exists() {
  awslocal dynamodb describe-table --table-name "$1" --region "$REGION" >/dev/null 2>&1
}

if ! table_exists UserStreak; then
  awslocal dynamodb create-table --region "$REGION" \
    --table-name UserStreak \
    --attribute-definitions AttributeName=userId,AttributeType=S AttributeName=activityType,AttributeType=S AttributeName=reminderPk,AttributeType=S AttributeName=lastActivityDate,AttributeType=S \
    --key-schema AttributeName=userId,KeyType=HASH AttributeName=activityType,KeyType=RANGE \
    --global-secondary-indexes '[{"IndexName":"reminder-index","KeySchema":[{"AttributeName":"reminderPk","KeyType":"HASH"},{"AttributeName":"lastActivityDate","KeyType":"RANGE"}],"Projection":{"ProjectionType":"ALL"}}]' \
    --billing-mode PAY_PER_REQUEST
elif ! awslocal dynamodb describe-table --table-name UserStreak --region "$REGION" --query "Table.GlobalSecondaryIndexes[].IndexName" --output text | grep -q reminder-index; then
  awslocal dynamodb update-table --region "$REGION" --table-name UserStreak \
    --attribute-definitions AttributeName=userId,AttributeType=S AttributeName=activityType,AttributeType=S AttributeName=reminderPk,AttributeType=S AttributeName=lastActivityDate,AttributeType=S \
    --global-secondary-index-updates '[{"Create":{"IndexName":"reminder-index","KeySchema":[{"AttributeName":"reminderPk","KeyType":"HASH"},{"AttributeName":"lastActivityDate","KeyType":"RANGE"}],"Projection":{"ProjectionType":"ALL"}}}]'
fi
if ! table_exists UserDailyStat; then
  awslocal dynamodb create-table --region "$REGION" \
    --table-name UserDailyStat \
    --attribute-definitions AttributeName=userId,AttributeType=S AttributeName=sk,AttributeType=S \
    --key-schema AttributeName=userId,KeyType=HASH AttributeName=sk,KeyType=RANGE \
    --billing-mode PAY_PER_REQUEST
fi
if ! table_exists TeamDailyAggregate; then
  awslocal dynamodb create-table --region "$REGION" \
    --table-name TeamDailyAggregate \
    --attribute-definitions AttributeName=teamId,AttributeType=S AttributeName=sk,AttributeType=S \
    --key-schema AttributeName=teamId,KeyType=HASH AttributeName=sk,KeyType=RANGE \
    --billing-mode PAY_PER_REQUEST
fi
if ! table_exists ProcessedEvents; then
  awslocal dynamodb create-table --region "$REGION" \
    --table-name ProcessedEvents \
    --attribute-definitions AttributeName=eventId,AttributeType=S \
    --key-schema AttributeName=eventId,KeyType=HASH \
    --billing-mode PAY_PER_REQUEST
  awslocal dynamodb update-time-to-live --region "$REGION" \
    --table-name ProcessedEvents \
    --time-to-live-specification "Enabled=true,AttributeName=ttl"
fi
if ! table_exists TeamActiveMarker; then
  awslocal dynamodb create-table --region "$REGION" \
    --table-name TeamActiveMarker \
    --attribute-definitions AttributeName=markerId,AttributeType=S \
    --key-schema AttributeName=markerId,KeyType=HASH \
    --billing-mode PAY_PER_REQUEST
  awslocal dynamodb update-time-to-live --region "$REGION" \
    --table-name TeamActiveMarker \
    --time-to-live-specification "Enabled=true,AttributeName=ttl"
fi

queue_url() {
  awslocal sqs get-queue-url --queue-name "$1" --region "$REGION" --query QueueUrl --output text 2>/dev/null || true
}

queue_arn() {
  awslocal sqs get-queue-attributes --queue-url "$1" --attribute-names QueueArn --region "$REGION" --query Attributes.QueueArn --output text
}

ensure_queue() {
  name="$1"
  url="$(queue_url "$name")"
  if [ -z "$url" ]; then
    url="$(awslocal sqs create-queue --queue-name "$name" --region "$REGION" --query QueueUrl --output text)"
  fi
  printf '%s' "$url"
}

ensure_worker_queue() {
  name="$1"
  dlq="$2"
  dlq_url="$(ensure_queue "$dlq")"
  dlq_arn="$(queue_arn "$dlq_url")"
  url="$(queue_url "$name")"
  if [ -z "$url" ]; then
    url="$(awslocal sqs create-queue --queue-name "$name" --region "$REGION" \
      --attributes "{\"RedrivePolicy\":\"{\\\"deadLetterTargetArn\\\":\\\"$dlq_arn\\\",\\\"maxReceiveCount\\\":\\\"3\\\"}\"}" \
      --query QueueUrl --output text)"
  fi
  printf '%s' "$url"
}

CHALLENGE_URL="$(ensure_worker_queue challenge-progress-q challenge-progress-dlq)"
BADGE_URL="$(ensure_worker_queue challenge-badge-q challenge-badge-dlq)"
NOTIFICATION_URL="$(ensure_worker_queue notification-q notification-dlq)"
LAMBDA_DLQ_URL="$(ensure_queue lambda-dlq)"
CHALLENGE_ARN="$(queue_arn "$CHALLENGE_URL")"
BADGE_ARN="$(queue_arn "$BADGE_URL")"
NOTIFICATION_ARN="$(queue_arn "$NOTIFICATION_URL")"
LAMBDA_DLQ_ARN="$(queue_arn "$LAMBDA_DLQ_URL")"

allow_events() {
  queue_url="$1"
  queue_arn="$2"
  awslocal sqs set-queue-attributes --queue-url "$queue_url" --region "$REGION" --attributes "{\"Policy\":\"{\\\"Version\\\":\\\"2012-10-17\\\",\\\"Statement\\\":[{\\\"Effect\\\":\\\"Allow\\\",\\\"Principal\\\":{\\\"Service\\\":\\\"events.amazonaws.com\\\"},\\\"Action\\\":\\\"sqs:SendMessage\\\",\\\"Resource\\\":\\\"$queue_arn\\\"}]}\"}"
}

allow_events "$CHALLENGE_URL" "$CHALLENGE_ARN"
allow_events "$BADGE_URL" "$BADGE_ARN"
allow_events "$NOTIFICATION_URL" "$NOTIFICATION_ARN"
allow_events "$LAMBDA_DLQ_URL" "$LAMBDA_DLQ_ARN"

put_rule() {
  awslocal events put-rule --name "$1" --event-bus-name "$BUS_NAME" --region "$REGION" --event-pattern "$2" >/dev/null
}

put_rule activity-to-streak '{"source":["teampulse.tracking"],"detail-type":["ActivityCompleted"]}'
put_rule activity-to-analytics '{"source":["teampulse.tracking"],"detail-type":["ActivityCompleted"]}'
put_rule challenge-progress '{"source":["teampulse.processor"],"detail-type":["ChallengeProgressUpdated"]}'
put_rule notify-streak '{"source":["teampulse.processor"],"detail-type":["StreakUpdated"]}'
put_rule notify-badge '{"source":["teampulse.processor"],"detail-type":["BadgeAwarded"]}'
put_rule notify-reminder '{"source":["teampulse.scheduler"],"detail-type":["ReminderDue"]}'
awslocal events put-rule --name reminder-daily --region "$REGION" --schedule-expression "rate(1 day)" >/dev/null

target_queue() {
  awslocal events put-targets --rule "$1" --event-bus-name "$BUS_NAME" --region "$REGION" \
    --targets "[{\"Id\":\"$2\",\"Arn\":\"$3\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}}]" >/dev/null
}

target_queue challenge-progress challenge "$CHALLENGE_ARN"
target_queue notify-streak streak "$NOTIFICATION_ARN"
target_queue notify-reminder reminder "$NOTIFICATION_ARN"
awslocal events put-targets --rule notify-badge --event-bus-name "$BUS_NAME" --region "$REGION" \
  --targets "[{\"Id\":\"badge-notify\",\"Arn\":\"$NOTIFICATION_ARN\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}},{\"Id\":\"badge-challenge\",\"Arn\":\"$BADGE_ARN\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}}]" >/dev/null

deploy_lambda() {
  name="$1"
  source_dir="$2"
  zip_path="/tmp/${name}.zip"
  python3 - "$ROOT" "$source_dir" "$zip_path" <<'PY'
import sys, zipfile
from pathlib import Path
root, source_name, zip_path = sys.argv[1:]
root = Path(root)
source = root / "lambdas" / source_name
with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as archive:
    archive.write(source / "handler.py", "handler.py")
    for path in (root / "lambdas" / "common").glob("*.py"):
        archive.write(path, f"common/{path.name}")
    for path in (root / "contracts" / "events").glob("*.schema.json"):
        archive.write(path, f"contracts/events/{path.name}")
PY
  if awslocal lambda get-function --function-name "$name" --region "$REGION" >/dev/null 2>&1; then
    awslocal lambda update-function-code --function-name "$name" --region "$REGION" --zip-file "fileb://${zip_path}" >/dev/null
  else
    awslocal lambda create-function --function-name "$name" --region "$REGION" \
      --runtime python3.12 --handler handler.handler --role "$ROLE" \
      --timeout 30 --zip-file "fileb://${zip_path}" \
      --environment "Variables={USER_STREAK_TABLE=UserStreak,USER_DAILY_STAT_TABLE=UserDailyStat,TEAM_DAILY_AGGREGATE_TABLE=TeamDailyAggregate,PROCESSED_EVENTS_TABLE=ProcessedEvents,TEAM_ACTIVE_MARKER_TABLE=TeamActiveMarker,EVENT_BUS_NAME=$BUS_NAME,MARKER_SALT=$MARKER_SALT,TEAMPULSE_STREAK_ZONE=UTC,AWS_ENDPOINT_URL=$ENDPOINT,AWS_DEFAULT_REGION=$REGION,AWS_ACCESS_KEY_ID=test,AWS_SECRET_ACCESS_KEY=test}" >/dev/null
  fi
  arn="$(awslocal lambda get-function --function-name "$name" --region "$REGION" --query Configuration.FunctionArn --output text)"
  awslocal lambda add-permission --function-name "$name" --region "$REGION" \
    --statement-id "${name}-events" --action lambda:InvokeFunction \
    --principal events.amazonaws.com --source-arn "arn:aws:events:${REGION}:000000000000:rule/${BUS_NAME}/*" >/dev/null 2>&1 || true
  printf '%s' "$arn"
}

if [ -z "${MARKER_SALT:-}" ]; then
  echo '{"event":"LocalStackLambdaSkipped","reason":"MARKER_SALT is not set"}'
elif deploy_lambda streak-badge-processor streak-badge-processor \
  && deploy_lambda analytics-aggregator analytics-aggregator \
  && deploy_lambda reminder-scheduler reminder-scheduler; then
  STREAK_ARN="$(awslocal lambda get-function --function-name streak-badge-processor --region "$REGION" --query Configuration.FunctionArn --output text)"
  ANALYTICS_ARN="$(awslocal lambda get-function --function-name analytics-aggregator --region "$REGION" --query Configuration.FunctionArn --output text)"
  REMINDER_ARN="$(awslocal lambda get-function --function-name reminder-scheduler --region "$REGION" --query Configuration.FunctionArn --output text)"
  awslocal events put-targets --rule activity-to-streak --event-bus-name "$BUS_NAME" --region "$REGION" \
    --targets "[{\"Id\":\"streak\",\"Arn\":\"$STREAK_ARN\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}}]" >/dev/null
  awslocal events put-targets --rule activity-to-analytics --event-bus-name "$BUS_NAME" --region "$REGION" \
    --targets "[{\"Id\":\"analytics\",\"Arn\":\"$ANALYTICS_ARN\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}}]" >/dev/null
  awslocal events put-targets --rule reminder-daily --region "$REGION" \
    --targets "[{\"Id\":\"reminder\",\"Arn\":\"$REMINDER_ARN\",\"DeadLetterConfig\":{\"Arn\":\"$LAMBDA_DLQ_ARN\"},\"RetryPolicy\":{\"MaximumRetryAttempts\":2,\"MaximumEventAgeInSeconds\":3600}}]" >/dev/null
else
  echo '{"event":"LocalStackLambdaSkipped","reason":"deploy failed; handlers stay covered by pytest"}'
fi
