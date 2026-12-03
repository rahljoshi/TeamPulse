"""Dev-only demo data for the Insight Service charts.

Writes rows into local DynamoDB. Refuses any endpoint that is not local.
Run: AWS_ENDPOINT_URL=http://localhost:4566 python scripts/seed-insights.py
"""

import os
import sys
from datetime import date, timedelta
from urllib.parse import urlparse

import boto3

ENDPOINT = os.environ.get("AWS_ENDPOINT_URL", "http://localhost:4566")
ALPHA = "10000000-0000-4000-8000-000000000001"
TINY = "10000000-0000-4000-8000-000000000003"
CALLER = "00000000-0000-4000-8000-000000000011"
LOCAL_HOSTS = {"localhost", "127.0.0.1", "host.docker.internal"}


def require_local(endpoint):
    host = urlparse(endpoint).hostname
    if host not in LOCAL_HOSTS:
        print(f"refusing non-local endpoint {endpoint}", file=sys.stderr)
        raise SystemExit(1)


def plan(today):
    days = []
    for offset in range(14):
        day = (today - timedelta(days=offset)).isoformat()
        visible = offset % 2 == 0
        days.append((day, 6 if visible else 2, 3))
    return days


def main():
    require_local(ENDPOINT)
    dynamo = client()
    today = date.today()
    for day, alpha_members, tiny_members in plan(today):
        put_team(dynamo, ALPHA, day, "ALL", alpha_members, alpha_members * 2, alpha_members * 3)
        put_team(dynamo, ALPHA, day, "RUN", alpha_members, alpha_members, alpha_members)
        put_team(dynamo, TINY, day, "ALL", tiny_members, tiny_members, tiny_members)
        put_team(dynamo, TINY, day, "RUN", tiny_members, tiny_members, tiny_members)
        put_stat(dynamo, CALLER, day, "RUN", count=1, value=2)
    dynamo.put_item(
        TableName="UserStreak",
        Item={
            "userId": {"S": CALLER},
            "activityType": {"S": "RUN"},
            "currentStreak": {"N": "4"},
            "longestStreak": {"N": "6"},
            "lastActivityDate": {"S": today.isoformat()},
        },
    )
    dynamo.update_item(
        TableName="TeamDailyAggregate",
        Key={"teamId": {"S": "__registry__"}, "sk": {"S": "teams"}},
        UpdateExpression="ADD teamIds :teams",
        ExpressionAttributeValues={":teams": {"SS": [ALPHA, TINY]}},
    )
    print(f"seeded 14 days for Alpha and Tiny ending {today.isoformat()}")


def client():
    return boto3.client(
        "dynamodb",
        endpoint_url=ENDPOINT,
        region_name=os.environ.get("AWS_DEFAULT_REGION", "us-east-1"),
        aws_access_key_id="test",
        aws_secret_access_key="test",
    )


def put_team(dynamo, team, day, activity, members, count, value):
    dynamo.put_item(
        TableName="TeamDailyAggregate",
        Item={
            "teamId": {"S": team},
            "sk": {"S": f"{day}#{activity}"},
            "activeMembers": {"N": str(members)},
            "totalCount": {"N": str(count)},
            "totalValue": {"N": str(value)},
        },
    )


def put_stat(dynamo, user, day, activity, count, value):
    dynamo.put_item(
        TableName="UserDailyStat",
        Item={
            "userId": {"S": user},
            "sk": {"S": f"{day}#{activity}"},
            "count": {"N": str(count)},
            "value": {"N": str(value)},
        },
    )


if __name__ == "__main__":
    main()
