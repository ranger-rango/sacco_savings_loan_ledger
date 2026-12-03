package com.demosacco.rest_handlers.accounts;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.EndpointProps;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;
import io.undertow.util.Headers;

@EndpointProps (prefixPath = "/get-accounts", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER", "ADMIN_USER"})
public class GetAccounts implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = getAccounts(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String getAccounts(HashMap<String, String> requestBody) throws Exception
    {
        String response = "";
        int memberNumber = Integer.parseInt(requestBody.get("member_no"));
        String sql = """
                SELECT a.member_no, a.account_no, a.account_name, a.account_id, at.account_title, at.account_type, at.account_category, a.available_balance, a.actual_balance, a.date_created
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE member_no = ?
                """;
        List<Object> sqlParams = List.of(memberNumber);
        Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = DatabaseResultsProcessors.processResultsToJson(responseMap);
        return response;
    }

    public static Map<String, Object> getAccountDetails(String memberNumber, String accountNumber) throws Exception
    {
        Map<String, Object> response = new HashMap<>();
        String sql = """
                SELECT a.member_no, a.account_no, a.account_name, a.account_id, at.account_title, at.account_type, at.account_category, a.available_balance, a.actual_balance, a.date_created
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE a.account_no = ? and a.member_no = ?
                """;
        List<Object> sqlParams = List.of(memberNumber, accountNumber);
        Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        response = responseMap.get(1);
        return response;
    }

    public static String getAccountNumber(String memberNumber, String accountType) throws Exception
    {
        String response = "";
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE a.member_no = ? and at.account_type = ?
                ORDER BY a.id ASC
                LIMIT 1;
                """;
        List<Object> sqlParams = List.of(memberNumber, accountType);
        try
        {
            Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            if (responseMap != null && !responseMap.isEmpty())
            {
                Map<String, Object> result = responseMap.get(1);
                response = String.valueOf(result.get("account_no"));
            }
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }

        return response;
    }

    public static String getBankClearingAccountIncoming()
    {
        String response = "";
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE at.account_type = ?::account_type_enum
                """;
        List<Object> sqlParams = List.of("BANK_LIABILITY");
        try
        {
            Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            response = String.valueOf(responseMap.get(1).get("account_no"));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return response;
    }

    public static String getBankClearingAccountOutcoming()
    {
        String response = "";
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE at.account_type = ?
                """;
        List<Object> sqlParams = List.of("BANK_ASSET");
        try
        {
            Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            response = String.valueOf(responseMap.get(1).get("account_no"));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return response;
    }

    public static String getExpenseBankAccount()
    {
        String response = "";
        String sql = """
                SELECT a.account_no
                FROM accounts a
                JOIN account_types at ON a.account_id = at.account_id
                WHERE at.account_type = ?
                """;
        List<Object> sqlParams = List.of("BANK_EXPENSE");
        try
        {
            Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            response = String.valueOf(responseMap.get(1).get("account_no"));
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return response;
    }

    public static Double getShareCapital(String memberNumber) throws Exception
    {
        Double shareCapital = 0.00;
        String sql = """
                SELECT a.account_balance
                FROM accounts a
                JOIN account_types at ON at.account_id = a.account_id
                WHERE a.member_no = ? AND at.account_type = 'SHARES';
                """;
        List<Object> sqlParams = List.of(memberNumber);
        try
        {
            Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            Map<String, Object> result;
            if (responseMap != null && !responseMap.isEmpty())
            {
                result = responseMap.get(1);
                shareCapital = Double.parseDouble(String.valueOf(result.get("account_balance")));
            }
        }
        catch (SQLException e)
        {
            e.printStackTrace();
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return shareCapital;
    }

}
