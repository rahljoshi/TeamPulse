CREATE TABLE teams (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    manager_id UUID
);

CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    role VARCHAR(20) NOT NULL,
    team_id UUID,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT users_role_check CHECK (role IN ('EMPLOYEE', 'MANAGER', 'ADMIN')),
    CONSTRAINT users_team_fk FOREIGN KEY (team_id) REFERENCES teams (id)
);

ALTER TABLE teams
    ADD CONSTRAINT teams_manager_fk FOREIGN KEY (manager_id) REFERENCES users (id);
