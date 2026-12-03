import json
import os
from datetime import datetime
from zoneinfo import ZoneInfo

import boto3
from botocore.exceptions import ClientError

from common.contract import validate_detail
from common.log import log_event


def handler(event, context):
    zone_name = os.environ.get("TEAMPULSE_STREAK_ZONE", "UTC")
    today = datetime.now(ZoneInfo(zone_name)).date().isoformat()
    table = boto3.resource("dynamodb").Table(os.environ["USER_STREAK_TABLE"])
    sent = 0
    start_key = None
    while True:
        page = table.scan(**({"ExclusiveStartKey": start_key} if start_key else {}))
        for item in page.get("Items", []):
            if int(item.get("currentStreak", 0)) <= 0:
                continue
            if item.get("lastActivityDate") == today:
                continue
            if item.get("lastReminderDate") == today:
                continue
            if _claim_reminder(table, item, today):
                put_events([_entry(item["userId"])])
                sent += 1
        start_key = page.get("LastEvaluatedKey")
        if not start_key:
            break
    log_event("RemindersSent", count=sent, activityDate=today)
    return {"sent": sent}


def _claim_reminder(table, item, today):
    try:
        table.update_item(
            Key={"userId": item["userId"], "activityType": item["activityType"]},
            UpdateExpression="SET lastReminderDate = :d",
            ConditionExpression="attribute_not_exists(lastReminderDate) OR lastReminderDate <> :d",
            ExpressionAttributeValues={":d": today},
        )
        return True
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "ConditionalCheckFailedException":
            raise
        return False


def put_events(entries):
    for entry in entries:
        validate_detail(entry["DetailType"], json.loads(entry["Detail"]))
    boto3.client("events").put_events(Entries=entries)


def _entry(user_id):
    return {
        "EventBusName": os.environ["EVENT_BUS_NAME"],
        "Source": "teampulse.scheduler",
        "DetailType": "ReminderDue",
        "Detail": json.dumps({"userId": user_id}),
    }
