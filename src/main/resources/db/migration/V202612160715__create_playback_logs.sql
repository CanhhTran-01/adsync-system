CREATE TABLE playback_logs (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL,
    device_id UUID NOT NULL REFERENCES devices (id),
    media_asset_id UUID REFERENCES media_assets (id) ON DELETE SET NULL,
    campaign_id UUID REFERENCES campaigns (id) ON DELETE SET NULL,
    schedule_entry_id UUID REFERENCES schedule_entries (id) ON DELETE SET NULL,
    started_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ NOT NULL,
    result VARCHAR(32) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT playback_logs_device_event_key UNIQUE (device_id, event_id),
    CONSTRAINT playback_logs_valid_window CHECK (ended_at >= started_at),
    CONSTRAINT playback_logs_result_not_blank CHECK (result ~ '[^[:space:]]')
);

CREATE INDEX playback_logs_device_started_at_idx ON playback_logs (device_id, started_at DESC, id DESC);
