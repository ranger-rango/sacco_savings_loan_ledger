-- 002: recompute member account balances from the general ledger.
--
-- Before balances were maintained on posting, deposits/disbursements/repayments were written to the ledger without
-- updating accounts.available_balance / actual_balance. This sets every member-owned account's balances to its
-- ledger balance (ASSET/EXPENSE: debits - credits; others: credits - debits). Internal bank accounts are untouched.
BEGIN;

UPDATE "accounts" a
SET "available_balance" = s.ledger_balance,
    "actual_balance" = s.ledger_balance,
    "date_modified" = NOW()
FROM (
    SELECT a2.account_no,
        COALESCE(SUM(
            CASE WHEN at.account_category IN ('ASSET', 'EXPENSE') THEN gl.debit_amount - gl.credit_amount
                 ELSE gl.credit_amount - gl.debit_amount END
        ), 0) AS ledger_balance
    FROM "accounts" a2
    JOIN "account_types" at ON at.account_id = a2.account_id
    LEFT JOIN "general_ledger" gl ON gl.account_no = a2.account_no
    WHERE a2.member_no IS NOT NULL
    GROUP BY a2.account_no
) s
WHERE a.account_no = s.account_no
  AND (a.available_balance <> s.ledger_balance OR a.actual_balance <> s.ledger_balance);

COMMIT;
