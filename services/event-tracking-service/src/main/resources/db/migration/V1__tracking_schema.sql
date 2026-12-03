CREATE TABLE activity_events (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    team_id UUID NOT NULL,
    habit_id UUID NOT NULL,
    challenge_id UUID,
    activity_type VARCHAR(64) NOT NULL,
    value NUMERIC(18, 4) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT activity_events_value_check CHECK (value >= 0),
    CONSTRAINT activity_events_user_key UNIQUE (user_id, idempotency_key)
);

CREATE INDEX activity_events_user_occurred_idx
    ON activity_events (user_id, occurred_at);

CREATE TABLE outbox (
    id UUID PRIMARY KEY,
    event_type VARCHAR(64) NOT NULL,
    payload_json TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    published_at TIMESTAMPTZ
);

CREATE INDEX outbox_unpublished_idx
    ON outbox (created_at)
    WHERE published_at IS NULL;
