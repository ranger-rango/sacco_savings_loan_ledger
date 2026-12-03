-- 001: make every ledger posting reference a row in "accounts".
--
-- general_ledger.account_no had foreign keys to BOTH accounts.account_no and loans.loan_account_no, so a row could
-- only be inserted for an account number present in both tables. Loan accounts are now also opened in "accounts"
-- (account type LN), so the FK to accounts alone covers every posting.
BEGIN;

ALTER TABLE "general_ledger" DROP CONSTRAINT IF EXISTS "general_ledger_loan_account_no_foreign";

-- open an accounts row for loans applied for before this change
INSERT INTO "accounts" ("member_no", "account_id", "account_no", "account_name", "available_balance", "actual_balance", "date_created", "date_modified")
SELECT l.member_no, at.account_id, l.loan_account_no, CONCAT_WS(' ', m.first_name, NULLIF(m.middle_name, ''), m.surname), 0.00, 0.00, NOW(), NOW()
FROM "loans" l
JOIN "members" m ON m.member_no = l.member_no
JOIN "account_types" at ON at.account_code = 'LN'
WHERE NOT EXISTS (SELECT 1 FROM "accounts" a WHERE a.account_no = l.loan_account_no);

-- lookups used by statements and the duplicate-reference check
CREATE INDEX IF NOT EXISTS "general_ledger_transaction_reference_idx" ON "general_ledger" ("transaction_reference");
CREATE INDEX IF NOT EXISTS "general_ledger_account_no_idx" ON "general_ledger" ("account_no");

COMMIT;
