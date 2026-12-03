import json
from datetime import datetime, timedelta, timezone
from pathlib import Path

import boto3
import pytest

from tests.support import activity, analytics, reminder, run_both, streak

REPO = Path(__file__).resolve().parents[2]

USER = "00000000-0000-4000-8000-000000000011"
TEAM = "10000000-0000-4000-8000-000000000001"
CHALLENGE = "30000000-0000-4000-8000-000000000001"


def _streak_item():
    return boto3.resource("dynamodb").Table("UserStreak").get_item(
        Key={"userId": USER, "activityType": "RUN"}
    )["Item"]


def _aggregate():
    items = boto3.resource("dynamodb").Table("TeamDailyAggregate").scan()["Items"]
    return [
        item
        for item in items
        if item.get("teamId") != "__registry__" and not str(item.get("sk", "")).endswith("#ALL")
    ]


def _capture(monkeypatch):
    sent = []

    def record(entries):
        sent.extend(entries)

    monkeypatch.setattr(streak, "put_events", record)
    monkeypatch.setattr(reminder, "put_events", record)
    return sent


def test_consecutive_days_update_streak_badge_and_team_aggregate(aws_tables, monkeypatch):
    sent = _capture(monkeypatch)
    start = datetime(2026, 12, 1, tzinfo=timezone.utc)
    for offset in range(3):
        day = (start + timedelta(days=offset)).date().isoformat()
        run_both(
            activity(
                f"00000000-0000-4000-8000-00000000000{offset + 1}",
                USER,
                TEAM,
                day,
                value=2,
                challenge=CHALLENGE,
                activity_date=day,
            )
        )
    item = _streak_item()
    assert int(item["currentStreak"]) == 3
    assert int(item["longestStreak"]) == 3
    assert "FIRST_ACTIVITY" in item["badges"]
    assert "STREAK_3" in item["badges"]
    types = [entry["DetailType"] for entry in sent]
    assert types.count("StreakUpdated") == 1
    assert types.count("BadgeAwarded") == 2
    streak_event = json.loads(next(entry["Detail"] for entry in sent if entry["DetailType"] == "StreakUpdated"))
    assert streak_event["milestone"] == 3
    assert streak_event["currentStreak"] == 3
    progress = [
        json.loads(entry["Detail"])
        for entry in sent
        if entry["DetailType"] == "ChallengeProgressUpdated"
    ]
    assert [row["deltaScore"] for row in progress] == [1, 1, 1]
    assert progress[0]["sourceEventId"] == "00000000-0000-4000-8000-000000000001"
    assert progress[0]["activityDate"] == "2026-12-01"
    assert progress[0]["activityType"] == "RUN"
    rows = _aggregate()
    assert len(rows) == 3
    assert sum(int(row["totalCount"]) for row in rows) == 3
    assert sum(int(row["activeMembers"]) for row in rows) == 3


def test_replay_same_event_changes_nothing(aws_tables, monkeypatch):
    sent = _capture(monkeypatch)
    detail = activity(
        "00000000-0000-4000-8000-0000000000aa",
        USER,
        TEAM,
        "2026-12-02",
        challenge=CHALLENGE,
        activity_date="2026-12-02",
    )
    run_both(detail)
    run_both(detail)
    item = _streak_item()
    assert int(item["currentStreak"]) == 1
    assert "appliedEventIds" not in item
    rows = _aggregate()
    assert len(rows) == 1
    assert int(rows[0]["totalCount"]) == 1
    assert int(rows[0]["activeMembers"]) == 1
    assert int(rows[0]["totalValue"]) == 1
    assert len(sent) == 2
    stat = boto3.resource("dynamodb").Table("UserDailyStat").get_item(
        Key={"userId": USER, "sk": "2026-12-02#RUN"}
    )["Item"]
    assert int(stat["count"]) == 1


def test_team_daily_aggregate_has_no_user_identifiers(aws_tables, monkeypatch):
    _capture(monkeypatch)
    other = "00000000-0000-4000-8000-000000000022"
    run_both(activity("00000000-0000-4000-8000-0000000000b1", USER, TEAM, "2026-12-02", activity_date="2026-12-02"))
    run_both(activity("00000000-0000-4000-8000-0000000000b2", USER, TEAM, "2026-12-02", activity_date="2026-12-02"))
    run_both(activity("00000000-0000-4000-8000-0000000000b3", other, TEAM, "2026-12-02", activity_date="2026-12-02"))
    allowed = {"teamId", "sk", "activeMembers", "totalCount", "totalValue"}
    rows = _aggregate()
    assert len(rows) == 1
    assert int(rows[0]["activeMembers"]) == 2
    assert int(rows[0]["totalCount"]) == 3
    for row in rows:
        assert set(row) <= allowed
        raw = json.dumps(row, default=str)
        assert USER not in raw
        assert other not in raw
        assert "userId" not in row
        assert "markerId" not in row
    registry = boto3.resource("dynamodb").Table("TeamDailyAggregate").get_item(
        Key={"teamId": "__registry__", "sk": "teams"}
    )["Item"]
    assert TEAM in registry["teamIds"]
    assert USER not in registry["teamIds"]


def test_all_activities_row_counts_distinct_people(aws_tables, monkeypatch):
    _capture(monkeypatch)
    day = "2026-12-02"
    users = [
        "00000000-0000-4000-8000-000000000031",
        "00000000-0000-4000-8000-000000000032",
        "00000000-0000-4000-8000-000000000033",
    ]
    for index, user in enumerate(users):
        run_both(
            activity(
                f"00000000-0000-4000-8000-0000000001{index}1",
                user,
                TEAM,
                day,
                activity_date=day,
            )
        )
        walk = activity(
            f"00000000-0000-4000-8000-0000000001{index}2",
            user,
            TEAM,
            day,
            activity_date=day,
        )
        walk["activityType"] = "WALK"
        run_both(walk)
    rows = boto3.resource("dynamodb").Table("TeamDailyAggregate").scan()["Items"]
    all_row = next(row for row in rows if row["sk"] == f"{day}#ALL")
    assert int(all_row["activeMembers"]) == 3
    assert int(all_row["totalCount"]) == 6


def test_same_day_gap_and_older_event(aws_tables, monkeypatch):
    _capture(monkeypatch)
    run_both(activity("00000000-0000-4000-8000-0000000000c1", USER, TEAM, "2026-12-01", activity_date="2026-12-01"))
    run_both(activity("00000000-0000-4000-8000-0000000000c2", USER, TEAM, "2026-12-01", activity_date="2026-12-01"))
    assert int(_streak_item()["currentStreak"]) == 1
    run_both(activity("00000000-0000-4000-8000-0000000000c3", USER, TEAM, "2026-12-05", activity_date="2026-12-05"))
    assert int(_streak_item()["currentStreak"]) == 1
    assert _streak_item()["lastActivityDate"] == "2026-12-05"
    run_both(activity("00000000-0000-4000-8000-0000000000c4", USER, TEAM, "2026-12-03", activity_date="2026-12-03"))
    assert int(_streak_item()["currentStreak"]) == 1
    assert _streak_item()["lastActivityDate"] == "2026-12-05"


def test_activity_date_is_used_and_not_recomputed(aws_tables, monkeypatch):
    _capture(monkeypatch)
    run_both(
        activity(
            "00000000-0000-4000-8000-0000000000d1",
            USER,
            TEAM,
            "2026-12-02",
            activity_date="2026-12-03",
        )
    )
    assert _streak_item()["lastActivityDate"] == "2026-12-03"
    rows = _aggregate()
    assert rows[0]["sk"] == "2026-12-03#RUN"
    bare = activity("00000000-0000-4000-8000-0000000000d2", USER, TEAM, "2026-12-04")
    assert "activityDate" not in bare
    run_both(bare)
    assert _streak_item()["lastActivityDate"] == "2026-12-04"


def test_retry_after_partial_failure_completes_once(aws_tables, monkeypatch):
    sent = _capture(monkeypatch)
    detail = activity(
        "00000000-0000-4000-8000-0000000000e1",
        USER,
        TEAM,
        "2026-12-02",
        challenge=CHALLENGE,
        activity_date="2026-12-02",
    )
    calls = {"n": 0}

    def fail_once():
        calls["n"] += 1
        if calls["n"] == 1:
            raise RuntimeError("killed before emit")

    monkeypatch.setattr(streak, "_before_emit", fail_once)
    with pytest.raises(RuntimeError, match="killed before emit"):
        streak.handler(detail, None)
    assert int(_streak_item()["currentStreak"]) == 1
    assert sent == []
    streak.handler(detail, None)
    assert int(_streak_item()["currentStreak"]) == 1
    assert "appliedEventIds" not in _streak_item()
    assert [entry["DetailType"] for entry in sent] == ["BadgeAwarded", "ChallengeProgressUpdated"]
    processed = boto3.resource("dynamodb").Table("ProcessedEvents").get_item(
        Key={"eventId": detail["eventId"]}
    )["Item"]
    assert processed["status"] == "done"


def test_invalid_detail_is_poison(aws_tables):
    sqs = boto3.client("sqs")
    queue_url = sqs.create_queue(QueueName="lambda-dlq")["QueueUrl"]
    result = streak.handler({"detail": {"eventId": "not-a-uuid"}}, None)
    assert result == {"poison": True}
    messages = sqs.receive_message(QueueUrl=queue_url)
    assert messages["Messages"]
    assert boto3.resource("dynamodb").Table("UserStreak").scan()["Count"] == 0
    analytics_result = analytics.handler({"detail": {"activityType": "RUN"}}, None)
    assert analytics_result == {"poison": True}
    assert boto3.resource("dynamodb").Table("TeamDailyAggregate").scan()["Count"] == 0


def test_reminder_emits_once_for_a_streak_with_no_activity_today(aws_tables, monkeypatch):
    sent = _capture(monkeypatch)
    today = datetime.now(timezone.utc).date().isoformat()
    yesterday = (datetime.now(timezone.utc).date() - timedelta(days=1)).isoformat()
    table = boto3.resource("dynamodb").Table("UserStreak")
    table.put_item(
        Item={
            "userId": USER,
            "activityType": "RUN",
            "currentStreak": 4,
            "longestStreak": 4,
            "lastActivityDate": yesterday,
            "reminderPk": "ACTIVE",
        }
    )
    table.put_item(
        Item={
            "userId": "00000000-0000-4000-8000-000000000033",
            "activityType": "RUN",
            "currentStreak": 2,
            "longestStreak": 2,
            "lastActivityDate": today,
            "reminderPk": "ACTIVE",
        }
    )
    table.put_item(
        Item={
            "userId": "00000000-0000-4000-8000-000000000044",
            "activityType": "RUN",
            "currentStreak": 9,
            "longestStreak": 9,
            "lastActivityDate": yesterday,
        }
    )
    first = reminder.handler({}, None)
    second = reminder.handler({}, None)
    assert first["sent"] == 1
    assert second["sent"] == 0
    assert len(sent) == 1
    body = json.loads(sent[0]["Detail"])
    assert body == {"userId": USER}
    assert sent[0]["Source"] == "teampulse.scheduler"
    assert reminder.reminder_today() == today


def test_streak_row_stays_bounded_after_many_events(aws_tables, monkeypatch):
    _capture(monkeypatch)
    for index in range(40):
        run_both(
            activity(
                f"00000000-0000-4000-8000-{index + 1:012d}",
                USER,
                TEAM,
                "2026-12-02",
                activity_date="2026-12-02",
            )
        )
    item = _streak_item()
    raw = json.dumps(item, default=str)
    assert "appliedEventIds" not in item
    assert len(raw) < 2000


def test_marker_salt_comes_from_config(aws_tables, monkeypatch):
    source = (REPO / "lambdas" / "analytics-aggregator" / "handler.py").read_text(encoding="utf-8")
    assert "teampulse-local" not in source
    monkeypatch.delenv("MARKER_SALT", raising=False)
    monkeypatch.delenv("MARKER_SALT_SECRET", raising=False)
    detail = activity(
        "00000000-0000-4000-8000-000000000071",
        USER,
        TEAM,
        "2026-12-02",
        activity_date="2026-12-02",
    )
    with pytest.raises(RuntimeError, match="MARKER_SALT"):
        analytics.handler(detail, None)
    boto3.client("secretsmanager").create_secret(Name="marker-salt", SecretString="secret-salt")
    monkeypatch.setenv("MARKER_SALT_SECRET", "marker-salt")
    analytics.handler(detail, None)
    monkeypatch.delenv("MARKER_SALT_SECRET")
    monkeypatch.setenv("MARKER_SALT", "env-salt")
    analytics.handler(
        activity(
            "00000000-0000-4000-8000-000000000072",
            "00000000-0000-4000-8000-000000000055",
            TEAM,
            "2026-12-02",
            activity_date="2026-12-02",
        ),
        None,
    )
    markers = boto3.resource("dynamodb").Table("TeamActiveMarker").scan()["Items"]
    assert len(markers) == 2
    assert markers[0]["markerId"] != markers[1]["markerId"]


def test_gitignore_excludes_python_bytecode():
    text = (REPO / ".gitignore").read_text(encoding="utf-8")
    assert "__pycache__/" in text
    assert "*.pyc" in text


def test_lambda_targets_have_retry_and_dlq():
    script = (REPO / "scripts" / "localstack-init.sh").read_text(encoding="utf-8")
    for rule in ("activity-to-streak", "activity-to-analytics", "reminder-daily"):
        assert rule in script
    assert script.count("RetryPolicy") >= 3
    assert script.count("DeadLetterConfig") >= 3
    assert "MaximumRetryAttempts" in script
    assert "lambda-dlq" in script


def test_init_script_sets_dlq_and_max_receive_count():
    script = (REPO / "scripts" / "localstack-init.sh").read_text(encoding="utf-8")
    assert "maxReceiveCount" in script
    assert "challenge-progress-dlq" in script
    assert "challenge-badge-dlq" in script
    assert "challenge-badge-q" in script
    assert "notification-dlq" in script
    assert "DeadLetterConfig" in script
    line = next(line for line in script.splitlines() if "maxReceiveCount" in line)
    assert "3" in line
