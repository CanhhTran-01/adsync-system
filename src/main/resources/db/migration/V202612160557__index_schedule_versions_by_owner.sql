CREATE INDEX schedule_versions_owner_created_at_idx ON schedule_versions (created_by, created_at DESC, id DESC);
