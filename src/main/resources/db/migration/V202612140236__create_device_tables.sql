CREATE TABLE devices (
    id UUID PRIMARY KEY,
    device_code VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    operator_user_id UUID REFERENCES users(id),
    status VARCHAR(16) NOT NULL CHECK (status IN ('ONLINE', 'OFFLINE')),
    last_seen_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    software_version VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX devices_operator_idx ON devices(operator_user_id) WHERE operator_user_id IS NOT NULL;

CREATE TABLE device_commands (
    id UUID PRIMARY KEY,
    device_id UUID NOT NULL REFERENCES devices(id),
    command_type VARCHAR(32) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(24) NOT NULL CHECK (status IN ('PENDING', 'SENT', 'ACKNOWLEDGED', 'FAILED', 'EXPIRED')),
    attempt_count INTEGER NOT NULL CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    sent_at TIMESTAMPTZ,
    acknowledged_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    last_error TEXT,
    CHECK (expires_at > created_at)
);

CREATE INDEX device_commands_dispatch_idx ON device_commands(next_attempt_at, id)
    WHERE status IN ('PENDING', 'SENT');
