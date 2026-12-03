CREATE TABLE challenges (
    id UUID PRIMARY KEY,
    title VARCHAR(120) NOT NULL,
    activity_type VARCHAR(64) NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    CONSTRAINT challenges_dates CHECK (end_date >= start_date)
);

CREATE TABLE challenge_participants (
    challenge_id UUID NOT NULL REFERENCES challenges (id),
    user_id UUID NOT NULL,
    team_id UUID NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (challenge_id, user_id)
);

CREATE TABLE team_scores (
    challenge_id UUID NOT NULL REFERENCES challenges (id),
    team_id UUID NOT NULL,
    score NUMERIC(18, 4) NOT NULL,
    PRIMARY KEY (challenge_id, team_id)
);

CREATE TABLE individual_scores (
    challenge_id UUID NOT NULL REFERENCES challenges (id),
    user_id UUID NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    score NUMERIC(18, 4) NOT NULL,
    PRIMARY KEY (challenge_id, user_id)
);

CREATE TABLE processed_events (
    source_event_id UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE badges (
    id UUID PRIMARY KEY,
    code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL
);

CREATE TABLE user_badges (
    user_id UUID NOT NULL,
    badge_id UUID NOT NULL REFERENCES badges (id),
    awarded_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, badge_id)
);
