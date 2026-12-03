import json
import os
from datetime import date, datetime, timedelta, timezone

import boto3
from botocore.exceptions import ClientError

from common.contract import ContractError, validate_detail
from common.dates import activity_day
from common.log import log_event

MILESTONES = (3, 7, 30)
DEFAULT_BADGES = [
    {"code": "FIRST_ACTIVITY", "kind": "first"},
    {"code": "STREAK_3", "kind": "streak", "days": 3},
    {"code": "STREAK_7", "kind": "streak", "days": 7},
    {"code": "STREAK_30", "kind": "streak", "days": 30},
]


def handler(event, context):
    detail = event.get("detail", event)
    try:
        validate_detail("ActivityCompleted", detail)
    except ContractError as ex:
        log_event("PoisonMessage", processor="streak-badge-processor", reason=str(ex))
        _quarantine(event, ex)
        return {"poison": True}
    event_id = detail["eventId"]
    if not _claim(event_id):
        log_event("DuplicateEvent", processor="streak-badge-processor", eventId=event_id)
        return {"duplicate": True}
    outcome = _ensure_outcome(detail)
    _emit_once(detail, outcome)
    log_event("StreakProcessed", eventId=event_id, currentStreak=outcome["currentStreak"])
    return {"duplicate": False, "currentStreak": outcome["currentStreak"]}


def _quarantine(event, error):
    try:
        sqs = boto3.client("sqs")
        queue_url = os.environ.get("POISON_DLQ_URL")
        if not queue_url:
            queue_url = sqs.get_queue_url(
                QueueName=os.environ.get("POISON_DLQ_NAME", "lambda-dlq")
            )["QueueUrl"]
        sqs.send_message(
            QueueUrl=queue_url,
            MessageBody=json.dumps({"reason": str(error), "event": event}, default=str),
        )
    except Exception:
        raise error from None


def _claim(event_id):
    table = _table(os.environ["PROCESSED_EVENTS_TABLE"])
    try:
        table.put_item(
            Item={
                "eventId": event_id,
                "status": "pending",
                "ttl": _ttl(),
            },
            ConditionExpression="attribute_not_exists(eventId)",
        )
        return True
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "ConditionalCheckFailedException":
            raise
    item = table.get_item(Key={"eventId": event_id}).get("Item")
    return item is not None and item.get("status") != "done"


def _ensure_outcome(detail):
    table = _table(os.environ["PROCESSED_EVENTS_TABLE"])
    existing = table.get_item(Key={"eventId": detail["eventId"]}).get("Item") or {}
    if existing.get("outcome"):
        return json.loads(existing["outcome"])
    outcome = _plan(detail)
    try:
        _transact(detail, outcome)
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "TransactionCanceledException":
            raise
        stored = table.get_item(Key={"eventId": detail["eventId"]}).get("Item") or {}
        if not stored.get("outcome"):
            raise
        return json.loads(stored["outcome"])
    return outcome


def _plan(detail):
    day = activity_day(detail)
    table = _table(os.environ["USER_STREAK_TABLE"])
    current = table.get_item(
        Key={"userId": detail["userId"], "activityType": detail["activityType"]}
    ).get("Item")
    streak, longest, last, changed = _next_streak(current, day)
    awarded = set(current.get("milestones", [])) if current else set()
    owned = set(current.get("badges", [])) if current else set()
    milestone = None
    if changed and streak in MILESTONES and str(streak) not in awarded:
        milestone = streak
        awarded.add(str(streak))
    new_badges = []
    previous = int(current["currentStreak"]) if current else 0
    for rule in _badge_rules():
        code = rule["code"]
        if code in owned:
            continue
        if rule["kind"] == "first" and current is None:
            new_badges.append(code)
            owned.add(code)
        elif rule["kind"] == "streak" and changed and previous < rule["days"] <= streak:
            new_badges.append(code)
            owned.add(code)
    return {
        "userId": detail["userId"],
        "teamId": detail["teamId"],
        "activityType": detail["activityType"],
        "currentStreak": streak,
        "longestStreak": longest,
        "lastActivityDate": last,
        "milestones": sorted(awarded),
        "badges": sorted(owned),
        "newBadges": new_badges,
        "milestone": milestone,
        "challengeId": detail.get("challengeId"),
        "sourceEventId": detail["eventId"],
        "activityDate": day,
        "occurredAt": detail["occurredAt"],
    }


def _next_streak(current, day):
    if current is None:
        return 1, 1, day, True
    last = current["lastActivityDate"]
    streak = int(current["currentStreak"])
    longest = int(current["longestStreak"])
    new_day = date.fromisoformat(day)
    old_day = date.fromisoformat(last)
    if new_day == old_day or new_day < old_day:
        return streak, longest, last, False
    if new_day == old_day + timedelta(days=1):
        streak += 1
    else:
        streak = 1
    return streak, max(longest, streak), day, True


def _transact(detail, outcome):
    event_id = detail["eventId"]
    client = boto3.client("dynamodb")
    client.transact_write_items(
        TransactItems=[
            {
                "Update": {
                    "TableName": os.environ["USER_STREAK_TABLE"],
                    "Key": {
                        "userId": {"S": outcome["userId"]},
                        "activityType": {"S": outcome["activityType"]},
                    },
                    "UpdateExpression": (
                        "SET currentStreak = :c, longestStreak = :l, lastActivityDate = :d, "
                        "milestones = :m, badges = :b, reminderPk = :active "
                        "REMOVE appliedEventIds"
                    ),
                    "ExpressionAttributeValues": {
                        ":c": {"N": str(outcome["currentStreak"])},
                        ":l": {"N": str(outcome["longestStreak"])},
                        ":d": {"S": outcome["lastActivityDate"]},
                        ":m": {"L": [{"S": item} for item in outcome["milestones"]]},
                        ":b": {"L": [{"S": item} for item in outcome["badges"]]},
                        ":active": {"S": "ACTIVE"},
                    },
                }
            },
            {
                "Update": {
                    "TableName": os.environ["PROCESSED_EVENTS_TABLE"],
                    "Key": {"eventId": {"S": event_id}},
                    "UpdateExpression": "SET outcome = :o",
                    "ConditionExpression": "attribute_not_exists(outcome)",
                    "ExpressionAttributeValues": {":o": {"S": json.dumps(outcome)}},
                }
            },
        ]
    )


def _emit_once(detail, outcome):
    table = _table(os.environ["PROCESSED_EVENTS_TABLE"])
    item = table.get_item(Key={"eventId": detail["eventId"]}).get("Item") or {}
    if item.get("status") == "done":
        return
    if not item.get("effectsSent"):
        entries = _entries(outcome)
        if entries:
            _before_emit()
            put_events(entries)
        table.update_item(
            Key={"eventId": detail["eventId"]},
            UpdateExpression="SET effectsSent = :t, #s = :done",
            ExpressionAttributeNames={"#s": "status"},
            ExpressionAttributeValues={":t": True, ":done": "done"},
        )
        return
    table.update_item(
        Key={"eventId": detail["eventId"]},
        UpdateExpression="SET #s = :done",
        ExpressionAttributeNames={"#s": "status"},
        ExpressionAttributeValues={":done": "done"},
    )


def _before_emit():
    return None


def put_events(entries):
    boto3.client("events").put_events(Entries=entries)


def _entries(outcome):
    bus = os.environ["EVENT_BUS_NAME"]
    awarded_at = outcome["occurredAt"]
    entries = []
    if outcome["milestone"] is not None:
        entries.append(
            _entry(
                bus,
                "StreakUpdated",
                {
                    "userId": outcome["userId"],
                    "activityType": outcome["activityType"],
                    "currentStreak": outcome["currentStreak"],
                    "milestone": outcome["milestone"],
                },
            )
        )
    for code in outcome["newBadges"]:
        entries.append(
            _entry(
                bus,
                "BadgeAwarded",
                {"userId": outcome["userId"], "badgeCode": code, "awardedAt": awarded_at},
            )
        )
    if outcome.get("challengeId"):
        entries.append(
            _entry(
                bus,
                "ChallengeProgressUpdated",
                {
                    "challengeId": outcome["challengeId"],
                    "userId": outcome["userId"],
                    "teamId": outcome["teamId"],
                    "deltaScore": 1,
                    "sourceEventId": outcome["sourceEventId"],
                    "activityDate": outcome["activityDate"],
                    "activityType": outcome["activityType"],
                },
            )
        )
    for entry in entries:
        validate_detail(entry["DetailType"], json.loads(entry["Detail"]))
    return entries


def _entry(bus, detail_type, detail):
    return {
        "EventBusName": bus,
        "Source": "teampulse.processor",
        "DetailType": detail_type,
        "Detail": json.dumps(detail),
    }


def _badge_rules():
    raw = os.environ.get("BADGE_RULES")
    if not raw:
        return DEFAULT_BADGES
    return json.loads(raw)


def _table(name):
    return boto3.resource("dynamodb").Table(name)


def _ttl():
    return int(datetime.now(timezone.utc).timestamp()) + 30 * 24 * 3600
