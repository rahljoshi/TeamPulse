#!/bin/sh
# Put one ActivityCompleted per day on the local bus.
# Usage: scripts/simulate-activity.sh [userId] [teamId] [days]
set -eu
USER_ID="${1:-00000000-0000-4000-8000-000000000011}"
TEAM_ID="${2:-10000000-0000-4000-8000-000000000001}"
DAYS="${3:-3}"
ENDPOINT="${AWS_ENDPOINT_URL:-http://localhost:4566}"
BUS="${EVENTBRIDGE_BUS_NAME:-teampulse-bus}"
export USER_ID TEAM_ID DAYS ENDPOINT BUS
python - <<'PY'
import json, os
from datetime import datetime, timedelta, timezone
import boto3

user = os.environ["USER_ID"]
team = os.environ["TEAM_ID"]
days = int(os.environ["DAYS"])
endpoint = os.environ["ENDPOINT"]
bus = os.environ["BUS"]
client = boto3.client(
    "events",
    region_name=os.environ.get("AWS_DEFAULT_REGION", "us-east-1"),
    endpoint_url=endpoint,
    aws_access_key_id=os.environ.get("AWS_ACCESS_KEY_ID", "test"),
    aws_secret_access_key=os.environ.get("AWS_SECRET_ACCESS_KEY", "test"),
)
start = datetime.now(timezone.utc).date() - timedelta(days=days - 1)
entries = []
for offset in range(days):
    day = start + timedelta(days=offset)
    detail = {
        "eventId": f"00000000-0000-4000-8000-{offset + 1:012d}",
        "userId": user,
        "teamId": team,
        "habitId": "20000000-0000-4000-8000-000000000001",
        "activityType": "RUN",
        "value": 1,
        "occurredAt": f"{day.isoformat()}T12:00:00Z",
        "activityDate": day.isoformat(),
    }
    entries.append(
        {
            "EventBusName": bus,
            "Source": "teampulse.tracking",
            "DetailType": "ActivityCompleted",
            "Detail": json.dumps(detail),
        }
    )
result = client.put_events(Entries=entries)
print(json.dumps({"event": "SimulatedActivity", "days": days, "failed": result["FailedEntryCount"]}))
PY
