-- Idempotency keys expire (see IdempotencyKeyCleanupJob): the job finds old keys through this index
-- instead of scanning the whole payment table.
CREATE INDEX payment_idempotency_created_idx ON payment (created_at) WHERE idempotency_key IS NOT NULL;
