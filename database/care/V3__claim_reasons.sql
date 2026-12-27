-- =====================================================================
-- dm_care · care-service
-- Problem-report reasons now use the storefront's labels (frontend/src/features/account/schemas.ts CLAIM_REASONS):
--   Damaged      → Damaged or leaking
--   Wrong item   → Wrong item or cut
--   Wrong weight → Weight much lower than ordered
-- =====================================================================

ALTER TABLE claim_items DROP CONSTRAINT IF EXISTS claim_items_reason_check;

UPDATE claim_items SET reason = 'Damaged or leaking'             WHERE reason = 'Damaged';
UPDATE claim_items SET reason = 'Wrong item or cut'              WHERE reason = 'Wrong item';
UPDATE claim_items SET reason = 'Weight much lower than ordered' WHERE reason = 'Wrong weight';

ALTER TABLE claim_items ADD CONSTRAINT claim_items_reason_check CHECK (reason IN (
    'Not fresh / spoiled', 'Damaged or leaking', 'Missing item', 'Wrong item or cut', 'Weight much lower than ordered', 'Other'));
