ALTER TABLE ai_conversations
    ADD COLUMN report_type VARCHAR(32) NOT NULL DEFAULT 'OPERATIONS_SUMMARY'
        CHECK (report_type IN ('OPERATIONS_SUMMARY', 'CAMPAIGN_RECONCILIATION')),
    ADD COLUMN title VARCHAR(255);

DROP INDEX ai_conversations_owner_period_idx;

CREATE INDEX ai_conversations_report_history_idx
    ON ai_conversations (user_id, owner_role, report_type, created_at DESC, id DESC);

CREATE INDEX playback_logs_campaign_completed_idx
    ON playback_logs (campaign_id, started_at) WHERE result = 'COMPLETED' AND campaign_id IS NOT NULL;

CREATE INDEX device_commands_schedule_ack_idx
    ON device_commands (device_id, acknowledged_at)
    WHERE command_type = 'PUBLISH_SCHEDULE' AND status = 'ACKNOWLEDGED';
