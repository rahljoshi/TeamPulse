CREATE TABLE habits (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    team_id UUID,
    title VARCHAR(120) NOT NULL,
    activity_type VARCHAR(64) NOT NULL,
    visibility VARCHAR(16) NOT NULL,
    target_per_week INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    archived BOOLEAN NOT NULL,
    CONSTRAINT habits_visibility_check CHECK (visibility IN ('PRIVATE', 'TEAM')),
    CONSTRAINT habits_target_check CHECK (target_per_week BETWEEN 1 AND 7)
);
