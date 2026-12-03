package com.demosacco.rest_handlers.loans;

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

@EndpointProps (prefixPath = "/get-loan-schedule", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetLoanSchedule implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = fetchLoanSchedule(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String fetchLoanSchedule(HashMap<String, String> requestBody)
    {
        String loanAccountNumber = requestBody.get("loan_account_no");
        String sql = """
                SELECT loan_account_no, due_date, interest_amount, principal_amount, total_installment, status
                FROM loans_schedule
                WHERE loan_account_no = ?
                """;
        List<Object> sqlParams = List.of(loanAccountNumber);
        Map<Integer, Map<String, Object>> results;
        try
        {
            results = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
            return DatabaseResultsProcessors.processResultsToJson(results);
        }
        catch (Exception e)
        {
            e.printStackTrace();
        }
        return "";

    }
}
