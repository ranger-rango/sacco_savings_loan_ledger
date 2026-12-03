package com.demosacco.rest_handlers.loans;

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

@EndpointProps (prefixPath = "/loan-application", templatePath = "", httpMethod = "POST", allowedRoles = {"MEMBER"})
public class ApplyLoan implements HttpHandler
{
    public void handleRequest(HttpServerExchange httpServerExchange) throws Exception
    {
        // HashMap<String, String> requestBody = GetRequestBody.getRequestBody(httpServerExchange);
        HashMap<String, String> requestBody = httpServerExchange.getAttachment(Attachments.REQUEST_BODY).requestBody();
        String response = "";
        if (requestBody != null && !requestBody.isEmpty())
        {
            response = createLoan(requestBody);
        }
        else
        {
            response = "{\"status\": \"An error Occurred. Please Try Again\"}";
        }
        httpServerExchange.setStatusCode(200);
        httpServerExchange.getResponseHeaders().put(Headers.CONTENT_TYPE, "application/json");
        httpServerExchange.getResponseSender().send(response);
    }

    public static String createLoan(HashMap<String, String> requestBody) throws Exception
    {
        String accountCode = AccountCodes.LOAN.getCode();
        String productId = requestBody.get("product_id");
        String memberNo = requestBody.get("member_no");
        String loanAccountNo = String.format("%s-%s-%s", AccountCodes.LOAN.getCode(), memberNo, ThreadLocalRandom.current().nextInt(1000, 10000));
        String loanAmount = requestBody.get("loan_amount");
        Double loanBalance = 0.00;
        String loanStatus = "PENDING";
        String loanClassification = "UNCLASSIFIED";
        Double lockedCollateralShareCapital = 0.00;
        Integer loanTermInMonths = Integer.parseInt(requestBody.get("loan_term_in_months"));
        
        String sql = """
                INSERT INTO loans (loan_id, product_id, member_no, loan_account_no, loan_amount, loan_balance, loan_status, loan_classification, locked_collateral_share_capital, loan_term_in_months, date_created, date_modified)
                VALUES ((SELECT account_id FROM account_types WHERE account_code = ?), 
                ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW());
                """;
        List<Object> sqlParams = List.of(accountCode, productId, memberNo, loanAccountNo, loanAmount, loanBalance, loanStatus, loanClassification, lockedCollateralShareCapital, loanTermInMonths);
        Map<Integer, Map<String, Object>> responseMap = DatabaseOperationsHikari.runDbQuery(sql, sqlParams);
        return DatabaseResultsProcessors.processResultsToJson(responseMap);
    }
}
