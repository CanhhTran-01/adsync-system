ALTER TABLE devices
    ADD COLUMN device_api_token_hash BYTEA,
    ADD CONSTRAINT devices_api_token_hash_length_check
        CHECK (device_api_token_hash IS NULL OR octet_length(device_api_token_hash) = 32),
    ADD CONSTRAINT devices_api_token_hash_key UNIQUE (device_api_token_hash);
