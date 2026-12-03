package com.demosacco.rest_handlers.loans;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiException;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

/**
 * Quotes the amount that settles an active loan today:
 * outstanding penalties + unpaid interest on installments already due + interest accrued since the last due date
 * (or disbursement) on the outstanding principal, at annual rate / 12 / 30 per day + outstanding principal.
 */
@EndpointProps (prefixPath = "/get-early-settlement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetEarlySettlement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        int memberNumber = Validators.requirePositiveInt(requestBody, "member_no");
        String loanAccountNumber = Validators.requireText(requestBody, "account_no");
        Map<String, Object> quote = DatabaseOperationsHikari.inTransaction(connection ->
            getEarlySettlement(connection, memberNumber, loanAccountNumber, LocalDate.now()));
        ApiResponse.sendJson(httpServerExchange, 200, quote);
    }

    public static Map<String, Object> getEarlySettlement(Connection connection, int memberNumber, String loanAccountNumber, LocalDate today) throws SQLException
    {
        Map<String, Object> loan = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT l.loan_status, l.loan_balance, l.disbursement_date::date AS disbursement_date, lp.interest_rate
                FROM loans l
                JOIN loan_products lp ON lp.product_id = l.product_id
                WHERE l.loan_account_no = ? AND l.member_no = ?
                """, List.of(loanAccountNumber, memberNumber)).get(1);
        if (loan == null)
        {
            throw new ApiException(404, "Loan " + loanAccountNumber + " not found for member " + memberNumber);
        }
        if (!"ACTIVE".equals(String.valueOf(loan.get("loan_status"))))
        {
            throw new ApiException(422, "Loan is not active (status " + loan.get("loan_status") + ")");
        }
        BigDecimal remainingPrincipal = Validators.toMoney(loan.get("loan_balance"));
        BigDecimal annualInterest = new BigDecimal(String.valueOf(loan.get("interest_rate")));

        Map<String, Object> dueInterestRow = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT COALESCE(SUM(interest_amount), 0) AS due_interest, MAX(due_date) AS last_due_date
                FROM loans_schedule
                WHERE loan_account_no = ? AND due_date <= ?
                """, List.of(loanAccountNumber, today)).get(1);
        // interest still owed on installments already due (only unpaid installments have a non-zero balance left)
        BigDecimal dueInterest = Validators.toMoney(dueInterestRow.get("due_interest"));
        LocalDate accrualStart = toLocalDate(dueInterestRow.get("last_due_date"));
        if (accrualStart == null)
        {
            accrualStart = toLocalDate(loan.get("disbursement_date"));
        }
        long days = (accrualStart == null) ? 0 : Math.max(0, ChronoUnit.DAYS.between(accrualStart, today));
        BigDecimal accruedInterest = calculateDailyInterest(remainingPrincipal, days, annualInterest);
        BigDecimal penaltyAmount = fetchPenaltyAmount(connection, loanAccountNumber);
        BigDecimal totalAmountDue = penaltyAmount.add(dueInterest).add(accruedInterest).add(remainingPrincipal);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("loan_account_no", loanAccountNumber);
        response.put("as_of_date", today.toString());
        response.put("outstanding_principal", remainingPrincipal);
        response.put("due_interest", dueInterest);
        response.put("accrued_interest", accruedInterest);
        response.put("accrued_interest_days", days);
        response.put("penalties", penaltyAmount);
        response.put("early_settlement_total_amount", totalAmountDue);
        return response;
    }

    private static LocalDate toLocalDate(Object value)
    {
        if (value instanceof java.sql.Date date)
        {
            return date.toLocalDate();
        }
        if (value instanceof LocalDate localDate)
        {
            return localDate;
        }
        return (value == null) ? null : LocalDate.parse(String.valueOf(value).substring(0, 10));
    }

    public static BigDecimal calculateDailyInterest(BigDecimal remainingPrinciple, long days, BigDecimal annualInterest)
    {
        // 30/360 convention: annual rate / 12 months / 30 days
        return remainingPrinciple.multiply(annualInterest).multiply(BigDecimal.valueOf(days))
            .divide(BigDecimal.valueOf(100L * 12 * 30), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal fetchPenaltyAmount(Connection connection, String loanAccountNumber) throws SQLException
    {
        Map<String, Object> row = DatabaseOperationsHikari.runDbQuery(connection, """
                SELECT COALESCE(SUM(p.amount), 0) AS penalty_amount
                FROM penalties p
                JOIN loans_schedule ls ON ls.installment_id = p.installment_id
                WHERE ls.loan_account_no = ? AND p.status IN ('PENDING', 'PARTIAL')
                """, List.of(loanAccountNumber)).get(1);
        return Validators.toMoney(row.get("penalty_amount"));
    }
}
