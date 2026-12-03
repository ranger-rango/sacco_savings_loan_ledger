package com.demosacco.rest_handlers.accounts;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.accounts.utils.AccountCodes;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/create-member-account", templatePath = "", httpMethod = "POST", allowedRoles = {"USER"})
public class CreateAccount implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = createAccount(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String createAccount(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        String memberNo = requestBody.get("member_no");
        String accountCode = requestBody.getOrDefault("account_code", null);
        String accountNumber = String.format("%s-%s-%s", accountCode, memberNo, ThreadLocalRandom.current().nextInt(1000, 10000));
        String sql = """
                INSERT INTO accounts (member_no, account_id, account_no, account_name, available_balance, actual_balance, date_created, date_modified)
                VALUES (?, 
                (SELECT account_id FROM account_types WHERE account_code = ?), 
                ?, 
                (SELECT CONCAT(first_name, ' ', middle_name, ' ', surname) FROM members WHERE member_no = ?), 
                0.00,
                0.00, NOW(), NOW());
                """;
        List<Object> sqlParams = List.of(memberNo, accountCode, accountNumber, memberNo);
        Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = DatabaseResultsProcessors.processResultsToJson(resultMap);
        return response;
    }

    public static String createDefaultAccounts(String phoneNumber) throws Exception
    {
        // default accounts - savings, shares
        String response = "";
        String savingsAccountCode = AccountCodes.SAVINGS.getCode();
        String sharesAccountCode = AccountCodes.SHARES.getCode();
        int randSavings = ThreadLocalRandom.current().nextInt(1000, 10000);
        int randShares = ThreadLocalRandom.current().nextInt(1000, 10000);
        String sql = String.format("""
                INSERT INTO accounts (member_no, account_id, account_no, account_name, available_balance, actual_balance, date_created, date_modified)
                VALUES (
                (SELECT member_no FROM members WHERE phone_number = ?), 
                (SELECT account_id FROM account_types WHERE account_code = ?), 
                (CONCAT(?, '-', (SELECT member_no FROM members WHERE phone_number = ?), '-', %s)), 
                (SELECT CONCAT(first_name, ' ', middle_name, ' ', surname) FROM members WHERE phone_number = ?), 
                0.00,
                0.00, NOW(), NOW()),
                (
                (SELECT member_no FROM members WHERE phone_number = ?), 
                (SELECT account_id FROM account_types WHERE account_code = ?), 
                (CONCAT(?, '-', (SELECT member_no FROM members WHERE phone_number = ?), '-', %s)), 
                (SELECT CONCAT(first_name, ' ', middle_name, ' ', surname) FROM members WHERE phone_number = ?), 
                0.00,
                0.00, NOW(), NOW());
                """, randSavings, randShares);
        List<Object> sqlParams = List.of(
            phoneNumber, savingsAccountCode, savingsAccountCode, phoneNumber, phoneNumber,
            phoneNumber, sharesAccountCode, sharesAccountCode, phoneNumber, phoneNumber);
        Map<Integer, Map<String, Object>> resultMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = DatabaseResultsProcessors.processResultsToJson(resultMap);
        return response;
    }
}
