import io
import json
import time
import urllib.error
import urllib.request
import uuid
import zipfile
from pathlib import Path

import boto3
import pytest

ENDPOINT = "http://localhost:4566"
REPO = Path(__file__).resolve().parents[2]
LAMBDAS = REPO / "lambdas"


def _up():
    try:
        with urllib.request.urlopen(ENDPOINT + "/_localstack/health", timeout=2) as response:
            return response.status == 200
    except (urllib.error.URLError, TimeoutError, OSError):
        return False


pytestmark = pytest.mark.skipif(not _up(), reason="LocalStack is not running")


def _client(service):
    return boto3.client(
        service,
        region_name="us-east-1",
        endpoint_url=ENDPOINT,
        aws_access_key_id="test",
        aws_secret_access_key="test",
    )


def _zip(function_dir):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.write(LAMBDAS / function_dir / "handler.py", "handler.py")
        for path in (LAMBDAS / "common").glob("*.py"):
            archive.write(path, f"common/{path.name}")
        for path in (REPO / "contracts" / "events").glob("*.schema.json"):
            archive.write(path, f"contracts/events/{path.name}")
    return buffer.getvalue()


def _deploy(name, folder):
    client = _client("lambda")
    client.update_function_code(FunctionName=name, ZipFile=_zip(folder))
    for _ in range(30):
        state = client.get_function(FunctionName=name)["Configuration"]["State"]
        if state == "Active":
            return
        time.sleep(1)
    raise AssertionError(f"{name} did not become Active")


def _wait_for(predicate, timeout=150):
    deadline = time.time() + timeout
    while time.time() < deadline:
        if predicate():
            return
        time.sleep(1)
    raise AssertionError("timed out waiting for the EventBridge rules to update DynamoDB")


def test_bus_rules_update_streak_stat_and_aggregate():
    functions = _client("lambda").list_functions()["Functions"]
    names = {item["FunctionName"] for item in functions}
    assert {"streak-badge-processor", "analytics-aggregator", "reminder-scheduler"} <= names
    _deploy("streak-badge-processor", "streak-badge-processor")
    _deploy("analytics-aggregator", "analytics-aggregator")
    _deploy("reminder-scheduler", "reminder-scheduler")

    user = str(uuid.uuid4())
    team = str(uuid.uuid4())
    event_id = str(uuid.uuid4())
    detail = {
        "eventId": event_id,
        "userId": user,
        "teamId": team,
        "habitId": str(uuid.uuid4()),
        "activityType": "RUN",
        "value": 4,
        "occurredAt": "2026-12-02T20:00:00Z",
        "activityDate": "2026-12-03",
    }
    result = _client("events").put_events(
        Entries=[
            {
                "EventBusName": "teampulse-bus",
                "Source": "teampulse.tracking",
                "DetailType": "ActivityCompleted",
                "Detail": json.dumps(detail),
            }
        ]
    )
    assert result["FailedEntryCount"] == 0

    dynamodb = _client("dynamodb")

    def ready():
        streak = dynamodb.get_item(
            TableName="UserStreak",
            Key={"userId": {"S": user}, "activityType": {"S": "RUN"}},
        ).get("Item")
        stat = dynamodb.get_item(
            TableName="UserDailyStat",
            Key={"userId": {"S": user}, "sk": {"S": "2026-12-03#RUN"}},
        ).get("Item")
        aggregate = dynamodb.get_item(
            TableName="TeamDailyAggregate",
            Key={"teamId": {"S": team}, "sk": {"S": "2026-12-03#RUN"}},
        ).get("Item")
        return streak and stat and aggregate

    _wait_for(ready)
    streak = dynamodb.get_item(
        TableName="UserStreak",
        Key={"userId": {"S": user}, "activityType": {"S": "RUN"}},
    )["Item"]
    assert streak["lastActivityDate"]["S"] == "2026-12-03"
    assert streak["currentStreak"]["N"] == "1"
    stat = dynamodb.get_item(
        TableName="UserDailyStat",
        Key={"userId": {"S": user}, "sk": {"S": "2026-12-03#RUN"}},
    )["Item"]
    assert stat["count"]["N"] == "1"
    aggregate = dynamodb.get_item(
        TableName="TeamDailyAggregate",
        Key={"teamId": {"S": team}, "sk": {"S": "2026-12-03#RUN"}},
    )["Item"]
    assert aggregate["totalCount"]["N"] == "1"
    assert "userId" not in aggregate

    dynamodb = _client("dynamodb")
    indexes = dynamodb.describe_table(TableName="UserStreak")["Table"].get("GlobalSecondaryIndexes", [])
    if not any(index["IndexName"] == "reminder-index" for index in indexes):
        dynamodb.update_table(
            TableName="UserStreak",
            AttributeDefinitions=[
                {"AttributeName": "userId", "AttributeType": "S"},
                {"AttributeName": "activityType", "AttributeType": "S"},
                {"AttributeName": "reminderPk", "AttributeType": "S"},
                {"AttributeName": "lastActivityDate", "AttributeType": "S"},
            ],
            GlobalSecondaryIndexUpdates=[
                {
                    "Create": {
                        "IndexName": "reminder-index",
                        "KeySchema": [
                            {"AttributeName": "reminderPk", "KeyType": "HASH"},
                            {"AttributeName": "lastActivityDate", "KeyType": "RANGE"},
                        ],
                        "Projection": {"ProjectionType": "ALL"},
                    }
                }
            ],
        )
        for _ in range(30):
            state = dynamodb.describe_table(TableName="UserStreak")["Table"].get(
                "GlobalSecondaryIndexes", []
            )
            if any(index.get("IndexStatus") == "ACTIVE" and index["IndexName"] == "reminder-index" for index in state):
                break
            time.sleep(1)

    reminder = _client("lambda").invoke(FunctionName="reminder-scheduler", Payload=b"{}")
    body = json.loads(reminder["Payload"].read())
    assert "sent" in body


def test_lambda_targets_point_at_a_dlq_and_poison_is_queued():
    events = _client("events")
    for rule, bus in (
        ("activity-to-streak", "teampulse-bus"),
        ("activity-to-analytics", "teampulse-bus"),
        ("reminder-daily", None),
    ):
        kwargs = {"Rule": rule}
        if bus:
            kwargs["EventBusName"] = bus
        targets = events.list_targets_by_rule(**kwargs)["Targets"]
        assert targets
        for target in targets:
            assert target["RetryPolicy"]["MaximumRetryAttempts"] <= 2
            assert target["DeadLetterConfig"]["Arn"].endswith("lambda-dlq")

    sqs = _client("sqs")
    queue_url = sqs.get_queue_url(QueueName="lambda-dlq")["QueueUrl"]
    sqs.purge_queue(QueueUrl=queue_url)
    _client("events").put_events(
        Entries=[
            {
                "EventBusName": "teampulse-bus",
                "Source": "teampulse.tracking",
                "DetailType": "ActivityCompleted",
                "Detail": json.dumps({"eventId": "not-a-uuid"}),
            }
        ]
    )
    deadline = time.time() + 45
    found = False
    while time.time() < deadline:
        received = sqs.receive_message(QueueUrl=queue_url, MaxNumberOfMessages=10, WaitTimeSeconds=2)
        if received.get("Messages"):
            found = True
            break
    assert found
