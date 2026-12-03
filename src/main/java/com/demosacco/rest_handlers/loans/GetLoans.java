package com.demosacco.rest_handlers.loans;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.demosacco.db_handlers.DatabaseOperationsHikari;
import com.demosacco.db_handlers.DatabaseResultsProcessors;
import com.demosacco.rest_handlers.user_access_mgmt.auth.Attachments;
import com.demosacco.utils.ApiResponse;
import com.demosacco.utils.EndpointProps;
import com.demosacco.utils.Validators;

import io.undertow.server.HttpHandler;
import io.undertow.server.HttpServerExchange;

@EndpointProps (prefixPath = "/get-loans", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER", "USER"})
public class GetLoans implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        ApiResponse.sendJson(httpServerExchange, 200, getMemberLoans(requestBody));
    }

    public static String getMemberLoans(HashMap<String, String> requestBody) throws Exception
    {
        int memberNo = Validators.requirePositiveInt(requestBody, "member_no");
        String sql = """
                SELECT l.loan_account_no, lp.product_name, l.loan_amount, l.loan_balance, l.loan_status, l.loan_classification, l.locked_collateral_share_capital, lp.repayment_method, lp.interest_rate, l.loan_term_in_months, l.disbursement_date, l.date_created
                FROM loans l
                JOIN loan_products lp ON l.product_id = lp.product_id
                WHERE l.member_no = ?
                ORDER BY l.id
                """;
        Map<Integer, Map<String, Object>> results = DatabaseOperationsHikari.runDbQuery(sql, List.of(memberNo));
        return DatabaseResultsProcessors.processResultsToJson(results);
    }
}
