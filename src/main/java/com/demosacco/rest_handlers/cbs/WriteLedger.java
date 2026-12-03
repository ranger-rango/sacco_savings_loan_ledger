package com.demosacco.rest_handlers.cbs;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.Validators;

/**
 * Posts double-entry transactions straight to the general ledger and keeps the accounts' balances in step.
 * Every method takes the caller's connection so the GL rows and balance updates commit or roll back together.
 */
public class WriteLedger
{
    /**
     * Posts one balanced pair: debit {@code debitAccount}, credit {@code creditAccount} by {@code amount}.
     * Balances move by the account category's normal side: ASSET/EXPENSE grow on debit,
     * LIABILITY/EQUITY/REVENUE grow on credit. A member-owned account may not go below zero.
     *
     * @return the transaction_id shared by both GL rows
     */
    public static String writeTransaction(Connection connection, String transactionReference, String transactionCategory,
        String debitAccount, String creditAccount, BigDecimal amount) throws SQLException
    {
        if (amount == null || amount.signum() <= 0)
        {
            throw new ApiException(400, "Transaction amount must be greater than zero");
        }
        if (debitAccount == null || creditAccount == null || debitAccount.isBlank() || creditAccount.isBlank())
        {
            throw new ApiException(500, "Ledger posting is missing an account");
        }
        if (debitAccount.equals(creditAccount))
        {
            throw new ApiException(400, "Debit and credit accounts must differ");
        }
        BigDecimal postedAmount = Validators.toMoney(amount);
        BigDecimal zero = BigDecimal.ZERO.setScale(2);

        // Update balances first: this locks both account rows for the rest of the transaction.
        applyToBalance(connection, debitAccount, postedAmount, zero);
        applyToBalance(connection, creditAccount, zero, postedAmount);

        String transactionId = String.valueOf(UUID.randomUUID());
        String sql = """
                INSERT INTO general_ledger (transaction_id, transaction_reference, account_no, transaction_category, debit_amount, credit_amount, entry_status, date_created, date_modified)
                VALUES (?, ?, ?, ?::transaction_category_enum, ?, ?, 'POSTED', NOW(), NOW()),
                (?, ?, ?, ?::transaction_category_enum, ?, ?, 'POSTED', NOW(), NOW());
                """;
        List<Object> sqlParams = Arrays.asList(
            transactionId, transactionReference, debitAccount, transactionCategory, postedAmount, zero,
            transactionId, transactionReference, creditAccount, transactionCategory, zero, postedAmount);
        DatabaseOperationsHikari.runDbQuery(connection, sql, sqlParams);
        return transactionId;
    }

    private static void applyToBalance(Connection connection, String accountNumber, BigDecimal debit, BigDecimal credit) throws SQLException
    {
        String sql = """
                UPDATE accounts a
                SET
                    available_balance = a.available_balance + delta.amount,
                    actual_balance = a.actual_balance + delta.amount,
                    date_modified = NOW()
                FROM (
                    SELECT CASE
                        WHEN at.account_category IN ('ASSET', 'EXPENSE') THEN ?::numeric - ?::numeric
                        ELSE ?::numeric - ?::numeric
                    END AS amount
                    FROM accounts ia
                    JOIN account_types at ON at.account_id = ia.account_id
                    WHERE ia.account_no = ?
                ) delta
                WHERE a.account_no = ?
                RETURNING a.member_no, a.available_balance
                """;
        Map<Integer, Map<String, Object>> result = DatabaseOperationsHikari.runDbQuery(connection, sql,
            List.of(debit, credit, credit, debit, accountNumber, accountNumber));
        Map<String, Object> row = result.get(1);
        if (row == null || !row.containsKey("available_balance"))
        {
            throw new ApiException(404, "Account not found: " + accountNumber);
        }
        BigDecimal newBalance = Validators.toMoney(row.get("available_balance"));
        if (row.get("member_no") != null && newBalance.signum() < 0)
        {
            throw new ApiException(422, "Insufficient balance in account " + accountNumber);
        }
    }

    /**
     * Serialises requests that share a transaction_reference and rejects a reference that is already in the ledger,
     * so a retried request cannot post twice. Call inside the transaction, before posting.
     */
    public static void claimTransactionReference(Connection connection, String transactionReference) throws SQLException
    {
        DatabaseOperationsHikari.runDbQuery(connection, "SELECT pg_advisory_xact_lock(hashtext(?)) AS locked", List.of(transactionReference));
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection,
            "SELECT EXISTS (SELECT 1 FROM general_ledger WHERE transaction_reference = ?) AS exists_flag",
            List.of(transactionReference)).get(1);
        if (Boolean.TRUE.equals(row.get("exists_flag")))
        {
            throw new ApiException(409, "Duplicate transaction_reference: " + transactionReference);
        }
    }
}
