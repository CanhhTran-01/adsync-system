ALTER TABLE devices
    ADD COLUMN assignment_version INTEGER NOT NULL DEFAULT 0 CHECK (assignment_version >= 0),
    DROP CONSTRAINT devices_mqtt_provisioning_eligibility_check,
    ADD CONSTRAINT devices_mqtt_provisioning_eligibility_check
        CHECK (mqtt_provisioning_status IN ('NOT_REQUESTED', 'PROVISIONED') OR operator_user_id IS NOT NULL);

ALTER TABLE device_commands
    ADD COLUMN assignment_version INTEGER NOT NULL DEFAULT 0 CHECK (assignment_version >= 0);

ALTER TABLE playback_logs
    ADD COLUMN assignment_version INTEGER NOT NULL DEFAULT 0 CHECK (assignment_version >= 0);
