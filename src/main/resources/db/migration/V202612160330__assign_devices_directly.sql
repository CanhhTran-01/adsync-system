-- Các yêu cầu chưa được duyệt không cấp quyền sử dụng thiết bị.
UPDATE devices
SET operator_user_id = NULL, updated_at = CURRENT_TIMESTAMP
WHERE approval_status IN ('PENDING', 'REJECTED') AND operator_user_id IS NOT NULL;

ALTER TABLE devices
    DROP CONSTRAINT devices_mqtt_provisioning_eligibility_check,
    DROP CONSTRAINT devices_approval_status_check,
    DROP CONSTRAINT devices_review_metadata_check,
    DROP COLUMN approval_status,
    DROP COLUMN reviewed_by,
    DROP COLUMN reviewed_at,
    ADD CONSTRAINT devices_mqtt_provisioning_eligibility_check
        CHECK (mqtt_provisioning_status = 'NOT_REQUESTED' OR operator_user_id IS NOT NULL);
