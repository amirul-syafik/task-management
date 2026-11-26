CREATE TABLE revoked_tokens (
    id UUID PRIMARY KEY,
    jti_hash VARCHAR(64) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_revoked_tokens_jti_hash UNIQUE (jti_hash),
    CONSTRAINT ck_revoked_tokens_jti_hash CHECK (jti_hash ~ '^[0-9a-f]{64}$')
);

CREATE INDEX idx_revoked_tokens_expires_at ON revoked_tokens (expires_at);
