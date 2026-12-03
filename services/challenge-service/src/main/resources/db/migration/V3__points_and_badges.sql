CREATE TABLE daily_points (
    challenge_id UUID NOT NULL,
    user_id UUID NOT NULL,
    activity_date DATE NOT NULL,
    points NUMERIC(18, 4) NOT NULL,
    PRIMARY KEY (challenge_id, user_id, activity_date)
);

INSERT INTO badges (id, code, name) VALUES
    ('40000000-0000-4000-8000-000000000001', 'FIRST_ACTIVITY', 'First activity'),
    ('40000000-0000-4000-8000-000000000002', 'STREAK_3', '3 day streak'),
    ('40000000-0000-4000-8000-000000000003', 'STREAK_7', '7 day streak'),
    ('40000000-0000-4000-8000-000000000004', 'STREAK_30', '30 day streak');
