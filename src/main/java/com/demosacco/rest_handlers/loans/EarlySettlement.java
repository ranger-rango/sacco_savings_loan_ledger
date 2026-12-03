package com.demosacco.rest_handlers.loans;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.jobs.ProcessLoans;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Settles an active loan in full. "settlement_amount" must equal today's quote from /get-early-settlement.
 * Posts penalties, interest and principal, marks every installment PAID and closes the loan, in one transaction.
 */
@EndpointProps (prefixPath = "/early-settlement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class EarlySettlement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, earlySettlement(requestBody));
    }

    public static Map<String, Object> earlySettlement(HashMap<String, String> requestBody) throws Exception
    {
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String loanAccountNumber = Validators.requireText(requestBody, "account_no");
        String transactionReference = Validators.requireText(requestBody, "transaction_reference");
        BigDecimal settlementAmount = Validators.requireAmount(requestBody, "settlement_amount");
        String srcAccount = requestBody.get("source_account");
        String sourceAccount = (srcAccount != null && !srcAccount.isBlank()) ? srcAccount.trim() : null;

        return DatabaseOperationsHikari.inTransaction(connection ->
        {
            RepayLoan.lockActiveLoan(connection, memberNumber, loanAccountNumber);
            Map<String, Object> quote = GetEarlySettlement.getEarlySettlement(connection, memberNumber, loanAccountNumber, LocalDate.now());
            BigDecimal quotedAmount = Validators.toMoney(quote.get("early_settlement_total_amount"));
            if (settlementAmount.compareTo(quotedAmount) != 0)
            {
                throw new ApiException(422, "settlement_amount must equal today's settlement amount of " + quotedAmount.toPlainString());
            }
            WriteLedger.claimTransactionReference(connection, transactionReference);
            String debitAccount = RepayLoan.resolveDebitAccount(connection, memberNumber, sourceAccount);

            Map<String, BigDecimal> paid = new LinkedHashMap<>();
            RepayLoan.payPenalties(connection, loanAccountNumber, Validators.toMoney(quote.get("penalties")), debitAccount, transactionReference, paid);

            BigDecimal interest = Validators.toMoney(quote.get("due_interest")).add(Validators.toMoney(quote.get("accrued_interest")));
            if (interest.signum() > 0)
            {
                WriteLedger.writeTransaction(connection, transactionReference, "LOAN_INTEREST", debitAccount,
                    ProcessLoans.interestAccountNumber(loanAccountNumber), interest);
            }
            BigDecimal principal = Validators.toMoney(quote.get("outstanding_principal"));
            if (principal.signum() > 0)
            {
                WriteLedger.writeTransaction(connection, transactionReference, "LOAN_REPAYMENT", debitAccount, loanAccountNumber, principal);
            }

            DatabaseOperationsHikari.runDbQuery(connection, """
                    UPDATE loans
                    SET loan_status = 'CLOSED', loan_balance = 0.00, date_modified = NOW()
                    WHERE loan_account_no = ?
                    """, List.of(loanAccountNumber));
            DatabaseOperationsHikari.runDbQuery(connection, """
                    UPDATE loans_schedule
                    SET interest_amount = 0.00, principal_amount = 0.00, status = 'PAID', date_modified = NOW()
                    WHERE loan_account_no = ? AND status <> 'PAID'
                    """, List.of(loanAccountNumber));

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("status", "SUCCESS");
            response.put("settlement_status", "SUCCESS");
            response.put("transaction_reference", transactionReference);
            response.put("loan_account_no", loanAccountNumber);
            response.put("penalties_paid", paid.getOrDefault("penalties", BigDecimal.ZERO.setScale(2)));
            response.put("interest_paid", interest);
            response.put("principal_paid", principal);
            response.put("total_paid", settlementAmount);
            response.put("loan_status", "CLOSED");
            return response;
        });
    }
}
