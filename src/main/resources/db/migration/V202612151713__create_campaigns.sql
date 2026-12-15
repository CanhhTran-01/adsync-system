CREATE TABLE campaigns (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users (id),
    playlist_id UUID NOT NULL REFERENCES playlists (id),
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> ''),
    description TEXT,
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    priority INTEGER NOT NULL,
    target_play_count BIGINT CHECK (target_play_count >= 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT campaigns_valid_window CHECK (end_at > start_at)
);

CREATE INDEX campaigns_owner_created_at_idx ON campaigns (owner_user_id, created_at DESC, id DESC);
CREATE INDEX campaigns_playlist_id_idx ON campaigns (playlist_id);
