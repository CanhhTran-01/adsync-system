CREATE TABLE playlists (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL CHECK (btrim(name) <> ''),
    description TEXT,
    created_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE playlist_items (
    id UUID PRIMARY KEY,
    playlist_id UUID NOT NULL REFERENCES playlists (id) ON DELETE CASCADE,
    media_asset_id UUID NOT NULL REFERENCES media_assets (id),
    position INTEGER NOT NULL CHECK (position > 0),
    created_at TIMESTAMPTZ NOT NULL,
    -- Kiểm tra khi commit để các mục có thể hoán đổi vị trí trong cùng giao dịch.
    CONSTRAINT playlist_items_playlist_position_key UNIQUE (playlist_id, position)
        DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX playlists_created_at_idx ON playlists (created_at DESC, id DESC);
CREATE INDEX playlist_items_media_asset_id_idx ON playlist_items (media_asset_id);
