package com.demosacco.rest_handlers.loans;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.jobs.ProcessLoans;
import com.demosacco.rest_handlers.accounts.GetAccounts;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Repays a loan from cash (the incoming clearing account) or from the member's own savings ("source_account").
 * The amount goes to outstanding penalties first, then to installments in due-date order (interest, then principal).
 * Cash left over once the loan is fully repaid is deposited to the member's savings. All in one transaction.
 */
@EndpointProps (prefixPath = "/loan-repayment", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class RepayLoan implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, repayLoan(requestBody));
    }

    public static Map<String, Object> repayLoan(HashMap<String, String> requestBody) throws Exception
    {
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String loanAccountNumber = Validators.requireText(requestBody, "account_no");
        BigDecimal transactionAmount = Validators.requireAmount(requestBody, "amount");
        String transactionReference = Validators.requireText(requestBody, "transaction_reference");
        String srcAccount = requestBody.get("source_account");
        String sourceAccount = (srcAccount != null && !srcAccount.isBlank()) ? srcAccount.trim() : null;

        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            Map<String, Object> loan = lockActiveLoan(connection, memberNumber, loanAccountNumber);
            WriteLedger.claimTransactionReference(connection, transactionReference);
            String debitAccount = resolveDebitAccount(connection, memberNumber, sourceAccount);

            Map<String, BigDecimal> paid = new LinkedHashMap<>();
            BigDecimal remaining = payPenalties(connection, loanAccountNumber, transactionAmount, debitAccount, transactionReference, paid);
            remaining = payInstallments(connection, loanAccountNumber, remaining, debitAccount, transactionReference, paid);

            BigDecimal toSavings = BigDecimal.ZERO.setScale(2);
            if (remaining.signum() > 0 && sourceAccount == null)
            {
                String savingsAccount = GetAccounts.getAccountNumber(connection, String.valueOf(memberNumber), "SAVINGS");
                if (savingsAccount.isEmpty())
                {
                    throw new ApiException(422, "Amount exceeds the loan balance and the member has no savings account for the excess");
                }
                WriteLedger.writeTransaction(connection, transactionReference, "DEPOSIT", debitAccount, savingsAccount, remaining);
                toSavings = remaining;
            }

            Map<String, Object> loanAfter = DatabaseOperationsHikari.runDbQuery(connection,
                "SELECT loan_balance, loan_status FROM loans WHERE loan_account_no = ?", List.of(loanAccountNumber)).get(1);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("transaction_reference", transactionReference);
            response.put("loan_account_no", loan.get("loan_account_no"));
            response.put("amount_received", transactionAmount);
            response.put("penalties_paid", paid.getOrDefault("penalties", BigDecimal.ZERO.setScale(2)));
            response.put("interest_paid", paid.getOrDefault("interest", BigDecimal.ZERO.setScale(2)));
            response.put("principal_paid", paid.getOrDefault("principal", BigDecimal.ZERO.setScale(2)));
            response.put("deposited_to_savings", toSavings);
            response.put("unused_amount", sourceAccount == null ? BigDecimal.ZERO.setScale(2) : remaining);
            response.put("loan_balance", loanAfter.get("loan_balance"));
            response.put("loan_status", loanAfter.get("loan_status"));
            return response;
        });
    }

    /** Locks the member's loan row; 404 if it isn't theirs, 422 if it isn't ACTIVE. */
    static Map<String, Object> lockActiveLoan(Connection connection, int memberNumber, String loanAccountNumber) throws SQLException
    {
        Map<String, Object> loan = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT loan_account_no, loan_status, loan_balance, product_id, disbursement_date
                FROM loans
                WHERE loan_account_no = ? AND member_no = ?
                FOR UPDATE
                """, List.of(loanAccountNumber, memberNumber)).get(1);
        if (loan == null)
        {
            throw new ApiException(404, "Loan " + loanAccountNumber + " not found for member " + memberNumber);
        }
        if (!"ACTIVE".equals(String.valueOf(loan.get("loan_status"))))
        {
            throw new ApiException(422, "Loan is not active (status " + loan.get("loan_status") + ")");
        }
        return loan;
    }

    /** The member's own savings account if a source account was given, otherwise the incoming cash clearing account. */
    static String resolveDebitAccount(Connection connection, int memberNumber, String sourceAccount) throws SQLException
    {
        if (sourceAccount == null)
        {
            return GetAccounts.getBankClearingAccountIncoming(connection);
        }
        Map<String, Object> account = GetAccounts.requireMemberAccount(connection, memberNumber, sourceAccount);
        if (!"SAVINGS".equals(String.valueOf(account.get("account_type"))))
        {
            throw new ApiException(400, "source_account must be one of the member's savings accounts");
        }
        return sourceAccount;
    }

    static BigDecimal payPenalties(Connection connection, String loanAccountNumber, BigDecimal available, String debitAccount,
        String transactionReference, Map<String, BigDecimal> paid) throws SQLException
    {
        Map<Integer, Map<String, Object>> penalties = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT p.penalty_id, p.amount
                FROM penalties p
                JOIN loans_schedule ls ON ls.installment_id = p.installment_id
                WHERE p.status IN ('PENDING', 'PARTIAL') AND ls.loan_account_no = ?
                ORDER BY p.date_created, p.id
                FOR UPDATE OF p
                """, List.of(loanAccountNumber));
        BigDecimal remaining = available;
        for (int i = 1; i <= penalties.size() && remaining.signum() > 0; i++)
        {
            Map<String, Object> penalty = penalties.get(i);
            BigDecimal outstanding = Validators.toMoney(penalty.get("amount"));
            BigDecimal payment = remaining.min(outstanding);
            if (payment.signum() <= 0)
            {
                continue;
            }
            // NOTE: penalty income is credited to the bank expense account (BE-001), as in the original design.
            WriteLedger.writeTransaction(connection, transactionReference, "PENALTY", debitAccount,
                GetAccounts.getExpenseBankAccount(connection), payment);
            // penalties.amount holds the amount still outstanding
            DatabaseOperationsHikari.runDbQuery(connection, """
                    UPDATE penalties
                    SET amount = amount - ?,
                        status = CASE WHEN amount - ? <= 0 THEN 'PAID' ELSE 'PARTIAL' END::loan_penalty_status_enum,
                        date_modified = NOW()
                    WHERE penalty_id = ?
                    """, List.of(payment, payment, String.valueOf(penalty.get("penalty_id"))));
            remaining = remaining.subtract(payment);
            paid.merge("penalties", payment, BigDecimal::add);
        }
        return remaining;
    }

    static BigDecimal payInstallments(Connection connection, String loanAccountNumber, BigDecimal available, String debitAccount,
        String transactionReference, Map<String, BigDecimal> paid) throws SQLException
    {
        Map<Integer, Map<String, Object>> installments = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT installment_id, principal_amount, interest_amount, status
                FROM loans_schedule
                WHERE loan_account_no = ? AND status IN ('PENDING', 'PARTIAL', 'OVERDUE')
                ORDER BY due_date ASC, id ASC
                FOR UPDATE
                """, List.of(loanAccountNumber));
        String interestAccount = ProcessLoans.interestAccountNumber(loanAccountNumber);
        BigDecimal remaining = available;
        for (int i = 1; i <= installments.size() && remaining.signum() > 0; i++)
        {
            Map<String, Object> installment = installments.get(i);
            String installmentId = String.valueOf(installment.get("installment_id"));

            BigDecimal interestPayment = remaining.min(Validators.toMoney(installment.get("interest_amount")));
            if (interestPayment.signum() > 0)
            {
                WriteLedger.writeTransaction(connection, transactionReference, "LOAN_INTEREST", debitAccount, interestAccount, interestPayment);
                remaining = remaining.subtract(interestPayment);
                paid.merge("interest", interestPayment, BigDecimal::add);
            }

            BigDecimal principalPayment = remaining.min(Validators.toMoney(installment.get("principal_amount")));
            if (principalPayment.signum() > 0)
            {
                WriteLedger.writeTransaction(connection, transactionReference, "LOAN_REPAYMENT", debitAccount, loanAccountNumber, principalPayment);
                remaining = remaining.subtract(principalPayment);
                paid.merge("principal", principalPayment, BigDecimal::add);
                DatabaseOperationsHikari.runDbQuery(connection, """
                        UPDATE loans
                        SET loan_balance = loan_balance - ?,
                            loan_status = CASE WHEN loan_balance - ? <= 0 THEN 'CLOSED' ELSE loan_status END::loan_status_enum,
                            date_modified = NOW()
                        WHERE loan_account_no = ?
                        """, List.of(principalPayment, principalPayment, loanAccountNumber));
            }

            if (interestPayment.signum() > 0 || principalPayment.signum() > 0)
            {
                // the schedule's interest/principal columns hold what is still owed on the installment
                DatabaseOperationsHikari.runDbQuery(connection, """
                        UPDATE loans_schedule
                        SET interest_amount = interest_amount - ?,
                            principal_amount = principal_amount - ?,
                            status = CASE
                                WHEN interest_amount - ? <= 0 AND principal_amount - ? <= 0 THEN 'PAID'
                                WHEN status = 'OVERDUE' THEN 'OVERDUE'
                                ELSE 'PARTIAL'
                            END::loan_schedule_status_enum,
                            date_modified = NOW()
                        WHERE installment_id = ?
                        """, List.of(interestPayment, principalPayment, interestPayment, principalPayment, installmentId));
            }
        }
        return remaining;
    }
}
