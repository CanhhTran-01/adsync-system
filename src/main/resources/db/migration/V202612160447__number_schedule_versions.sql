CREATE SEQUENCE schedule_version_number_seq AS INTEGER
    OWNED BY schedule_versions.version_number;

-- Cấp số mới sau phiên bản lớn nhất đã lưu khi nâng cấp cơ sở dữ liệu.
SELECT setval(
    'schedule_version_number_seq',
    GREATEST(COALESCE(MAX(version_number), 1), 1),
    COALESCE(MAX(version_number), 0) >= 1
)
FROM schedule_versions;

ALTER TABLE schedule_versions
    ALTER COLUMN version_number SET DEFAULT nextval('schedule_version_number_seq');
