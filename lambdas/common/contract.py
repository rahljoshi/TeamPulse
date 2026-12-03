import json
import os
import re
from datetime import datetime
from pathlib import Path

UUID = re.compile(
    r"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)
DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")

SCHEMAS = {
    "ActivityCompleted": "activity-completed.schema.json",
    "StreakUpdated": "streak-updated.schema.json",
    "BadgeAwarded": "badge-awarded.schema.json",
    "ChallengeProgressUpdated": "challenge-progress-updated.schema.json",
    "ReminderDue": "reminder-due.schema.json",
}


class ContractError(Exception):
    pass


def contracts_dir():
    override = os.environ.get("TEAMPULSE_CONTRACTS")
    if override:
        return Path(override)
    here = Path(__file__).resolve()
    for parent in here.parents:
        candidate = parent / "contracts" / "events"
        if candidate.is_dir():
            return candidate
    raise ContractError("contracts directory not found")


def validate_detail(detail_type, detail):
    filename = SCHEMAS.get(detail_type)
    if filename is None:
        raise ContractError(f"unknown detail-type {detail_type}")
    schema = json.loads((contracts_dir() / filename).read_text(encoding="utf-8"))
    _check(schema, detail, "$")


def _check(schema, value, path):
    expected = schema.get("type")
    if expected == "object":
        if not isinstance(value, dict):
            raise ContractError(f"{path} must be an object")
        properties = schema.get("properties", {})
        if schema.get("additionalProperties") is False:
            unknown = sorted(set(value) - set(properties))
            if unknown:
                raise ContractError(f"{path} unknown properties {unknown}")
        for key in schema.get("required", []):
            if key not in value:
                raise ContractError(f"{path} missing {key}")
        for key, child in value.items():
            if key in properties:
                _check(properties[key], child, f"{path}.{key}")
        return
    if expected == "string":
        if not isinstance(value, str):
            raise ContractError(f"{path} must be a string")
        if len(value) < schema.get("minLength", 0):
            raise ContractError(f"{path} is too short")
        if "maxLength" in schema and len(value) > schema["maxLength"]:
            raise ContractError(f"{path} is too long")
        if "pattern" in schema and re.search(schema["pattern"], value) is None:
            raise ContractError(f"{path} does not match the pattern")
        fmt = schema.get("format")
        if fmt == "uuid" and UUID.match(value) is None:
            raise ContractError(f"{path} must be a uuid")
        if fmt == "date":
            if DATE.match(value) is None:
                raise ContractError(f"{path} must be a date")
            datetime.strptime(value, "%Y-%m-%d")
        if fmt == "date-time":
            try:
                datetime.fromisoformat(value.replace("Z", "+00:00"))
            except ValueError as ex:
                raise ContractError(f"{path} must be a date-time") from ex
        return
    if expected == "integer":
        if isinstance(value, bool) or not isinstance(value, int):
            raise ContractError(f"{path} must be an integer")
        if "minimum" in schema and value < schema["minimum"]:
            raise ContractError(f"{path} is below the minimum")
        if "enum" in schema and value not in schema["enum"]:
            raise ContractError(f"{path} is not an allowed value")
        return
    if expected == "number":
        if isinstance(value, bool) or not isinstance(value, (int, float)):
            raise ContractError(f"{path} must be a number")
        if "minimum" in schema and value < schema["minimum"]:
            raise ContractError(f"{path} is below the minimum")
        return
    raise ContractError(f"{path} has an unsupported schema type")
