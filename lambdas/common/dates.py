from datetime import datetime, timezone


def activity_day(detail):
    """Use activityDate when the producer set it. Otherwise the UTC date.

    Do not apply another timezone. The producer already chose the streak day.
    """
    provided = detail.get("activityDate")
    if provided:
        return provided
    occurred = datetime.fromisoformat(detail["occurredAt"].replace("Z", "+00:00"))
    return occurred.astimezone(timezone.utc).date().isoformat()
