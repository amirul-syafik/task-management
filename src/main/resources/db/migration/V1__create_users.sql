CREATE TABLE users (
    id UUID PRIMARY KEY,
    username VARCHAR(100) NOT NULL,
    password_hash VARCHAR(60) NOT NULL,
    role VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT ck_users_username_canonical CHECK (
        username = lower(regexp_replace(username, '^[[:space:]]+|[[:space:]]+$', '', 'g'))
        AND username <> ''
    ),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'USER'))
);
