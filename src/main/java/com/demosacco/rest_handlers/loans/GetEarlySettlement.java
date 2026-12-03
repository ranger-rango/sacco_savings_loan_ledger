package com.demosacco.rest_handlers.loans;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/get-early-settlement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetEarlySettlement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            String loanAccountNumber = requestBody.get("account_no");
            response = getEarlySettlement(loanAccountNumber);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String getEarlySettlement(String loanAccountNumber)
    {
        // String loanAccountNumber = requestBody.get("account_no");
        LocalDate dateNow = LocalDate.now();
        Double remainingPrinciple = getRemainingPrincipal(loanAccountNumber, dateNow);
        long days = ChronoUnit.DAYS.between(dateNow, getLastPrinciplePaymentDate(loanAccountNumber));
        Double annualInterest = getAnnualInterest(loanAccountNumber);
        
        Double dailyAccruedInterest = calculateDailyInterest(remainingPrinciple, days, annualInterest);
        Double penaltyAmount = fetchPenaltyAmount(loanAccountNumber);
        Double totalAmountDue = penaltyAmount + dailyAccruedInterest + remainingPrinciple;
        HashMap<String, Double> responseMap = new HashMap<>();
        responseMap.put("early_settlement_total_amount", totalAmountDue);
        ObjectMapper objectMapper = new ObjectMapper();

        try
        {
            return objectMapper.writeValueAsString(responseMap);
        }
        catch (JsonProcessingException e)
        {
            e.printStackTrace();
            return "";
        }
    }

    public static Double getRemainingPrincipal(String loanAccountNumber, LocalDate dateNow)
    {
        String sql = """
                SELECT ln.loan_amount - SUM(gl.debit_amount - gl.credit_amount) AS remaining_principle
                FROM loans ln
                JOIN general_ledger gl ON ln.loan_account_no = gl.account_no
                WHERE gl.account_no = ? AND gl.transaction_category = 'LOAN_REPAYMENT' AND gl.date_created <= ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber, dateNow);
        Double remainingPrinciple = 0.00;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            remainingPrinciple = (Double) resultsMap.get(1).get("remaining_principle");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return remainingPrinciple;
    }

    public static Double calculateDailyInterest(Double remainingPrinciple, long days, Double annualInterest)
    {
        Double dailyInterestRate = annualInterest / 12 / 100 / 30;
        return remainingPrinciple * dailyInterestRate * days;
    }

    public static LocalDate getLastPrinciplePaymentDate(String loanAccountNumber)
    {
        String sql = """
                SELECT date_created
                FROM general_ledger
                WHERE account_no = ?
                ORDER BY date_created DESC
                LIMIT 1;
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        LocalDate lastPrincipalDate = null;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            lastPrincipalDate = (LocalDate) resultsMap.get(1).get("date_created");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return lastPrincipalDate;
    }

    public static Double getAnnualInterest(String loanAccountNumber)
    {
        String sql = """
                SELECT lp.interest_rate
                FROM loan_products lp
                JOIN loans l ON lp.product_id = l.product_id
                WHERE l.loan_account_number = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        Double annualInterest = 0.00;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            annualInterest = (Double) resultsMap.get(1).get("interest_rate");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return annualInterest;
    }

    public static Double fetchPenaltyAmount(String loanAccountNumber)
    {
        String sql = """
                SELECT COALESCE(SUM(p.amount), 0) AS penalty_amount
                FROM penalties p
                JOIN loans_schedule ls ON ls.installment_id = p.installment_id
                WHERE p.status = 'PENDING' OR p.status = 'PARTIAL';
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        Double penaltyAmount = 0.00;
        try
        {
            Map<Integer, Map<String, Object>> resultsMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            penaltyAmount = (Double) resultsMap.get(1).get("penalty_amount");
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return penaltyAmount;
    }

}
