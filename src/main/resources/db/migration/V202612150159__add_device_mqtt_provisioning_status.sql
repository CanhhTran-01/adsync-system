ALTER TABLE devices
    ADD COLUMN mqtt_provisioning_status VARCHAR(16) NOT NULL DEFAULT 'NOT_REQUESTED',
    ADD COLUMN mqtt_provisioned_at TIMESTAMPTZ,
    ADD CONSTRAINT devices_mqtt_provisioning_status_check
        CHECK (mqtt_provisioning_status IN ('NOT_REQUESTED', 'PENDING', 'PROVISIONED', 'FAILED')),
    ADD CONSTRAINT devices_mqtt_provisioned_at_check
        CHECK ((mqtt_provisioning_status = 'PROVISIONED') = (mqtt_provisioned_at IS NOT NULL)),
    ADD CONSTRAINT devices_mqtt_provisioning_eligibility_check
        CHECK (
            mqtt_provisioning_status = 'NOT_REQUESTED'
            OR (approval_status = 'APPROVED' AND operator_user_id IS NOT NULL)
        );
