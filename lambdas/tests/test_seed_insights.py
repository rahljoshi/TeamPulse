import importlib.util
from datetime import date
from pathlib import Path

import pytest

REPO = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("seed_insights", REPO / "scripts" / "seed-insights.py")
seed = importlib.util.module_from_spec(spec)
spec.loader.exec_module(seed)


def test_seed_mixes_visible_and_suppressed_days_and_includes_tiny():
    days = seed.plan(date(2026, 12, 3))
    members = [alpha for _, alpha, tiny in days]
    assert 6 in members
    assert 2 in members
    assert all(tiny == 3 for _, _, tiny in days)
    assert seed.TINY.endswith("0003")


def test_seed_refuses_a_remote_endpoint():
    with pytest.raises(SystemExit):
        seed.require_local("https://dynamodb.us-east-1.amazonaws.com")


def test_seed_accepts_the_local_endpoint():
    seed.require_local("http://localhost:4566")
    seed.require_local("http://127.0.0.1:4566")
