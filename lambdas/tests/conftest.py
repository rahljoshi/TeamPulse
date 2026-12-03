import os

import boto3
import pytest
from moto import mock_aws

from tests.support import create_table


@pytest.fixture
def aws_tables():
    with mock_aws():
        create_table("UserStreak", "userId", "activityType")
        create_table("UserDailyStat", "userId", "sk")
        create_table("TeamDailyAggregate", "teamId", "sk")
        create_table("ProcessedEvents", "eventId")
        create_table("TeamActiveMarker", "markerId")
        boto3.client("events").create_event_bus(Name="teampulse-bus")
        os.environ["USER_STREAK_TABLE"] = "UserStreak"
        os.environ["USER_DAILY_STAT_TABLE"] = "UserDailyStat"
        os.environ["TEAM_DAILY_AGGREGATE_TABLE"] = "TeamDailyAggregate"
        os.environ["PROCESSED_EVENTS_TABLE"] = "ProcessedEvents"
        os.environ["TEAM_ACTIVE_MARKER_TABLE"] = "TeamActiveMarker"
        os.environ["EVENT_BUS_NAME"] = "teampulse-bus"
        os.environ["MARKER_SALT"] = "test-salt"
        yield
