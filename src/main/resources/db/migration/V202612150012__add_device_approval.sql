-- Thiết bị hiện có và luồng đăng ký bởi ADMIN được xem là đã duyệt.
ALTER TABLE devices
    ADD COLUMN approval_status VARCHAR(16) NOT NULL DEFAULT 'APPROVED',
    ADD COLUMN reviewed_by UUID REFERENCES users(id),
    ADD COLUMN reviewed_at TIMESTAMPTZ,
    ADD CONSTRAINT devices_approval_status_check
        CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    ADD CONSTRAINT devices_review_metadata_check
        CHECK (
            (reviewed_by IS NULL AND reviewed_at IS NULL AND approval_status IN ('PENDING', 'APPROVED'))
            OR (reviewed_by IS NOT NULL AND reviewed_at IS NOT NULL AND approval_status IN ('APPROVED', 'REJECTED'))
        );
