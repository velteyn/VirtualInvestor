-- Margin-account terms per bank (margin-accounts): the multiplier applied to
-- the preset's daily margin-loan rate, plus the daily borrow fee on short
-- stock value. Backfills keep replay-exact defaults; per-bank pricing below
-- makes bank choice matter for levered books.
ALTER TABLE banks ADD COLUMN margin_rate_multiplier DOUBLE PRECISION NOT NULL DEFAULT 1.0
    CHECK (margin_rate_multiplier >= 0);
ALTER TABLE banks ADD COLUMN borrow_fee_daily_rate DOUBLE PRECISION NOT NULL DEFAULT 0.0005
    CHECK (borrow_fee_daily_rate >= 0);

UPDATE banks SET margin_rate_multiplier = 1.0, borrow_fee_daily_rate = 0.0005
    WHERE bank_id = 'first-ledger';
UPDATE banks SET margin_rate_multiplier = 1.2, borrow_fee_daily_rate = 0.0008
    WHERE bank_id = 'meridian';
UPDATE banks SET margin_rate_multiplier = 1.5, borrow_fee_daily_rate = 0.001
    WHERE bank_id = 'apex';
