-- Core: wallets and payments

CREATE TABLE wallet (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_name VARCHAR(200)   NOT NULL,
    balance    NUMERIC(19, 2) NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ    NOT NULL DEFAULT now(),
    -- last line of defence: even a bug in the application cannot make a balance negative
    CONSTRAINT wallet_balance_non_negative CHECK (balance >= 0)
);

CREATE TABLE payment (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    type             VARCHAR(20)    NOT NULL,
    status           VARCHAR(20)    NOT NULL,
    source_wallet_id BIGINT REFERENCES wallet (id),
    target_wallet_id BIGINT REFERENCES wallet (id),
    amount           NUMERIC(19, 2) NOT NULL,
    idempotency_key  VARCHAR(100),
    created_at       TIMESTAMPTZ    NOT NULL DEFAULT now(),
    posted_at        TIMESTAMPTZ,
    CONSTRAINT payment_amount_positive CHECK (amount > 0),
    CONSTRAINT payment_type_valid CHECK (type IN ('TOP_UP', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT payment_status_valid CHECK (status IN ('CREATED', 'POSTED')),
    CONSTRAINT payment_wallets_match_type CHECK (
        (type = 'TOP_UP' AND source_wallet_id IS NULL AND target_wallet_id IS NOT NULL) OR
        (type = 'WITHDRAWAL' AND source_wallet_id IS NOT NULL AND target_wallet_id IS NULL) OR
        (type = 'TRANSFER' AND source_wallet_id IS NOT NULL AND target_wallet_id IS NOT NULL
             AND source_wallet_id <> target_wallet_id)
    ),
    CONSTRAINT payment_posted_at_matches_status CHECK ((status = 'POSTED') = (posted_at IS NOT NULL))
);

CREATE UNIQUE INDEX payment_idempotency_key_uq ON payment (idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX payment_source_wallet_idx ON payment (source_wallet_id) WHERE source_wallet_id IS NOT NULL;
CREATE INDEX payment_target_wallet_idx ON payment (target_wallet_id) WHERE target_wallet_id IS NOT NULL;

-- Extension: funding requests (depends on core, core does not depend on it)

CREATE TABLE funding_request (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_wallet_id BIGINT      NOT NULL REFERENCES wallet (id),
    target_wallet_id BIGINT      NOT NULL REFERENCES wallet (id),
    status           VARCHAR(20) NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT funding_request_status_valid
        CHECK (status IN ('APPROVED', 'SUSPENDED', 'PARTIALLY_PAID', 'FULLY_PAID')),
    CONSTRAINT funding_request_distinct_wallets CHECK (source_wallet_id <> target_wallet_id)
);

CREATE TABLE funding_schedule_item (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    funding_request_id BIGINT         NOT NULL REFERENCES funding_request (id),
    due_date           DATE           NOT NULL,
    amount             NUMERIC(19, 2) NOT NULL,
    -- at most one payment per item: the column is written once, and a payment can belong to one item only
    payment_id         BIGINT UNIQUE REFERENCES payment (id),
    payment_origin     VARCHAR(10),
    paid_at            TIMESTAMPTZ,
    CONSTRAINT schedule_item_amount_positive CHECK (amount > 0),
    CONSTRAINT schedule_item_origin_valid CHECK (payment_origin IN ('AUTO', 'MANUAL')),
    CONSTRAINT schedule_item_origin_with_payment CHECK ((payment_id IS NULL) = (payment_origin IS NULL)),
    CONSTRAINT schedule_item_paid_requires_payment CHECK (paid_at IS NULL OR payment_id IS NOT NULL)
);

CREATE INDEX schedule_item_request_idx ON funding_schedule_item (funding_request_id);
-- the auto-payment job scans only items that still need a payment
CREATE INDEX schedule_item_pending_due_idx ON funding_schedule_item (due_date, id) WHERE payment_id IS NULL;
