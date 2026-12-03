package com.demosacco.rest_handlers.accounts;

import java.util.HashMap;

import com.demosacco.rest_handlers.cbs.WriteLedger;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/deposit", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER"})
public class DepositToAccount implements HttpHandler
{
    @Override
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = processDeposit(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String processDeposit(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        String transactionReference = requestBody.get("transaction_reference");
        String accountNumber = requestBody.get("account_no");
        String transactionCategory = requestBody.get("transaction_category");
        String amount = requestBody.get("amount");
        String clearingAccountNumber = GetAccounts.getBankClearingAccountIncoming();
        System.out.println("clearing account: " + clearingAccountNumber);
        System.out.println("clearing account: " + accountNumber);
        HashMap<String, String> debitTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", clearingAccountNumber);
            put("transaction_category", transactionCategory);
            put("debit_amount", amount);
            put("credit_amount", String.valueOf(0.00));
        }};
        HashMap<String, String> creditTransaction = new HashMap<>()
        {{
            put("transaction_reference", transactionReference);
            put("account_number", accountNumber);
            put("transaction_category", transactionCategory);
            put("debit_amount", String.valueOf(0.00));
            put("credit_amount", amount);
        }};

        String writeTransaction = WriteLedger.writeTransaction(debitTransaction, creditTransaction);
        if (writeTransaction != null && !writeTransaction.isEmpty())
        {
            response = writeTransaction;
        }
        return response;
    }

    public static boolean updateAccount(String payload)
    {
        int transactionCount = 0;
        try
        {
            ObjectMapper objectMapper = new ObjectMapper();
            JsonNode jsonNode = objectMapper.readTree(payload);
            String writeStatus = jsonNode.get(1).get("status").asText();
            transactionCount = Integer.parseInt(writeStatus.substring(writeStatus.indexOf(":") + 1));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return (transactionCount > 1);
    }
}
