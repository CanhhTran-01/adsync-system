ALTER TABLE ai_conversations
    DROP CONSTRAINT ai_conversations_report_type_check,
    ADD CONSTRAINT ai_conversations_report_type_check
        CHECK (report_type IN ('OPERATIONS_SUMMARY', 'CAMPAIGN_RECONCILIATION', 'SCHEDULING'));
