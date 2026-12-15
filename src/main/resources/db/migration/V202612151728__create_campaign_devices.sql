CREATE TABLE campaign_devices (
    id UUID PRIMARY KEY,
    campaign_id UUID NOT NULL REFERENCES campaigns (id) ON DELETE CASCADE,
    device_id UUID NOT NULL REFERENCES devices (id),
    UNIQUE (campaign_id, device_id)
);

CREATE INDEX campaign_devices_device_id_idx ON campaign_devices (device_id);
