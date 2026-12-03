package com.demosacco.rest_handlers.loans;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.rest_handlers.accounts.GetAccounts;
import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/early-settlement", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class EarlySettlement implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = earlySettlement(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String earlySettlement(HashMap<String, String> requestBody)
    {
        String srcAccount = requestBody.get("source_account");
        String sourceAccount = (srcAccount != null && !srcAccount.isEmpty()) ? srcAccount : null;
        String debittingAccountNumber = (sourceAccount != null) ? sourceAccount : GetAccounts.getBankClearingAccountIncoming();
        String transactionReference = requestBody.get("transaction_reference");
        Double earlySettlementAmount = Double.parseDouble(requestBody.get("settlement_amount"));
        Double fetchedEarlySettlementAmount = 0.00;
        String loanAccountNumber = requestBody.get("account_no");
        String strGetEarlySettlementJson = GetEarlySettlement.getEarlySettlement(loanAccountNumber);
        ObjectMapper objectMapper = new ObjectMapper();
        JsonNode jsonNode;
        HashMap<String, String> responseMap = new HashMap<>();
        try
        {
            jsonNode = objectMapper.readTree(strGetEarlySettlementJson);
            fetchedEarlySettlementAmount = (jsonNode != null && jsonNode.hasNonNull("early_settlement_total_amount")) ? jsonNode.get("early_settlement_total_amount").asDouble() : 0.00;
            if (earlySettlementAmount.equals(fetchedEarlySettlementAmount))
            {
                if (payEarlySettlement(loanAccountNumber, transactionReference, debittingAccountNumber, earlySettlementAmount))
                {
                    if (tryUpdateLoansAndLoanSchedule(loanAccountNumber))
                    {
                        responseMap.put("settlement_status", "SUCCESS");
                    }
                }
                else
                {
                    responseMap.put("settlement_status", "ERROR");
                }
                return objectMapper.writeValueAsString(responseMap);
            }
        }
        catch (JsonProcessingException e)
        {
            e.printStackTrace();
        }
        return "";
    }

    public static boolean payEarlySettlement(String loanAccountNumber, String transactionReference, String debittingAccountNumber, Double earlySettlementAmount)
    {
        HashMap<String, String> debitBankTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", debittingAccountNumber);
            put("transaction_category", "LOAN_REPAYMENT");
            put("debit_amount", String.valueOf(earlySettlementAmount));
            put("credit_amount", String.valueOf(0.00));
        }};
        HashMap<String, String> creditLoanTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", loanAccountNumber);
            put("transaction_category", "LOAN_REPAYMENT");
            put("debit_amount", String.valueOf(0.00));
            put("credit_amount", String.valueOf(earlySettlementAmount));
        }};
        Integer transactionCount = 0;
        try
        {
            String strWriteTransaction = WriteLedger.writeTransaction(debitBankTransaction, creditLoanTransaction);
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(strWriteTransaction);
            String writeStatus = jsonNode.get("status").asText();
            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

    public static boolean tryUpdateLoansAndLoanSchedule(String loanAccountNumber)
    {
        String sql = """
                UPDATE loans
                SET
                    loan_status = 'CLOSED',
                    loan_balance = 0.00,
                    date_modified = NOW()
                WHERE loan_account_no = ?;

                UPDATE loans_schedule
                SET
                    interest_amount = 0.00,
                    principal_amount = 0.00,
                    total_installment = 0.00,
                    status = 'PAID',
                    date_modified = NOW()
                WHERE loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber, loanAccountNumber);
        Integer transactionCount = 0;
        try
        {
            Map<String, Object> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams).get(1);
            String queryStatus = String.valueOf(resultMap.get("status"));
            transactionCount = Integer.parseInt(queryStatus.substring(queryStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 0);
    }

}
