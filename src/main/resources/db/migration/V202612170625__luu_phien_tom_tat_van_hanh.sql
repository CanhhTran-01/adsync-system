CREATE TABLE ai_conversations (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    owner_role VARCHAR(16) NOT NULL CHECK (owner_role IN ('ADMIN', 'USER')),
    period_start_at TIMESTAMPTZ NOT NULL,
    period_end_at TIMESTAMPTZ NOT NULL,
    report JSONB NOT NULL CHECK (jsonb_typeof(report) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (period_end_at > period_start_at)
);

CREATE INDEX ai_conversations_owner_period_idx
    ON ai_conversations (user_id, owner_role, period_end_at DESC, id DESC);
