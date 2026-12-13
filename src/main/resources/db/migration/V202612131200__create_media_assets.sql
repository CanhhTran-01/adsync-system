CREATE TABLE media_assets (
    id UUID PRIMARY KEY,
    original_name VARCHAR(255) NOT NULL CHECK (btrim(original_name) <> ''),
    storage_key VARCHAR(255) NOT NULL UNIQUE,
    thumbnail_key VARCHAR(255),
    media_type VARCHAR(10) NOT NULL CHECK (media_type IN ('IMAGE', 'VIDEO', 'AUDIO')),
    mime_type VARCHAR(100) NOT NULL,
    file_extension VARCHAR(10) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0),
    duration_seconds INTEGER CHECK (duration_seconds > 0),
    width INTEGER CHECK (width > 0),
    height INTEGER CHECK (height > 0),
    checksum VARCHAR(64) NOT NULL CHECK (checksum ~ '^[0-9a-f]{64}$'),
    processing_status VARCHAR(10) NOT NULL
        CHECK (processing_status IN ('UPLOADING', 'PROCESSING', 'READY', 'FAILED')),
    created_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT media_assets_ready_metadata CHECK (
        processing_status <> 'READY'
        OR (media_type = 'IMAGE' AND thumbnail_key IS NOT NULL AND width IS NOT NULL AND height IS NOT NULL)
        OR (media_type = 'VIDEO' AND thumbnail_key IS NOT NULL AND width IS NOT NULL AND height IS NOT NULL
            AND duration_seconds IS NOT NULL)
        OR (media_type = 'AUDIO' AND duration_seconds IS NOT NULL)
    )
);

CREATE INDEX media_assets_created_at_idx ON media_assets (created_at DESC, id DESC);
CREATE INDEX media_assets_type_status_idx ON media_assets (media_type, processing_status);
