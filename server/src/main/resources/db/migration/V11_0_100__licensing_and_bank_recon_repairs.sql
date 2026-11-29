-- 1. Repair ACTIVE paid client rows erroneously marked unpaid or retaining stale kick metadata
UPDATE licensed_client_registry
   SET is_purchased = TRUE,
       kicked_at = NULL,
       kick_reason = NULL
 WHERE UPPER(COALESCE(status, '')) = 'ACTIVE'
   AND tier IS NOT NULL
   AND UPPER(TRIM(tier)) <> 'NONE'
   AND (is_purchased IS NULL OR is_purchased = FALSE);

-- 2. Persist TDS deducted during bank reconciliation allocations so reversals restore invoice balances accurately
ALTER TABLE bank_reconciliation_allocation
    ADD COLUMN IF NOT EXISTS tds_amount NUMERIC(15, 2) NOT NULL DEFAULT 0;
