-- Demo data so the API can be tried right after start-up.
-- Lives in a separate Flyway location (db/demo): not used by tests, and left out in production
-- with APP_FLYWAY_LOCATIONS=classpath:db/migration.
--
-- A repeatable migration: Flyway runs it after all versioned ones, so it always sees the complete schema
-- and new schema migrations never have to be squeezed in around it. It inserts only into an empty database,
-- so a re-run (when this file changes) does nothing on a database that already has data.
--
-- Schedule dates are relative to today in the application's time zone (app.zone-id), so that the auto mode
-- has something to do right away; CURRENT_DATE would be the DB server's date (UTC in the container).

DO $$
DECLARE
    today DATE := (now() AT TIME ZONE '${zoneId}')::date;
BEGIN
    IF EXISTS (SELECT 1 FROM wallet) THEN
        RETURN;
    END IF;

    INSERT INTO wallet (id, owner_name, balance) OVERRIDING SYSTEM VALUE VALUES
        (1, 'Alice', 10000.00),
        (2, 'Bob',    5000.00),
        (3, 'Carol',  2500.00),
        (4, 'Dave',      0.00),
        (5, 'Eve',     150.00);

    -- every balance needs its ledger entries: balance = sum of the wallet's entries
    INSERT INTO ledger_entry (wallet_id, kind, entry_type, amount, balance_after)
    SELECT id, 'OPENING', 'CREDIT', balance, balance FROM wallet WHERE balance > 0;

    INSERT INTO funding_request (id, source_wallet_id, target_wallet_id, status) OVERRIDING SYSTEM VALUE VALUES
        (1, 1, 2, 'APPROVED'),   -- overdue and today's items: the auto mode creates payments right away
        (2, 2, 3, 'APPROVED'),   -- everything in the future: try a manual payment
        (3, 5, 4, 'APPROVED'),   -- the source wallet is short of money: confirmation fails with 422
        (4, 3, 1, 'APPROVED');   -- one future item: manual payment + confirm = FULLY_PAID in two requests

    INSERT INTO funding_schedule_item (id, funding_request_id, due_date, amount) OVERRIDING SYSTEM VALUE VALUES
        (1, 1, today - 1,  1000.00),
        (2, 1, today,      1000.00),
        (3, 1, today + 30, 1000.00),
        (4, 2, today + 7,   500.00),
        (5, 2, today + 37,  500.00),
        (6, 3, today + 10, 1000.00),
        (7, 4, today + 14,  300.00);

    -- explicit ids above: move the sequences past them
    PERFORM setval(pg_get_serial_sequence('wallet', 'id'), (SELECT max(id) FROM wallet));
    PERFORM setval(pg_get_serial_sequence('funding_request', 'id'), (SELECT max(id) FROM funding_request));
    PERFORM setval(pg_get_serial_sequence('funding_schedule_item', 'id'), (SELECT max(id) FROM funding_schedule_item));
END
$$;
