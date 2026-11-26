-- Ledger: an append-only record of every balance change of every wallet.
-- wallet.balance is a cached sum of the wallet's entries; the two must always agree
-- (balance = sum(CREDIT) - sum(DEBIT)), which makes balances auditable and reconcilable.

CREATE TABLE ledger_entry (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    wallet_id     BIGINT         NOT NULL REFERENCES wallet (id),
    payment_id    BIGINT REFERENCES payment (id),
    kind          VARCHAR(10)    NOT NULL,
    entry_type    VARCHAR(10)    NOT NULL,
    amount        NUMERIC(19, 2) NOT NULL,
    balance_after NUMERIC(19, 2) NOT NULL,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ledger_entry_kind_valid CHECK (kind IN ('OPENING', 'PAYMENT')),
    CONSTRAINT ledger_entry_type_valid CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ledger_entry_amount_positive CHECK (amount > 0),
    CONSTRAINT ledger_entry_balance_after_non_negative CHECK (balance_after >= 0),
    CONSTRAINT ledger_entry_payment_matches_kind CHECK ((kind = 'PAYMENT') = (payment_id IS NOT NULL))
);

-- a payment touches each wallet at most once: posting the same payment twice is impossible
CREATE UNIQUE INDEX ledger_entry_payment_wallet_uq ON ledger_entry (payment_id, wallet_id) WHERE payment_id IS NOT NULL;
-- wallet statement, newest first
CREATE INDEX ledger_entry_wallet_idx ON ledger_entry (wallet_id, id);

CREATE FUNCTION forbid_ledger_entry_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entry is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER ledger_entry_append_only
    BEFORE UPDATE OR DELETE ON ledger_entry
    FOR EACH ROW EXECUTE FUNCTION forbid_ledger_entry_change();

-- balances that existed before the ledger become opening entries
INSERT INTO ledger_entry (wallet_id, kind, entry_type, amount, balance_after)
SELECT id, 'OPENING', 'CREDIT', balance, balance
FROM wallet
WHERE balance > 0;
