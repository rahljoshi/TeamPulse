"""Dev-only demo data for the Insight Service charts.

Writes Query/PutItem rows into the local DynamoDB tables. Do not point this at AWS.
Run: AWS_ENDPOINT_URL=http://localhost:4566 python scripts/seed-insights.py
"""

import os
from datetime import date, timedelta

import boto3

ENDPOINT = os.environ.get("AWS_ENDPOINT_URL", "http://localhost:4566")
ALPHA = "10000000-0000-4000-8000-000000000001"
TINY = "10000000-0000-4000-8000-000000000003"
CALLER = "00000000-0000-4000-8000-000000000011"


def client():
    return boto3.client(
        "dynamodb",
        endpoint_url=ENDPOINT,
        region_name=os.environ.get("AWS_DEFAULT_REGION", "us-east-1"),
        aws_access_key_id="test",
        aws_secret_access_key="test",
    )


def main():
    dynamo = client()
    today = date.today()
    teams = {ALPHA, TINY}
    for offset in range(14):
        day = (today - timedelta(days=offset)).isoformat()
        put_team(dynamo, ALPHA, day, "RUN", members=6, count=12, value=18)
        put_team(dynamo, TINY, day, "RUN", members=3, count=3, value=3)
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
        ExpressionAttributeValues={":teams": {"SS": list(teams)}},
    )
    print(f"seeded 14 days for Alpha and Tiny ending {today.isoformat()}")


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
