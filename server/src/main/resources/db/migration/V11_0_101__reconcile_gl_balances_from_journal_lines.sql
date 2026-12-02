-- V11_0_101__reconcile_gl_balances_from_journal_lines.sql
-- Recompute authoritative chart_of_accounts.current_balance from opening_balance + POSTED/REVERSED journal lines
-- so cached balances stay 100% aligned with ledger lines across Chart of Accounts, GL Health Check, and Bank Recon.
UPDATE chart_of_accounts c
SET current_balance = COALESCE(c.opening_balance, 0) + COALESCE((
    SELECT SUM(
        CASE
            WHEN UPPER(c.account_type) IN ('ASSET', 'EXPENSE') THEN COALESCE(jl.debit_amount, 0) - COALESCE(jl.credit_amount, 0)
            ELSE COALESCE(jl.credit_amount, 0) - COALESCE(jl.debit_amount, 0)
        END
    )
    FROM journal_line jl
    JOIN journal_entry je ON je.id = jl.journal_entry_id
    WHERE jl.account_id = c.id
      AND UPPER(COALESCE(je.status, '')) IN ('POSTED', 'REVERSED')
), 0);
