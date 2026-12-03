import hashlib
import json
import os
from datetime import datetime, timezone
from decimal import Decimal

import boto3
from botocore.exceptions import ClientError

from common.contract import ContractError, validate_detail
from common.dates import activity_day
from common.log import log_event


def handler(event, context):
    detail = event.get("detail", event)
    try:
        validate_detail("ActivityCompleted", detail)
    except ContractError as ex:
        log_event("PoisonMessage", processor="analytics-aggregator", reason=str(ex))
        try:
            sqs = boto3.client("sqs")
            queue_url = os.environ.get("POISON_DLQ_URL")
            if not queue_url:
                queue_url = sqs.get_queue_url(
                    QueueName=os.environ.get("POISON_DLQ_NAME", "lambda-dlq")
                )["QueueUrl"]
            sqs.send_message(
                QueueUrl=queue_url,
                MessageBody=json.dumps({"reason": str(ex), "event": event}, default=str),
            )
        except Exception:
            raise ex from None
        return {"poison": True}
    event_id = "analytics#" + detail["eventId"]
    if not _claim(event_id):
        log_event("DuplicateEvent", processor="analytics-aggregator", eventId=detail["eventId"])
        return {"duplicate": True}
    day = activity_day(detail)
    _user_stat(detail, day)
    _team_totals(event_id, detail, day)
    _active_member(event_id, detail, day)
    _table(os.environ["PROCESSED_EVENTS_TABLE"]).update_item(
        Key={"eventId": event_id},
        UpdateExpression="SET #s = :done",
        ExpressionAttributeNames={"#s": "status"},
        ExpressionAttributeValues={":done": "done"},
    )
    log_event("AggregateProcessed", eventId=detail["eventId"], activityDate=day)
    _remember_team(detail["teamId"])
    return {"duplicate": False}


def _claim(event_id):
    table = _table(os.environ["PROCESSED_EVENTS_TABLE"])
    try:
        table.put_item(
            Item={"eventId": event_id, "status": "pending", "ttl": _ttl()},
            ConditionExpression="attribute_not_exists(eventId)",
        )
        return True
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "ConditionalCheckFailedException":
            raise
    item = table.get_item(Key={"eventId": event_id}).get("Item")
    return item is not None and item.get("status") != "done"


def _user_stat(detail, day):
    table = _table(os.environ["USER_DAILY_STAT_TABLE"])
    try:
        table.update_item(
            Key={"userId": detail["userId"], "sk": f"{day}#{detail['activityType']}"},
            UpdateExpression="ADD eventIds :e, #c :one, #v :val",
            ConditionExpression="attribute_not_exists(eventIds) OR NOT contains(eventIds, :eid)",
            ExpressionAttributeNames={"#c": "count", "#v": "value"},
            ExpressionAttributeValues={
                ":e": {detail["eventId"]},
                ":eid": detail["eventId"],
                ":one": 1,
                ":val": Decimal(str(detail["value"])),
            },
        )
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "ConditionalCheckFailedException":
            raise


def _team_totals(event_id, detail, day):
    try:
        boto3.client("dynamodb").transact_write_items(
            TransactItems=[
                {
                    "Update": {
                        "TableName": os.environ["PROCESSED_EVENTS_TABLE"],
                        "Key": {"eventId": {"S": event_id}},
                        "UpdateExpression": "SET totalsApplied = :t",
                        "ConditionExpression": "attribute_not_exists(totalsApplied)",
                        "ExpressionAttributeValues": {":t": {"BOOL": True}},
                    }
                },
                {
                    "Update": {
                        "TableName": os.environ["TEAM_DAILY_AGGREGATE_TABLE"],
                        "Key": {
                            "teamId": {"S": detail["teamId"]},
                            "sk": {"S": f"{day}#{detail['activityType']}"},
                        },
                        "UpdateExpression": "ADD totalCount :one, totalValue :val",
                        "ExpressionAttributeValues": {
                            ":one": {"N": "1"},
                            ":val": {"N": str(detail["value"])},
                        },
                    }
                },
                {
                    "Update": {
                        "TableName": os.environ["TEAM_DAILY_AGGREGATE_TABLE"],
                        "Key": {
                            "teamId": {"S": detail["teamId"]},
                            "sk": {"S": f"{day}#ALL"},
                        },
                        "UpdateExpression": "ADD totalCount :one, totalValue :val",
                        "ExpressionAttributeValues": {
                            ":one": {"N": "1"},
                            ":val": {"N": str(detail["value"])},
                        },
                    }
                },
            ]
        )
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "TransactionCanceledException":
            raise


def _active_member(event_id, detail, day):
    digest = hashlib.sha256(f"{_salt()}|{detail['userId']}|{day}".encode()).hexdigest()
    marker = _table(os.environ["TEAM_ACTIVE_MARKER_TABLE"])
    try:
        marker.put_item(
            Item={"markerId": digest, "ttl": _ttl(), "counted": False},
            ConditionExpression="attribute_not_exists(markerId)",
        )
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "ConditionalCheckFailedException":
            raise
    current = marker.get_item(Key={"markerId": digest}).get("Item") or {}
    if current.get("counted") is True:
        return
    try:
        boto3.client("dynamodb").transact_write_items(
            TransactItems=[
                {
                    "Update": {
                        "TableName": os.environ["TEAM_ACTIVE_MARKER_TABLE"],
                        "Key": {"markerId": {"S": digest}},
                        "UpdateExpression": "SET counted = :t",
                        "ConditionExpression": "counted = :f",
                        "ExpressionAttributeValues": {":t": {"BOOL": True}, ":f": {"BOOL": False}},
                    }
                },
                {
                    "Update": {
                        "TableName": os.environ["TEAM_DAILY_AGGREGATE_TABLE"],
                        "Key": {
                            "teamId": {"S": detail["teamId"]},
                            "sk": {"S": f"{day}#{detail['activityType']}"},
                        },
                        "UpdateExpression": "ADD activeMembers :one",
                        "ExpressionAttributeValues": {":one": {"N": "1"}},
                    }
                },
                {
                    "Update": {
                        "TableName": os.environ["TEAM_DAILY_AGGREGATE_TABLE"],
                        "Key": {
                            "teamId": {"S": detail["teamId"]},
                            "sk": {"S": f"{day}#ALL"},
                        },
                        "UpdateExpression": "ADD activeMembers :one",
                        "ExpressionAttributeValues": {":one": {"N": "1"}},
                    }
                },
            ]
        )
    except ClientError as ex:
        if ex.response["Error"]["Code"] != "TransactionCanceledException":
            raise


def _remember_team(team_id):
    _table(os.environ["TEAM_DAILY_AGGREGATE_TABLE"]).update_item(
        Key={"teamId": "__registry__", "sk": "teams"},
        UpdateExpression="ADD teamIds :t",
        ExpressionAttributeValues={":t": {team_id}},
    )


def _salt():
    configured = os.environ.get("MARKER_SALT")
    if configured:
        return configured
    secret_id = os.environ.get("MARKER_SALT_SECRET")
    if not secret_id:
        raise RuntimeError("MARKER_SALT is not configured")
    value = boto3.client("secretsmanager").get_secret_value(SecretId=secret_id)["SecretString"]
    if not value:
        raise RuntimeError("MARKER_SALT is empty")
    return value


def _table(name):
    return boto3.resource("dynamodb").Table(name)


def _ttl():
    return int(datetime.now(timezone.utc).timestamp()) + 30 * 24 * 3600
