CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE schedule_versions (
    id UUID PRIMARY KEY,
    version_number INTEGER NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('DRAFT', 'APPROVED', 'PUBLISHED', 'SUPERSEDED')),
    solver_score VARCHAR,
    created_by UUID REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    approved_at TIMESTAMPTZ,
    published_at TIMESTAMPTZ
);

CREATE TABLE schedule_entries (
    id UUID PRIMARY KEY,
    schedule_version_id UUID NOT NULL REFERENCES schedule_versions (id),
    device_id UUID NOT NULL REFERENCES devices (id),
    campaign_id UUID NOT NULL REFERENCES campaigns (id),
    playlist_id UUID NOT NULL REFERENCES playlists (id),
    media_asset_id UUID NOT NULL REFERENCES media_assets (id),
    start_at TIMESTAMPTZ NOT NULL,
    end_at TIMESTAMPTZ NOT NULL,
    status VARCHAR NOT NULL,
    CONSTRAINT schedule_entries_valid_window CHECK (end_at > start_at),
    -- Hai lượt phát liền nhau có thể dùng chung mốc kết thúc và bắt đầu.
    CONSTRAINT schedule_entries_no_overlap EXCLUDE USING gist (
        schedule_version_id WITH =,
        device_id WITH =,
        tstzrange(start_at, end_at, '[)') WITH &&
    )
);

CREATE INDEX schedule_entries_version_device_start_idx ON schedule_entries (schedule_version_id, device_id, start_at);
