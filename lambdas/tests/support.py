import importlib.util
import os
import sys
from pathlib import Path

import boto3

ROOT = Path(__file__).resolve().parents[1]
REPO = ROOT.parent
sys.path.insert(0, str(ROOT))

os.environ.setdefault("AWS_DEFAULT_REGION", "us-east-1")
os.environ.setdefault("AWS_ACCESS_KEY_ID", "test")
os.environ.setdefault("AWS_SECRET_ACCESS_KEY", "test")
os.environ.setdefault("TEAMPULSE_CONTRACTS", str(REPO / "contracts" / "events"))


def load(module_name, relative):
    path = ROOT / relative
    spec = importlib.util.spec_from_file_location(module_name, path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[module_name] = module
    spec.loader.exec_module(module)
    return module


streak = load("streak_handler", "streak-badge-processor/handler.py")
analytics = load("analytics_handler", "analytics-aggregator/handler.py")
reminder = load("reminder_handler", "reminder-scheduler/handler.py")


def create_table(name, partition, sort=None):
    attributes = [{"AttributeName": partition, "AttributeType": "S"}]
    keys = [{"AttributeName": partition, "KeyType": "HASH"}]
    if sort:
        attributes.append({"AttributeName": sort, "AttributeType": "S"})
        keys.append({"AttributeName": sort, "KeyType": "RANGE"})
    boto3.client("dynamodb").create_table(
        TableName=name,
        AttributeDefinitions=attributes,
        KeySchema=keys,
        BillingMode="PAY_PER_REQUEST",
    )


def create_streak_table():
    boto3.client("dynamodb").create_table(
        TableName="UserStreak",
        AttributeDefinitions=[
            {"AttributeName": "userId", "AttributeType": "S"},
            {"AttributeName": "activityType", "AttributeType": "S"},
            {"AttributeName": "reminderPk", "AttributeType": "S"},
            {"AttributeName": "lastActivityDate", "AttributeType": "S"},
        ],
        KeySchema=[
            {"AttributeName": "userId", "KeyType": "HASH"},
            {"AttributeName": "activityType", "KeyType": "RANGE"},
        ],
        GlobalSecondaryIndexes=[
            {
                "IndexName": "reminder-index",
                "KeySchema": [
                    {"AttributeName": "reminderPk", "KeyType": "HASH"},
                    {"AttributeName": "lastActivityDate", "KeyType": "RANGE"},
                ],
                "Projection": {"ProjectionType": "ALL"},
            }
        ],
        BillingMode="PAY_PER_REQUEST",
    )


def activity(event_id, user, team, day, value=1, challenge=None, activity_date=None):
    detail = {
        "eventId": event_id,
        "userId": user,
        "teamId": team,
        "habitId": "20000000-0000-4000-8000-000000000001",
        "activityType": "RUN",
        "value": value,
        "occurredAt": f"{day}T20:00:00Z",
    }
    if activity_date is not None:
        detail["activityDate"] = activity_date
    if challenge is not None:
        detail["challengeId"] = challenge
    return detail


def run_both(detail):
    return streak.handler(detail, None), analytics.handler(detail, None)
