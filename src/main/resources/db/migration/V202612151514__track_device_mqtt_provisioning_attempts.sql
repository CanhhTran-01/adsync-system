ALTER TABLE devices
    ADD COLUMN mqtt_provisioning_attempt_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN mqtt_provisioning_next_attempt_at TIMESTAMPTZ,
    ADD CONSTRAINT devices_mqtt_provisioning_attempt_count_check
        CHECK (mqtt_provisioning_attempt_count >= 0);
