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

@EndpointProps (prefixPath = "", templatePath = "", httpMethod = "GET", allowedRoles = {"MEMBER", "USER"})
public class GetLoans implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = getMemberLoans(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String getMemberLoans(HashMap<String, String> requestBody)
    {
        String memberNo = requestBody.get("member_no");
        String sql = """
                SELECT l.loan_account_no, lp.product_name, l.loan_amount, l.balance, l.loan_status, l.loan_classification, l.locked_collateral_share_capital, lp.repayment_method, lp.interest_rate, l.loan_term_in_months, l.disbursment_date
                FROM loans l
                JOIN loan_products lp ON l.product_id = lp.product_id
                WHERE member_no = ?
                """;
        List<Object> sqlParams = List.of(memberNo);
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
